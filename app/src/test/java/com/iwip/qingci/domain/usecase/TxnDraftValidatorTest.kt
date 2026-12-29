package com.iwip.qingci.domain.usecase

import com.iwip.qingci.core.util.Money
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TxnDraftValidatorTest {

    private val today = 20_800L

    private fun draft(
        type: TxnType = TxnType.EXPENSE,
        amount: Long = 1500L,
        categoryId: Long? = 1L,
        categoryType: CategoryType? = if (type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE,
        accountId: Long? = 1L,
        toAccountId: Long? = null,
        occurredOn: Long = today,
        note: String = "",
        occurredTime: Int? = null,
        receiptPath: String? = null,
        currentMinuteOfDay: Int = Int.MAX_VALUE,
    ) = TxnDraft(
        type = type,
        amountCents = amount,
        categoryId = categoryId,
        categoryType = categoryType,
        accountId = accountId,
        toAccountId = toAccountId,
        occurredOn = occurredOn,
        note = note,
        today = today,
        occurredTime = occurredTime,
        receiptPath = receiptPath,
        currentMinuteOfDay = currentMinuteOfDay,
    )

    @Test
    fun validExpense_income_transfer_pass() {
        assertNull(TxnDraftValidator.validate(draft()))
        assertNull(
            TxnDraftValidator.validate(
                draft(type = TxnType.INCOME, categoryId = 15L, categoryType = CategoryType.INCOME),
            ),
        )
        assertNull(
            TxnDraftValidator.validate(
                draft(type = TxnType.TRANSFER, categoryId = null, categoryType = null, toAccountId = 2L),
            ),
        )
    }

    @Test
    fun amount_mustBeWithinRange() {
        assertEquals(TxnValidationError.AMOUNT, TxnDraftValidator.validate(draft(amount = 0L)))
        assertEquals(TxnValidationError.AMOUNT, TxnDraftValidator.validate(draft(amount = -1L)))
        assertEquals(TxnValidationError.AMOUNT, TxnDraftValidator.validate(draft(amount = Money.MAX_CENTS + 1)))
        assertNull(TxnDraftValidator.validate(draft(amount = Money.MIN_CENTS)))
        assertNull(TxnDraftValidator.validate(draft(amount = Money.MAX_CENTS)))
    }

    @Test
    fun category_requiredForExpenseAndIncome_andTypeMustMatch() {
        assertEquals(
            TxnValidationError.CATEGORY_REQUIRED,
            TxnDraftValidator.validate(draft(categoryId = null, categoryType = null)),
        )
        assertEquals(
            TxnValidationError.CATEGORY_TYPE_MISMATCH,
            TxnDraftValidator.validate(draft(categoryType = CategoryType.INCOME)),
        )
        assertEquals(
            TxnValidationError.CATEGORY_TYPE_MISMATCH,
            TxnDraftValidator.validate(
                draft(type = TxnType.INCOME, categoryId = 15L, categoryType = CategoryType.EXPENSE),
            ),
        )
    }

    @Test
    fun transfer_requiresDifferentAccounts_andIgnoresCategory() {
        assertEquals(
            TxnValidationError.ACCOUNT_REQUIRED,
            TxnDraftValidator.validate(draft(type = TxnType.TRANSFER, categoryId = null, categoryType = null)),
        )
        assertEquals(
            TxnValidationError.TRANSFER_SAME_ACCOUNT,
            TxnDraftValidator.validate(
                draft(type = TxnType.TRANSFER, categoryId = null, categoryType = null, accountId = 1L, toAccountId = 1L),
            ),
        )
        assertNull(
            TxnDraftValidator.validate(
                draft(type = TxnType.TRANSFER, categoryId = 999L, categoryType = CategoryType.INCOME, toAccountId = 2L),
            ),
        )
    }

    @Test
    fun account_required() {
        assertEquals(TxnValidationError.ACCOUNT_REQUIRED, TxnDraftValidator.validate(draft(accountId = null)))
    }

    @Test
    fun date_rejectsFutureOnly() {
        assertNull(TxnDraftValidator.validate(draft(occurredOn = today - 365)))
        assertNull(TxnDraftValidator.validate(draft(occurredOn = today)))
        assertEquals(
            TxnValidationError.FUTURE_DATE,
            TxnDraftValidator.validate(draft(occurredOn = today + 1)),
        )
    }

    @Test
    fun note_limitIs100Chars() {
        assertNull(TxnDraftValidator.validate(draft(note = "字".repeat(100))))
        assertEquals(
            TxnValidationError.NOTE_TOO_LONG,
            TxnDraftValidator.validate(draft(note = "字".repeat(101))),
        )
    }

    @Test
    fun refund_usesExpenseCategory() {
        assertNull(TxnDraftValidator.validate(draft(type = TxnType.REFUND)))
        assertEquals(
            TxnValidationError.CATEGORY_REQUIRED,
            TxnDraftValidator.validate(draft(type = TxnType.REFUND, categoryId = null, categoryType = null)),
        )
        assertEquals(
            TxnValidationError.CATEGORY_TYPE_MISMATCH,
            TxnDraftValidator.validate(
                draft(type = TxnType.REFUND, categoryId = 15L, categoryType = CategoryType.INCOME),
            ),
        )
        // 退款与原支出的关联校验依赖数据库，由 TxnRefundChecker 负责，这里只校验纯规则
        assertEquals(
            TxnValidationError.AMOUNT,
            TxnDraftValidator.validate(draft(type = TxnType.REFUND, amount = 0L)),
        )
    }

    @Test
    fun occurredTime_mustBeWithinDayRange() {
        assertNull(TxnDraftValidator.validate(draft(occurredTime = 0)))
        assertNull(TxnDraftValidator.validate(draft(occurredTime = 1439)))
        assertEquals(TxnValidationError.TIME_RANGE, TxnDraftValidator.validate(draft(occurredTime = -1)))
        assertEquals(TxnValidationError.TIME_RANGE, TxnDraftValidator.validate(draft(occurredTime = 1440)))
    }

    @Test
    fun todayTime_cannotBeInFuture_butPastDatesAreUnrestricted() {
        // 今天 10:00：允许 10:00 及之前，拒绝 10:01
        assertNull(TxnDraftValidator.validate(draft(occurredOn = today, occurredTime = 600, currentMinuteOfDay = 600)))
        assertEquals(
            TxnValidationError.FUTURE_TIME,
            TxnDraftValidator.validate(draft(occurredOn = today, occurredTime = 601, currentMinuteOfDay = 600)),
        )
        // 昨天 23:59 不受当前时刻限制
        assertNull(TxnDraftValidator.validate(draft(occurredOn = today - 1, occurredTime = 1439, currentMinuteOfDay = 0)))
        // 未设置时间不校验
        assertNull(TxnDraftValidator.validate(draft(occurredOn = today, occurredTime = null, currentMinuteOfDay = 0)))
    }

    @Test
    fun receiptPath_isOptionalAndNotRangeChecked() {
        assertNull(TxnDraftValidator.validate(draft(receiptPath = null)))
        assertNull(TxnDraftValidator.validate(draft(receiptPath = "receipts/2026-12/a.webp")))
    }
}
