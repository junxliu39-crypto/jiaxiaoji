package com.iwip.qingci.domain.model

import com.iwip.qingci.domain.usecase.RecurringRuleDraft
import com.iwip.qingci.domain.usecase.RecurringRuleDraftValidator
import com.iwip.qingci.domain.usecase.RecurringRuleError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 周期记账纯规则单测：频率字段校验、日 / 周 / 月 / 年推算（月末夹取、闰年 2/29、跨年、interval_n）与草稿校验。 */
class RecurringRulesTest {

    private fun day(year: Int, month: Int, dayOfMonth: Int): Long =
        LocalDate.of(year, month, dayOfMonth).toEpochDay()

    private fun schedule(
        freq: RecurrenceFreq,
        intervalN: Int = 1,
        weekday: Int? = null,
        dayOfMonth: Int? = null,
        monthOfYear: Int? = null,
        startOn: Long,
    ): RecurringRules.Schedule = RecurringRules.scheduleOf(
        freq = freq,
        intervalN = intervalN,
        weekday = weekday,
        dayOfMonth = dayOfMonth,
        monthOfYear = monthOfYear,
        startOn = startOn,
    )

    @Test
    fun validateFrequency_enforcesRequiredFieldsAndRanges() {
        assertTrue(RecurringRules.isValidFrequency(RecurrenceFreq.DAILY, 1, null, null, null))
        assertTrue(RecurringRules.isValidFrequency(RecurrenceFreq.DAILY, 999, null, null, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.DAILY, 0, null, null, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.DAILY, 1000, null, null, null))

        assertTrue(RecurringRules.isValidFrequency(RecurrenceFreq.WEEKLY, 2, 1, null, null))
        assertTrue(RecurringRules.isValidFrequency(RecurrenceFreq.WEEKLY, 2, 7, null, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.WEEKLY, 2, null, null, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.WEEKLY, 2, 0, null, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.WEEKLY, 2, 8, null, null))

        assertTrue(RecurringRules.isValidFrequency(RecurrenceFreq.MONTHLY, 1, null, 31, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.MONTHLY, 1, null, null, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.MONTHLY, 1, null, 0, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.MONTHLY, 1, null, 32, null))

        assertTrue(RecurringRules.isValidFrequency(RecurrenceFreq.YEARLY, 1, null, 29, 2))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.YEARLY, 1, null, 29, null))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.YEARLY, 1, null, 29, 13))
        assertFalse(RecurringRules.isValidFrequency(RecurrenceFreq.YEARLY, 1, null, null, 2))
    }

    @Test
    fun daily_firstNextAndCountRespectInterval() {
        val start = day(2026, 1, 1)
        val daily = schedule(RecurrenceFreq.DAILY, 1, startOn = start)
        assertEquals(start, RecurringRules.firstOnOrAfter(daily, start))
        assertEquals(day(2026, 1, 2), RecurringRules.nextAfter(daily, start))
        assertEquals(11, RecurringRules.countOccurrences(daily, start, day(2026, 1, 11)))
        assertEquals(0, RecurringRules.countOccurrences(daily, start, day(2025, 12, 31)))

        val everyThree = schedule(RecurrenceFreq.DAILY, 3, startOn = start)
        assertEquals(day(2026, 1, 4), RecurringRules.firstOnOrAfter(everyThree, day(2026, 1, 2)))
        assertEquals(day(2026, 1, 7), RecurringRules.nextAfter(everyThree, day(2026, 1, 4)))
        assertEquals(4, RecurringRules.countOccurrences(everyThree, start, day(2026, 1, 10)))
        // 开始日期晚于 from：首次即 start_on 本身
        val futureStart = schedule(RecurrenceFreq.DAILY, 3, startOn = day(2026, 2, 1))
        assertEquals(day(2026, 2, 1), RecurringRules.firstOnOrAfter(futureStart, day(2026, 1, 1)))
    }

    @Test
    fun weekly_anchorsAtFirstMatchingWeekdayOnOrAfterStart() {
        // 2026-01-07 是周三（dayOfWeek=3），2026-01-05 是周一
        val start = day(2026, 1, 7)
        assertEquals(3, LocalDate.ofEpochDay(start).dayOfWeek.value)

        val monday = schedule(RecurrenceFreq.WEEKLY, 1, weekday = 1, startOn = start)
        assertEquals(day(2026, 1, 12), RecurringRules.firstOnOrAfter(monday, start))
        assertEquals(day(2026, 1, 19), RecurringRules.nextAfter(monday, day(2026, 1, 12)))

        val wednesday = schedule(RecurrenceFreq.WEEKLY, 1, weekday = 3, startOn = start)
        assertEquals(start, RecurringRules.firstOnOrAfter(wednesday, start))
        assertEquals(day(2026, 1, 14), RecurringRules.nextAfter(wednesday, start))

        // 每 2 周的周一：2026-01-12、2026-01-26
        val biweekly = schedule(RecurrenceFreq.WEEKLY, 2, weekday = 1, startOn = start)
        assertEquals(day(2026, 1, 12), RecurringRules.firstOnOrAfter(biweekly, start))
        assertEquals(day(2026, 1, 26), RecurringRules.nextAfter(biweekly, day(2026, 1, 12)))
        assertEquals(2, RecurringRules.countOccurrences(biweekly, start, day(2026, 1, 31)))
        assertEquals(day(2026, 2, 9), RecurringRules.nextAfter(biweekly, day(2026, 1, 26)))
    }

    @Test
    fun monthly_clampsToMonthEnd_andAnchorsAtStartMonth() {
        // 2026-01-31 起每月 31 日：1/31、2/28、3/31、4/30
        val monthEnd = schedule(RecurrenceFreq.MONTHLY, 1, dayOfMonth = 31, startOn = day(2026, 1, 31))
        assertEquals(day(2026, 1, 31), RecurringRules.firstOnOrAfter(monthEnd, day(2026, 1, 31)))
        assertEquals(day(2026, 2, 28), RecurringRules.nextAfter(monthEnd, day(2026, 1, 31)))
        assertEquals(day(2026, 3, 31), RecurringRules.nextAfter(monthEnd, day(2026, 2, 28)))
        assertEquals(day(2026, 4, 30), RecurringRules.nextAfter(monthEnd, day(2026, 3, 31)))
        assertEquals(day(2027, 1, 31), RecurringRules.firstOnOrAfter(monthEnd, day(2027, 1, 20)))

        // 闰年 2 月夹取到 29：2024-01-31 起每月 31 日
        val leap = schedule(RecurrenceFreq.MONTHLY, 1, dayOfMonth = 31, startOn = day(2024, 1, 31))
        assertEquals(day(2024, 2, 29), RecurringRules.nextAfter(leap, day(2024, 1, 31)))

        // start_on 在月中、目标日已过：首次落到下个月（2026-01-20 起每月 5 日 → 2/5）
        val midMonth = schedule(RecurrenceFreq.MONTHLY, 1, dayOfMonth = 5, startOn = day(2026, 1, 20))
        assertEquals(day(2026, 2, 5), RecurringRules.firstOnOrAfter(midMonth, day(2026, 1, 20)))
        assertEquals(day(2026, 3, 5), RecurringRules.nextAfter(midMonth, day(2026, 2, 5)))

        // 每 2 个月：锚定起算月（1 月）→ 1/5（早于 start 跳过）、3/5、5/5
        val everyTwoMonths = schedule(RecurrenceFreq.MONTHLY, 2, dayOfMonth = 5, startOn = day(2026, 1, 20))
        assertEquals(day(2026, 3, 5), RecurringRules.firstOnOrAfter(everyTwoMonths, day(2026, 1, 20)))
        assertEquals(day(2026, 5, 5), RecurringRules.nextAfter(everyTwoMonths, day(2026, 3, 5)))
        assertEquals(2, RecurringRules.countOccurrences(everyTwoMonths, day(2026, 1, 20), day(2026, 6, 1)))
        assertEquals(3, RecurringRules.countOccurrences(everyTwoMonths, day(2026, 1, 20), day(2026, 7, 5)))
    }

    @Test
    fun yearly_handlesLeapDayAndCrossYear() {
        // 2024-02-29 起每年 2/29：2024/2/29、2025/2/28、2026/2/28 … 2028/2/29
        val yearly = schedule(RecurrenceFreq.YEARLY, 1, dayOfMonth = 29, monthOfYear = 2, startOn = day(2024, 2, 29))
        assertEquals(day(2024, 2, 29), RecurringRules.firstOnOrAfter(yearly, day(2024, 1, 1)))
        assertEquals(day(2025, 2, 28), RecurringRules.nextAfter(yearly, day(2024, 2, 29)))
        assertEquals(day(2026, 2, 28), RecurringRules.nextAfter(yearly, day(2025, 2, 28)))
        assertEquals(5, RecurringRules.countOccurrences(yearly, day(2024, 1, 1), day(2028, 12, 31)))
        assertEquals(day(2028, 2, 29), RecurringRules.nextAfter(yearly, day(2027, 2, 28)))

        // 每 4 年 2/29：2024 → 2028
        val leapEveryFour = schedule(RecurrenceFreq.YEARLY, 4, dayOfMonth = 29, monthOfYear = 2, startOn = day(2024, 2, 29))
        assertEquals(day(2028, 2, 29), RecurringRules.nextAfter(leapEveryFour, day(2024, 2, 29)))

        // start_on 晚于当年的目标月日：跨年到下一年（2026-12-25 起每年 1/1 → 2027-01-01）
        val crossYear = schedule(RecurrenceFreq.YEARLY, 1, dayOfMonth = 1, monthOfYear = 1, startOn = day(2026, 12, 25))
        assertEquals(day(2027, 1, 1), RecurringRules.firstOnOrAfter(crossYear, day(2026, 12, 25)))
        assertEquals(day(2028, 1, 1), RecurringRules.nextAfter(crossYear, day(2027, 1, 1)))
    }

    @Test
    fun draftValidator_enforcesAllFields() {
        val start = day(2026, 1, 1)
        val valid = RecurringRuleDraft(
            type = TxnType.EXPENSE,
            amountCents = 300_000,
            categoryId = 1L,
            categoryType = CategoryType.EXPENSE,
            accountId = 1L,
            toAccountId = null,
            note = "房租",
            freq = RecurrenceFreq.MONTHLY,
            intervalN = 1,
            dayOfMonth = 5,
            startOn = start,
        )
        assertNull(RecurringRuleDraftValidator.validate(valid))
        assertEquals(
            RecurringRuleError.UNSUPPORTED_TYPE,
            RecurringRuleDraftValidator.validate(valid.copy(type = TxnType.REFUND)),
        )
        assertEquals(
            RecurringRuleError.AMOUNT,
            RecurringRuleDraftValidator.validate(valid.copy(amountCents = 0)),
        )
        assertEquals(
            RecurringRuleError.CATEGORY_REQUIRED,
            RecurringRuleDraftValidator.validate(valid.copy(categoryId = null)),
        )
        assertEquals(
            RecurringRuleError.CATEGORY_TYPE_MISMATCH,
            RecurringRuleDraftValidator.validate(valid.copy(categoryType = CategoryType.INCOME)),
        )
        val transfer = valid.copy(type = TxnType.TRANSFER, categoryId = null, categoryType = null, toAccountId = 1L)
        assertEquals(
            RecurringRuleError.TRANSFER_SAME_ACCOUNT,
            RecurringRuleDraftValidator.validate(transfer),
        )
        assertNull(RecurringRuleDraftValidator.validate(transfer.copy(toAccountId = 2L)))
        assertEquals(
            RecurringRuleError.NOTE_TOO_LONG,
            RecurringRuleDraftValidator.validate(valid.copy(note = "字".repeat(101))),
        )
        assertEquals(
            RecurringRuleError.INVALID_FREQUENCY,
            RecurringRuleDraftValidator.validate(valid.copy(dayOfMonth = null)),
        )
        assertEquals(
            RecurringRuleError.INVALID_FREQUENCY,
            RecurringRuleDraftValidator.validate(valid.copy(freq = RecurrenceFreq.WEEKLY, weekday = null)),
        )
        assertEquals(
            RecurringRuleError.INVALID_DATE,
            RecurringRuleDraftValidator.validate(valid.copy(startOn = -1)),
        )
        assertEquals(
            RecurringRuleError.INVALID_DATE,
            RecurringRuleDraftValidator.validate(valid.copy(endOn = start - 1)),
        )
    }
}
