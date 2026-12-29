package com.iwip.qingci.domain.usecase

import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType

/** 新增流水的纯数据草稿（金额已由计算器求值为分）。 */
data class TxnDraft(
    val type: TxnType,
    val amountCents: Long,
    val categoryId: Long?,
    /** 所选分类的类型，用于校验「支出只能选支出分类、收入只能选收入分类」 */
    val categoryType: CategoryType?,
    val accountId: Long?,
    val toAccountId: Long?,
    val occurredOn: Long,
    val note: String,
    /** 校验基准「今天」（epoch day） */
    val today: Long,
    /** 当天第几分钟（0..1439），可空（历史数据或用户未设置） */
    val occurredTime: Int? = null,
    /** 收据相对路径（receipts/yyyy-MM/xxx.webp），可空 */
    val receiptPath: String? = null,
    /** 当前时刻的当天分钟数；仅当 occurredOn == today 时用于校验时间不得晚于此刻（默认不限制） */
    val currentMinuteOfDay: Int = Int.MAX_VALUE,
    /** 仅退款：被退款的原支出流水 id（可空；为空表示未关联原支出的退款） */
    val refundOfTxnId: Long? = null,
)

/** 保存校验错误（纯业务规则，文案映射在 UI 层）。 */
enum class TxnValidationError {
    UNSUPPORTED_TYPE,
    AMOUNT,
    CATEGORY_REQUIRED,
    CATEGORY_TYPE_MISMATCH,
    ACCOUNT_REQUIRED,
    TRANSFER_SAME_ACCOUNT,
    FUTURE_DATE,
    NOTE_TOO_LONG,
    NO_LEDGER,

    /** 编辑目标流水不存在 / 已删除 / 不属于当前账本 */
    TXN_NOT_FOUND,

    /** 时间不在 0..1439 分钟范围内 */
    TIME_RANGE,

    /** 今天的流水时间晚于当前时刻 */
    FUTURE_TIME,

    /** 关联的原支出不存在、已删除、不属于当前账本或不是支出流水 */
    REFUND_ORIGINAL_INVALID,

    /** 退款金额超过原支出剩余可退金额（原金额 − 其他未删除退款） */
    REFUND_EXCEEDS_ORIGINAL,

    /** 退款日期早于原支出的业务日期 */
    REFUND_DATE_BEFORE_ORIGINAL,
}

/**
 * 记一笔业务校验（方案 6.1 / 3.3 纯 Kotlin 规则，可 JVM 单测）：
 * - 金额必须在 0.01 ~ 99,999,999.99；
 * - 非转账必选分类且分类类型与流水类型一致（退款按支出分类校验）；
 * - 必须有账户；转账必须选择不同的转入账户；
 * - 业务日期不得晚于今天；今天的业务时间不得晚于当前时刻（历史日期不限时间）；备注最多 100 字。
 * 退款与原支出的关联校验（原支出存在、日期 / 累计金额限制）依赖数据库，由 [TxnRefundChecker] 在用例层完成。
 */
object TxnDraftValidator {
    const val MAX_NOTE_LENGTH = 100

    fun validate(draft: TxnDraft): TxnValidationError? {
        if (draft.type != TxnType.EXPENSE && draft.type != TxnType.INCOME &&
            draft.type != TxnType.TRANSFER && draft.type != TxnType.REFUND
        ) {
            return TxnValidationError.UNSUPPORTED_TYPE
        }
        if (!Money.isValidAmount(draft.amountCents)) return TxnValidationError.AMOUNT
        if (draft.accountId == null) return TxnValidationError.ACCOUNT_REQUIRED
        if (draft.type == TxnType.TRANSFER) {
            if (draft.toAccountId == null) return TxnValidationError.ACCOUNT_REQUIRED
            if (draft.toAccountId == draft.accountId) return TxnValidationError.TRANSFER_SAME_ACCOUNT
        } else {
            if (draft.categoryId == null) return TxnValidationError.CATEGORY_REQUIRED
            val expected = if (draft.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            if (draft.categoryType != expected) return TxnValidationError.CATEGORY_TYPE_MISMATCH
        }
        if (draft.occurredOn > draft.today) return TxnValidationError.FUTURE_DATE
        if (draft.occurredTime != null) {
            if (draft.occurredTime !in 0..DateUtil.MAX_MINUTE_OF_DAY) return TxnValidationError.TIME_RANGE
            if (draft.occurredOn == draft.today && draft.occurredTime > draft.currentMinuteOfDay) {
                return TxnValidationError.FUTURE_TIME
            }
        }
        if (draft.note.length > MAX_NOTE_LENGTH) return TxnValidationError.NOTE_TOO_LONG
        return null
    }
}
