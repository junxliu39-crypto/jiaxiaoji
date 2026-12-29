package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.data.prefs.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 切换当前账本（方案 6.6）：仅未归档且存在的账本可被选中；
 * 写入 DataStore `current_ledger_id`，界面经 [com.iwip.qingci.data.repository.CurrentLedgerRepository] 自动刷新。
 * 返回 false 表示账本不存在或已归档。
 */
@Singleton
class SelectLedgerUseCase @Inject constructor(
    private val ledgerDao: LedgerDao,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(ledgerId: Long): Boolean {
        val ledger = ledgerDao.getById(ledgerId) ?: return false
        if (ledger.archived) return false
        settingsRepository.setCurrentLedgerId(ledgerId)
        return true
    }
}
