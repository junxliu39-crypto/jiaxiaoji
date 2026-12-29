package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.domain.model.CategoryType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 保存同类未归档分类的新顺序（分类管理页拖拽排序）：
 * 传入的 id 集合须与库中当前未归档分类完全一致（防止并发删除导致错位），否则忽略；
 * 写入 sort_order 后统一归一化，已归档分类顺延其后。
 */
@Singleton
class ReorderCategoriesUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(type: CategoryType, orderedIds: List<Long>) {
        database.withTransaction {
            val categoryDao = database.categoryDao()
            val activeIds = categoryDao.getActiveIdsByType(type)
            if (activeIds.size != orderedIds.size || activeIds.toSet() != orderedIds.toSet()) return@withTransaction
            orderedIds.forEachIndexed { index, id ->
                categoryDao.updateSortOrder(id, index)
            }
            CategorySorting.normalize(categoryDao, type)
        }
    }
}
