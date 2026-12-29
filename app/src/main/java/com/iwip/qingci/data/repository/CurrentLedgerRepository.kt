package com.iwip.qingci.data.repository

import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.LedgerRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 当前账本唯一来源（M3 账本管理）：
 * - 选择值存 DataStore `current_ledger_id`（[SettingsRepository] 的 `currentLedgerId`）；
 * - [observeCurrent] 把它与账本表合并解析：选中账本存在且未归档时使用它，
 *   否则回退到排序最前的未归档账本（归档 / 删除当前账本、恢复备份、清空数据后都不会悬空）；
 * - 所有界面与用例通过这里取当前账本，不再直接查「第一个未归档账本」。
 */
@Singleton
class CurrentLedgerRepository @Inject constructor(
    private val ledgerDao: LedgerDao,
    private val settingsRepository: SettingsRepository,
) {
    fun observeAll(): Flow<List<LedgerEntity>> = ledgerDao.observeAll()

    /** 未归档账本（sort_order、id 升序），用于账本切换列表与计数。 */
    fun observeActive(): Flow<List<LedgerEntity>> = ledgerDao.observeAll().map { ledgers ->
        LedgerRules.activeSorted(ledgers)
    }

    fun observeCurrent(): Flow<LedgerEntity?> =
        combine(ledgerDao.observeAll(), settingsRepository.settings) { ledgers, settings ->
            LedgerRules.resolveCurrent(ledgers, settings.currentLedgerId)
        }

    /** 当前账本 id（一次性读取，供新增 / 编辑流水的用例与校验使用）。 */
    suspend fun currentId(): Long? {
        val selected = settingsRepository.settings.first().currentLedgerId
        return LedgerRules.resolveCurrent(ledgerDao.getAllRows(), selected)?.id
    }
}
