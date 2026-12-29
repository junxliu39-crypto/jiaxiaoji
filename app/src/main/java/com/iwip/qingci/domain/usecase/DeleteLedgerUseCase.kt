package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.receipt.ReceiptStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** 彻底删除账本结果。 */
sealed interface DeleteLedgerResult {
    data class Deleted(val name: String) : DeleteLedgerResult
    data class Invalid(val error: Error) : DeleteLedgerResult

    enum class Error { NOT_FOUND, NOT_ARCHIVED, FAILED }
}

/**
 * 彻底删除账本（方案 5.5）：仅允许删除已归档账本（在「已归档账本」中二次确认后调用）：
 * 1. 先收集该账本全部流水（含回收站软删除）的收据路径并删除图片文件（失败不回滚文件删除，允许残留由启动清理兜底）；
 * 2. 单事务内按 `txn → budget → recurring_rule → account → ledger` 顺序删除该账本数据并归一化排序；
 * 3. 分类、设置、voice_alias 为全局共享，不受影响；
 * 4. 删除成功后若 DataStore 中的当前账本指向它则清除选择，由解析规则回退到未归档账本。
 */
@Singleton
class DeleteLedgerUseCase @Inject constructor(
    private val database: AppDatabase,
    private val receiptStore: ReceiptStore,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(ledgerId: Long): DeleteLedgerResult {
        val ledger = database.ledgerDao().getById(ledgerId)
            ?: return DeleteLedgerResult.Invalid(DeleteLedgerResult.Error.NOT_FOUND)
        if (!ledger.archived) {
            return DeleteLedgerResult.Invalid(DeleteLedgerResult.Error.NOT_ARCHIVED)
        }
        val receiptPaths = runCatching { database.txnDao().getReceiptPathsByLedger(ledgerId) }
            .getOrElse { emptyList() }
        receiptPaths.forEach { path -> runCatching { receiptStore.delete(path) } }

        val deleted = runCatching {
            database.withTransaction {
                database.txnDao().deleteByLedger(ledgerId)
                database.budgetDao().deleteByLedger(ledgerId)
                database.recurringRuleDao().deleteByLedger(ledgerId)
                database.accountDao().deleteByLedger(ledgerId)
                val rows = database.ledgerDao().deleteById(ledgerId)
                if (rows <= 0) {
                    false
                } else {
                    LedgerSorting.normalize(database.ledgerDao())
                    true
                }
            }
        }.getOrElse { false }
        if (!deleted) return DeleteLedgerResult.Invalid(DeleteLedgerResult.Error.FAILED)

        runCatching {
            if (settingsRepository.settings.first().currentLedgerId == ledgerId) {
                settingsRepository.setCurrentLedgerId(null)
            }
        }
        return DeleteLedgerResult.Deleted(ledger.name)
    }
}
