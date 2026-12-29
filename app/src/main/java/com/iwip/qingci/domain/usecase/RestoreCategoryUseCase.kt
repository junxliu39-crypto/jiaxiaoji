package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import javax.inject.Inject
import javax.inject.Singleton

/** 恢复已归档分类：置回未归档、排到同类末尾并归一化排序；未命中（不存在或未归档）返回 false。 */
@Singleton
class RestoreCategoryUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(categoryId: Long): Boolean = database.withTransaction {
        val categoryDao = database.categoryDao()
        val category = categoryDao.getById(categoryId) ?: return@withTransaction false
        if (!category.archived) return@withTransaction false
        val maxSort = categoryDao.getAllByType(category.type).maxOfOrNull { it.sortOrder } ?: -1
        val rows = categoryDao.restore(categoryId, maxSort + 1)
        CategorySorting.normalize(categoryDao, category.type)
        rows > 0
    }
}
