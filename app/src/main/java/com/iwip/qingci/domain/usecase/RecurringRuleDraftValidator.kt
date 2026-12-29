package com.iwip.qingci.domain.usecase

import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.RecurringRules
import com.iwip.qingci.domain.model.TxnType

/** 新建 / 编辑周期规则的纯数据草稿（规则不记账，金额为正分）。 */
data class RecurringRuleDraft(
    val type: TxnType,
    val amountCents: Long,
    val categoryId: Long?,
    /** 所选分类的类型，用于校验「支出只能选支出分类、收入只能选收入分类」 */
    val categoryType: CategoryType?,
    val accountId: Long?,
    val toAccountId: Long?,
    val note: String,
    val freq: RecurrenceFreq,
    val intervalN: Int,
    val weekday: Int? = null,
    val dayOfMonth: Int? = null,
    val monthOfYear: Int? = null,
    val startOn: Long,
    val endOn: Long? = null,
)

/** 周期规则校验与保存错误（纯业务规则，文案映射在 UI 层）。 */
enum class RecurringRuleError {
    UNSUPPORTED_TYPE,
    AMOUNT,
    CATEGORY_REQUIRED,
    CATEGORY_TYPE_MISMATCH,
    ACCOUNT_REQUIRED,
    TRANSFER_SAME_ACCOUNT,
    NOTE_TOO_LONG,
    INVALID_FREQUENCY,
    INVALID_DATE,

    /** 账户不存在 / 已归档 / 不属于当前账本 */
    ACCOUNT_INVALID,

    /** 分类不存在 / 已归档 */
    CATEGORY_INVALID,

    NO_LEDGER,

    /** 编辑的规则不存在、已删除或不属于当前账本 */
    NOT_FOUND,
    FAILED,
}

/**
 * 周期规则纯校验（方案 6.9，可 JVM 单测）：
 * - 类型仅支持支出 / 收入 / 转账（退款不是可周期生成的类型）；
 * - 金额 0.01 ~ 99,999,999.99；非转账必选分类且类型一致；转账必选不同的转入账户；
 * - 备注 ≤ 100 字；频率字段齐全且在范围内；开始日期合法，结束日期（可空）不早于开始日期。
 */
object RecurringRuleDraftValidator {
    fun validate(draft: RecurringRuleDraft): RecurringRuleError? {
        if (draft.type != TxnType.EXPENSE && draft.type != TxnType.INCOME && draft.type != TxnType.TRANSFER) {
            return RecurringRuleError.UNSUPPORTED_TYPE
        }
        if (!Money.isValidAmount(draft.amountCents)) return RecurringRuleError.AMOUNT
        if (draft.accountId == null) return RecurringRuleError.ACCOUNT_REQUIRED
        if (draft.type == TxnType.TRANSFER) {
            if (draft.toAccountId == null) return RecurringRuleError.ACCOUNT_REQUIRED
            if (draft.toAccountId == draft.accountId) return RecurringRuleError.TRANSFER_SAME_ACCOUNT
        } else {
            if (draft.categoryId == null) return RecurringRuleError.CATEGORY_REQUIRED
            val expected = if (draft.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            if (draft.categoryType != expected) return RecurringRuleError.CATEGORY_TYPE_MISMATCH
        }
        if (draft.note.length > RecurringRules.MAX_NOTE_LENGTH) return RecurringRuleError.NOTE_TOO_LONG
        if (!RecurringRules.isValidFrequency(draft.freq, draft.intervalN, draft.weekday, draft.dayOfMonth, draft.monthOfYear)) {
            return RecurringRuleError.INVALID_FREQUENCY
        }
        if (draft.startOn < DateUtil.MIN_SELECTABLE_EPOCH_DAY) return RecurringRuleError.INVALID_DATE
        if (draft.endOn != null && draft.endOn < draft.startOn) return RecurringRuleError.INVALID_DATE
        return null
    }
}
