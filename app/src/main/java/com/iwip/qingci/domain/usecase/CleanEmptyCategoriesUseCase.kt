package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.domain.model.CategoryType
import javax.inject.Inject
import javax.inject.Singleton

/** 空分类清理结果：deleted 实际删除数，skipped 因期间出现引用或不存在的跳过数。 */
data class CleanEmptyResult(val deleted: Int, val skipped: Int)

/**
 * 空分类清理（方案 6.5）：单事务内逐个复核「无任何流水（含回收站）、预算、周期规则、语音别名引用」后删除，
 * 期间被引用的自动跳过；删除后归一化涉及类型的排序。
 */
@Singleton
class CleanEmptyCategoriesUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(ids: List<Long>): CleanEmptyResult = database.withTransaction {
        val categoryDao = database.categoryDao()
        var deleted = 0
        var skipped = 0
        val touchedTypes = mutableSetOf<CategoryType>()
        ids.distinct().forEach { id ->
            val category = categoryDao.getById(id)
            val usage = categoryDao.getUsage(id)
            if (category == null || usage == null || usage.hasRefs) {
                skipped++
                return@forEach
            }
            if (categoryDao.deleteById(id) > 0) {
                deleted++
                touchedTypes += category.type
            } else {
                skipped++
            }
        }
        CategorySorting.normalizeTypes(categoryDao, touchedTypes)
        CleanEmptyResult(deleted, skipped)
    }
}
