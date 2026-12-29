package com.iwip.qingci.domain.usecase

import com.iwip.qingci.core.util.NameNormalizer
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.domain.model.CategoryType
import javax.inject.Inject
import javax.inject.Singleton

/** 新建分类结果（记一笔九宫格内联新建，也供后续分类管理复用）。 */
sealed interface CreateCategoryResult {
    data class Created(val category: CategoryEntity) : CreateCategoryResult
    /** 同类型已有同名未归档分类：直接选中它，不重复创建 */
    data class Existing(val category: CategoryEntity) : CreateCategoryResult
    data class Invalid(val error: Error) : CreateCategoryResult

    enum class Error { EMPTY_NAME, NAME_TOO_LONG, NAME_TAKEN_BY_ARCHIVED }
}

/**
 * 新建分类（方案 6.1 / 6.5）：
 * 名称归一化（去空白 + 全半角 + 小写）后最多 8 字；同类型不重名；排序排在同类型末尾；
 * 图标默认 `tag`，颜色按同类型分类数量从色板顺序取用。
 */
@Singleton
class CreateCategoryUseCase @Inject constructor(
    private val categoryDao: CategoryDao,
) {
    suspend operator fun invoke(type: CategoryType, rawName: String): CreateCategoryResult {
        val normalized = NameNormalizer.normalize(rawName)
        if (normalized.isEmpty()) return CreateCategoryResult.Invalid(CreateCategoryResult.Error.EMPTY_NAME)
        if (normalized.codePointCount(0, normalized.length) > MAX_NAME_LENGTH) {
            return CreateCategoryResult.Invalid(CreateCategoryResult.Error.NAME_TOO_LONG)
        }
        val existing = categoryDao.getByTypeAndName(type, normalized)
        if (existing != null) {
            return if (existing.archived) {
                CreateCategoryResult.Invalid(CreateCategoryResult.Error.NAME_TAKEN_BY_ARCHIVED)
            } else {
                CreateCategoryResult.Existing(existing)
            }
        }
        val count = categoryDao.countByType(type)
        val sortOrder = (categoryDao.maxSortOrder(type) ?: -1) + 1
        val entity = CategoryEntity(
            type = type,
            name = normalized,
            icon = DEFAULT_ICON,
            color = SeedData.CATEGORY_PALETTE[count % SeedData.CATEGORY_PALETTE.size],
            sortOrder = sortOrder,
            archived = false,
        )
        val id = categoryDao.insert(entity)
        return CreateCategoryResult.Created(entity.copy(id = id))
    }

    companion object {
        const val MAX_NAME_LENGTH = 8
        const val DEFAULT_ICON = "tag"
    }
}
