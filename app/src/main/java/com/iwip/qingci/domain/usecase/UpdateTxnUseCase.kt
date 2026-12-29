package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.repository.TxnRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 编辑一笔流水（方案 6.1「编辑」）：与新增共用纯校验、引用解析与退款关联校验。
 * 可改类型 / 金额 / 分类 / 账户 / 日期 / 时间 / 备注 / 收据；保留 ledgerId、createdAt、周期溯源字段，
 * 退款类型保留 / 校验 refundOfTxnId，改为非退款类型时清空该引用；仅刷新 updatedAt；
 * 目标不存在、已删除或不属于当前账本时返回 TXN_NOT_FOUND。
 * 旧收据文件由编辑器在保存成功后清理，用例本身不触碰文件系统。
 */
@Singleton
class UpdateTxnUseCase @Inject constructor(
    private val txnRepository: TxnRepository,
    private val refResolver: TxnRefResolver,
    private val refundChecker: TxnRefundChecker,
) {
    sealed interface Result {
        data class Success(val txnId: Long) : Result
        data class Invalid(val error: TxnValidationError) : Result
    }

    suspend operator fun invoke(txnId: Long, draft: TxnDraft): Result {
        TxnDraftValidator.validate(draft)?.let { return Result.Invalid(it) }

        val existing = txnRepository.getById(txnId)?.takeIf { it.deletedAt == null }
            ?: return Result.Invalid(TxnValidationError.TXN_NOT_FOUND)

        val refs = when (val resolved = refResolver.resolve(draft)) {
            is TxnRefResolver.Result.Invalid -> return Result.Invalid(resolved.error)
            is TxnRefResolver.Result.Resolved -> resolved
        }
        if (refs.ledgerId != existing.ledgerId) {
            return Result.Invalid(TxnValidationError.TXN_NOT_FOUND)
        }
        val refundOfTxnId = when (val refund = refundChecker.check(refs.ledgerId, draft, existing)) {
            is TxnRefundChecker.Result.Invalid -> return Result.Invalid(refund.error)
            is TxnRefundChecker.Result.Valid -> refund.refundOfTxnId
        }

        val updated = existing.copy(
            type = draft.type,
            amount = draft.amountCents,
            categoryId = refs.categoryId,
            accountId = draft.accountId!!,
            toAccountId = refs.toAccountId,
            occurredOn = draft.occurredOn,
            occurredTime = draft.occurredTime,
            note = draft.note.trim(),
            receiptPath = draft.receiptPath,
            refundOfTxnId = refundOfTxnId,
            updatedAt = System.currentTimeMillis(),
        )
        return if (txnRepository.update(updated)) {
            Result.Success(txnId)
        } else {
            Result.Invalid(TxnValidationError.TXN_NOT_FOUND)
        }
    }
}
