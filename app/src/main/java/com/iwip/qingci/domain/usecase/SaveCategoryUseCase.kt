package com.iwip.qingci.domain.usecase

import com.iwip.qingci.core.util.NameNormalizer
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.domain.model.CategoryType
import javax.inject.Inject
import javax.inject.Singleton

/** 新建 / 编辑分类结果（分类管理页）。 */
sealed interface SaveCategoryResult {
    data class Saved(val id: Long) : SaveCategoryResult
    data class Invalid(val error: Error) : SaveCategoryResult

    enum class Error { EMPTY_NAME, NAME_TOO_LONG, DUPLICATE_NAME, NAME_TAKEN_BY_ARCHIVED, NOT_FOUND, FAILED }
}

/**
 * 新建 / 编辑分类（方案 6.5）：
 * - 名称归一化后 ≤8 字；同类型不可重名（含已归档，与唯一索引 idx_category_type_name 口径一致）；
 * - 编辑只改名称 / 图标 / 颜色，类型与排序保持不变（改类型会破坏历史流水的支出 / 收入归属）；
 * - 新建排在同类末尾，颜色未指定时按同类型分类数量从色板顺序取用。
 */
@Singleton
class SaveCategoryUseCase @Inject constructor(
    private val categoryDao: CategoryDao,
) {
    suspend operator fun invoke(
        categoryId: Long?,
        type: CategoryType,
        rawName: String,
        icon: String?,
        color: String?,
    ): SaveCategoryResult {
        val normalized = NameNormalizer.normalize(rawName)
        if (normalized.isEmpty()) return SaveCategoryResult.Invalid(SaveCategoryResult.Error.EMPTY_NAME)
        if (normalized.codePointCount(0, normalized.length) > MAX_NAME_LENGTH) {
            return SaveCategoryResult.Invalid(SaveCategoryResult.Error.NAME_TOO_LONG)
        }
        val existing = if (categoryId != null) {
            categoryDao.getById(categoryId)
                ?: return SaveCategoryResult.Invalid(SaveCategoryResult.Error.NOT_FOUND)
        } else {
            null
        }
        val targetType = existing?.type ?: type
        val conflict = categoryDao.getByTypeAndNameExcluding(targetType, normalized, categoryId ?: -1L)
        if (conflict != null) {
            return SaveCategoryResult.Invalid(
                if (conflict.archived) SaveCategoryResult.Error.NAME_TAKEN_BY_ARCHIVED else SaveCategoryResult.Error.DUPLICATE_NAME,
            )
        }
        return if (existing == null) {
            val iconName = icon?.takeIf { it.isNotBlank() } ?: CreateCategoryUseCase.DEFAULT_ICON
            val colorHex = color?.takeIf { it.isNotBlank() }
                ?: SeedData.CATEGORY_PALETTE[categoryDao.countByType(targetType) % SeedData.CATEGORY_PALETTE.size]
            val entity = CategoryEntity(
                type = targetType,
                name = normalized,
                icon = iconName,
                color = colorHex,
                sortOrder = (categoryDao.maxSortOrder(targetType) ?: -1) + 1,
                archived = false,
            )
            val id = runCatching { categoryDao.insert(entity) }.getOrElse {
                return SaveCategoryResult.Invalid(SaveCategoryResult.Error.FAILED)
            }
            SaveCategoryResult.Saved(id)
        } else {
            val updated = existing.copy(
                name = normalized,
                icon = icon?.takeIf { it.isNotBlank() } ?: existing.icon,
                color = color?.takeIf { it.isNotBlank() } ?: existing.color,
            )
            val rows = runCatching { categoryDao.update(updated) }.getOrElse {
                return SaveCategoryResult.Invalid(SaveCategoryResult.Error.FAILED)
            }
            if (rows > 0) SaveCategoryResult.Saved(existing.id) else SaveCategoryResult.Invalid(SaveCategoryResult.Error.NOT_FOUND)
        }
    }

    companion object {
        const val MAX_NAME_LENGTH = 8
    }
}
