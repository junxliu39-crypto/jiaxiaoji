package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.domain.model.LedgerRules

/**
 * 账本排序归一化（方案 6.6）：未归档账本按当前顺序重排为 0..n-1，已归档顺延其后（n..），
 * 新建 / 归档 / 恢复 / 彻底删除 / 拖拽排序后统一调用，需在事务内执行。
 */
internal object LedgerSorting {
    suspend fun normalize(ledgerDao: LedgerDao) {
        val all = ledgerDao.getAllRows()
        val byId = all.associateBy { it.id }
        LedgerRules.normalizedOrder(all).forEachIndexed { index, id ->
            if (byId[id]?.sortOrder != index) ledgerDao.updateSortOrder(id, index)
        }
    }
}
