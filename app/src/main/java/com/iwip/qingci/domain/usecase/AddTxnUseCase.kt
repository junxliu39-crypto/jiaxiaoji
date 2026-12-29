package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.repository.TxnRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 新增一笔流水（方案 8.1）：
 * 纯规则校验（[TxnDraftValidator]）→ 引用解析（[TxnRefResolver]：账本 / 账户 / 分类存在且未归档）→ 写入。
 * 写入后 Room 的 Flow 自动通知明细 / 统计 / 预算刷新。
 */
@Singleton
class AddTxnUseCase @Inject constructor(
    private val txnRepository: TxnRepository,
    private val refResolver: TxnRefResolver,
    private val refundChecker: TxnRefundChecker,
) {
    sealed interface Result {
        data class Success(val txnId: Long) : Result
        data class Invalid(val error: TxnValidationError) : Result
    }

    suspend operator fun invoke(draft: TxnDraft): Result {
        TxnDraftValidator.validate(draft)?.let { return Result.Invalid(it) }
        val refs = when (val resolved = refResolver.resolve(draft)) {
            is TxnRefResolver.Result.Invalid -> return Result.Invalid(resolved.error)
            is TxnRefResolver.Result.Resolved -> resolved
        }
        val refundOfTxnId = when (val refund = refundChecker.check(refs.ledgerId, draft)) {
            is TxnRefundChecker.Result.Invalid -> return Result.Invalid(refund.error)
            is TxnRefundChecker.Result.Valid -> refund.refundOfTxnId
        }

        val now = System.currentTimeMillis()
        val id = txnRepository.insert(
            TxnEntity(
                ledgerId = refs.ledgerId,
                type = draft.type,
                amount = draft.amountCents,
                categoryId = refs.categoryId,
                accountId = draft.accountId!!,
                toAccountId = refs.toAccountId,
                occurredOn = draft.occurredOn,
                occurredTime = draft.occurredTime,
                note = draft.note.trim(),
                receiptPath = draft.receiptPath,
                recurringRuleId = null,
                refundOfTxnId = refundOfTxnId,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            ),
        )
        return Result.Success(id)
    }
}
