package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DeleteCategoryResult {
    data object Deleted : DeleteCategoryResult
    data class Invalid(val error: Error) : DeleteCategoryResult

    enum class Error { NOT_FOUND, IN_USE }
}

/**
 * 彻底删除分类（方案 5.5）：仅当没有任何流水（含回收站中的流水）、预算、周期规则与语音别名引用时允许；
 * 有引用时只能归档。删除后归一化同类排序。
 */
@Singleton
class DeleteCategoryUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(categoryId: Long): DeleteCategoryResult = database.withTransaction {
        val categoryDao = database.categoryDao()
        val category = categoryDao.getById(categoryId)
            ?: return@withTransaction DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.NOT_FOUND)
        val usage = categoryDao.getUsage(categoryId)
            ?: return@withTransaction DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.NOT_FOUND)
        if (usage.hasRefs) return@withTransaction DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.IN_USE)
        if (categoryDao.deleteById(categoryId) <= 0) {
            return@withTransaction DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.NOT_FOUND)
        }
        CategorySorting.normalize(categoryDao, category.type)
        DeleteCategoryResult.Deleted
    }
}
