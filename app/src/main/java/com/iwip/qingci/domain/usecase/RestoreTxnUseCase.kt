package com.iwip.qingci.domain.usecase

import android.database.sqlite.SQLiteConstraintException
import com.iwip.qingci.data.repository.TxnRepository
import javax.inject.Inject
import javax.inject.Singleton

/** 恢复回收站流水的三种结果。 */
sealed interface RestoreTxnResult {
    data object Restored : RestoreTxnResult
    data object NotFound : RestoreTxnResult

    /**
     * 恢复的是周期流水，且同规则同日已存在未删除流水：由部分唯一索引
     * `idx_txn_recurring_active` 拦截，界面提示「当天已有同一周期流水」（方案 6.10）。
     */
    data object RecurringConflict : RestoreTxnResult
}

/**
 * 恢复软删除流水（左滑删除后的 Snackbar「撤销」与回收站「恢复」共用）。
 * 非周期流水一定能恢复；周期流水若同日已有另一条未删除的同规则流水则返回 [RestoreTxnResult.RecurringConflict]。
 */
@Singleton
class RestoreTxnUseCase @Inject constructor(
    private val txnRepository: TxnRepository,
) {
    suspend operator fun invoke(txnId: Long): RestoreTxnResult = try {
        if (txnRepository.restore(txnId)) {
            RestoreTxnResult.Restored
        } else {
            RestoreTxnResult.NotFound
        }
    } catch (_: SQLiteConstraintException) {
        RestoreTxnResult.RecurringConflict
    }
}
