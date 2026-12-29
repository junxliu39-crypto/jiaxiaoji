package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.domain.model.CategoryType

/**
 * 分类排序归一化（方案 6.5「保持 sort_order 连续」）：
 * 未归档分类按当前顺序重排为 0..n-1，已归档分类顺延其后（n..），
 * 归档 / 恢复 / 删除 / 拖拽排序 / 空分类清理后统一调用，需在事务内执行。
 */
internal object CategorySorting {
    suspend fun normalize(categoryDao: CategoryDao, type: CategoryType) {
        val ordered = categoryDao.getAllByType(type)
        ordered.forEachIndexed { index, category ->
            if (category.sortOrder != index) categoryDao.updateSortOrder(category.id, index)
        }
    }

    suspend fun normalizeTypes(categoryDao: CategoryDao, types: Collection<CategoryType>) {
        types.distinct().forEach { normalize(categoryDao, it) }
    }
}
