package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.TxnType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 退款关联与原支出限额校验（方案 5.4 / 5.5 / 6.7）：
 * - 仅 `REFUND` 流水需要校验；`refundOfTxnId` 为空表示未关联原支出（如语音直接记退款），允许保存；
 * - 关联的原支出必须存在、属于同一账本、业务类型为支出；
 * - 新增退款时原支出不能在回收站；编辑已关联的退款不因原支出被软删除而阻止保存；
 * - 退款业务日期不得早于原支出日期；
 * - 同一原支出下所有未删除退款之和（编辑时排除自身）加上本次金额不得超过原支出金额；
 * - 非退款类型保存时清空 `refund_of_txn_id`，不建立错误引用。
 */
@Singleton
class TxnRefundChecker @Inject constructor(
    private val txnDao: TxnDao,
) {
    sealed interface Result {
        data class Valid(val refundOfTxnId: Long?) : Result
        data class Invalid(val error: TxnValidationError) : Result
    }

    suspend fun check(ledgerId: Long, draft: TxnDraft, existing: TxnEntity? = null): Result {
        if (draft.type != TxnType.REFUND) return Result.Valid(null)

        val link = draft.refundOfTxnId
            ?: existing?.takeIf { it.type == TxnType.REFUND }?.refundOfTxnId
            ?: return Result.Valid(null)

        val original = txnDao.getById(link)
        if (original == null ||
            original.ledgerId != ledgerId ||
            original.type != TxnType.EXPENSE ||
            original.id == existing?.id
        ) {
            return Result.Invalid(TxnValidationError.REFUND_ORIGINAL_INVALID)
        }
        // 新增关联（或编辑时更换了关联）：原支出必须在回收站之外；原有链接不因原支出软删而失效
        if (existing?.refundOfTxnId != link && original.deletedAt != null) {
            return Result.Invalid(TxnValidationError.REFUND_ORIGINAL_INVALID)
        }
        if (draft.occurredOn < original.occurredOn) {
            return Result.Invalid(TxnValidationError.REFUND_DATE_BEFORE_ORIGINAL)
        }

        val otherRefunded = txnDao.refundedAmountForOriginal(original.id, existing?.id ?: -1L)
        if (otherRefunded + draft.amountCents > original.amount) {
            return Result.Invalid(TxnValidationError.REFUND_EXCEEDS_ORIGINAL)
        }
        return Result.Valid(link)
    }
}
