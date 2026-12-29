package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.LedgerRules
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** 归档账本结果；[switchedTo] 非空表示归档的是当前账本、已自动切换到该账本。 */
sealed interface ArchiveLedgerResult {
    data class Archived(val name: String, val switchedTo: String?) : ArchiveLedgerResult
    data class Failed(val error: Error) : ArchiveLedgerResult

    enum class Error { NOT_FOUND, ALREADY_ARCHIVED, LAST_ACTIVE, FAILED }
}

private sealed interface ArchiveLedgerTxResult {
    data class Done(
        val name: String,
        val nextId: Long?,
        val nextName: String?,
        val wasCurrent: Boolean,
    ) : ArchiveLedgerTxResult

    data class Err(val error: ArchiveLedgerResult.Error) : ArchiveLedgerTxResult
}

/**
 * 归档账本（方案 5.5 / 6.6）：
 * - 至少保留一个未归档账本；归档后账本不可记账（当前账本解析会跳过已归档账本），数据只读保留、可恢复；
 * - 若归档的是当前账本，自动把 `current_ledger_id` 切到下一个未归档账本（未显式选中过时由回退规则接管）；
 * - 不删除数据、不停用周期规则（周期补记在 M3 周期记账中按账本归档状态过滤）；
 * - 事务内归一化排序：未归档 0..n-1，已归档顺延。
 */
@Singleton
class ArchiveLedgerUseCase @Inject constructor(
    private val database: AppDatabase,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(ledgerId: Long): ArchiveLedgerResult {
        val selectedBefore = runCatching { settingsRepository.settings.first().currentLedgerId }.getOrNull()
        val tx = database.withTransaction<ArchiveLedgerTxResult> {
            val ledgerDao = database.ledgerDao()
            val ledger = ledgerDao.getById(ledgerId)
                ?: return@withTransaction ArchiveLedgerTxResult.Err(ArchiveLedgerResult.Error.NOT_FOUND)
            if (ledger.archived) {
                return@withTransaction ArchiveLedgerTxResult.Err(ArchiveLedgerResult.Error.ALREADY_ARCHIVED)
            }
            val all = ledgerDao.getAllRows()
            val active = LedgerRules.activeSorted(all)
            if (active.size <= 1) {
                return@withTransaction ArchiveLedgerTxResult.Err(ArchiveLedgerResult.Error.LAST_ACTIVE)
            }
            val wasCurrent = LedgerRules.resolveCurrent(all, selectedBefore)?.id == ledgerId
            val rows = runCatching { ledgerDao.setArchived(ledgerId, true) }.getOrElse {
                return@withTransaction ArchiveLedgerTxResult.Err(ArchiveLedgerResult.Error.FAILED)
            }
            if (rows <= 0) {
                return@withTransaction ArchiveLedgerTxResult.Err(ArchiveLedgerResult.Error.NOT_FOUND)
            }
            LedgerSorting.normalize(ledgerDao)
            val next = active.firstOrNull { it.id != ledgerId }
            ArchiveLedgerTxResult.Done(
                name = ledger.name,
                nextId = next?.id,
                nextName = next?.name,
                wasCurrent = wasCurrent,
            )
        }
        return when (tx) {
            is ArchiveLedgerTxResult.Err -> ArchiveLedgerResult.Failed(tx.error)
            is ArchiveLedgerTxResult.Done -> {
                if (tx.wasCurrent && selectedBefore == ledgerId) {
                    runCatching { settingsRepository.setCurrentLedgerId(tx.nextId) }
                }
                ArchiveLedgerResult.Archived(
                    name = tx.name,
                    switchedTo = if (tx.wasCurrent) tx.nextName else null,
                )
            }
        }
    }
}
