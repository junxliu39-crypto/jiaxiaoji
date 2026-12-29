package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ArchiveCategoryResult {
    /** [disabledBudgets] 为归档时一并停用的启用预算条数 */
    data class Archived(val disabledBudgets: Int) : ArchiveCategoryResult
    data class Failed(val error: Error) : ArchiveCategoryResult

    enum class Error { NOT_FOUND, ALREADY_ARCHIVED }
}

/**
 * 归档分类（方案 5.5 / 6.5）：单事务内停用引用该分类的启用预算、置 archived 并归一化同类排序；
 * 历史流水、统计仍归入该分类。
 */
@Singleton
class ArchiveCategoryUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(categoryId: Long): ArchiveCategoryResult = database.withTransaction {
        val categoryDao = database.categoryDao()
        val category = categoryDao.getById(categoryId)
            ?: return@withTransaction ArchiveCategoryResult.Failed(ArchiveCategoryResult.Error.NOT_FOUND)
        if (category.archived) {
            return@withTransaction ArchiveCategoryResult.Failed(ArchiveCategoryResult.Error.ALREADY_ARCHIVED)
        }
        val disabled = database.budgetDao().disableByCategory(categoryId)
        categoryDao.setArchived(categoryId, true)
        CategorySorting.normalize(categoryDao, category.type)
        ArchiveCategoryResult.Archived(disabled)
    }
}
