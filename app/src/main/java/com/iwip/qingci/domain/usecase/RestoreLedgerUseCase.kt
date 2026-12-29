package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.domain.model.LedgerRules
import javax.inject.Inject
import javax.inject.Singleton

/** 恢复已归档账本结果。 */
sealed interface RestoreLedgerResult {
    data class Restored(val name: String) : RestoreLedgerResult
    data class Failed(val error: Error) : RestoreLedgerResult

    enum class Error { NOT_FOUND, NOT_ARCHIVED, DUPLICATE_NAME, FAILED }
}

/**
 * 恢复已归档账本（方案 5.5 / 6.6）：置 archived = false 并排到未归档列表末尾，
 * 然后归一化排序（未归档 0..n-1、已归档顺延）。仅已归档账本可恢复；
 * 若恢复后与现有未归档账本重名（归档期间新建了同名账本）则拒绝，需先重命名或删除同名账本。
 */
@Singleton
class RestoreLedgerUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(ledgerId: Long): RestoreLedgerResult = runCatching {
        database.withTransaction {
            val ledgerDao = database.ledgerDao()
            val ledger = ledgerDao.getById(ledgerId)
                ?: return@withTransaction RestoreLedgerResult.Failed(RestoreLedgerResult.Error.NOT_FOUND)
            if (!ledger.archived) {
                return@withTransaction RestoreLedgerResult.Failed(RestoreLedgerResult.Error.NOT_ARCHIVED)
            }
            val all = ledgerDao.getAllRows()
            if (LedgerRules.isDuplicateName(ledger.name, all, excludeId = ledgerId)) {
                return@withTransaction RestoreLedgerResult.Failed(RestoreLedgerResult.Error.DUPLICATE_NAME)
            }
            val restored = ledger.copy(
                archived = false,
                sortOrder = (ledgerDao.maxSortOrder() ?: -1) + 1,
            )
            val rows = ledgerDao.update(restored)
            if (rows <= 0) {
                return@withTransaction RestoreLedgerResult.Failed(RestoreLedgerResult.Error.FAILED)
            }
            LedgerSorting.normalize(ledgerDao)
            RestoreLedgerResult.Restored(ledger.name)
        }
    }.getOrElse { RestoreLedgerResult.Failed(RestoreLedgerResult.Error.FAILED) }
}
