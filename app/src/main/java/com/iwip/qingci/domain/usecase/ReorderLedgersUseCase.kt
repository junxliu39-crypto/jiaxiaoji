package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.domain.model.LedgerRules
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 保存未归档账本的新顺序（账本管理页拖拽排序）：
 * 传入的 id 集合须与库中当前未归档账本完全一致（防止并发归档 / 删除导致错位），否则忽略；
 * 写入 sort_order 后统一归一化，已归档账本顺延其后。
 */
@Singleton
class ReorderLedgersUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(orderedIds: List<Long>) {
        database.withTransaction {
            val ledgerDao = database.ledgerDao()
            val all = ledgerDao.getAllRows()
            val activeIds = LedgerRules.activeSorted(all).map { it.id }
            if (activeIds.size != orderedIds.size || activeIds.toSet() != orderedIds.toSet()) {
                return@withTransaction
            }
            LedgerRules.normalizedOrder(all, activeOrder = orderedIds).forEachIndexed { index, id ->
                ledgerDao.updateSortOrder(id, index)
            }
        }
    }
}
