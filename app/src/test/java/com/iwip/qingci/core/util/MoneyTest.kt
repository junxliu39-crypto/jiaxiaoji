package com.iwip.qingci.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyTest {

    @Test
    fun format_groupsThousandsAndKeepsTwoDecimals() {
        assertEquals("¥0.00", Money.format(0))
        assertEquals("¥0.05", Money.format(5))
        assertEquals("¥15.50", Money.format(1550))
        assertEquals("¥1,234.56", Money.format(123456))
        assertEquals("¥1,234,567.89", Money.format(123456789))
        assertEquals("¥99,999,999.99", Money.format(Money.MAX_CENTS))
    }

    @Test
    fun format_negativePutsMinusBeforeSymbol() {
        assertEquals("-¥5.00", Money.format(-500))
        assertEquals("-¥1,234.56", Money.format(-123456))
        assertEquals("-¥0.05", Money.format(-5))
    }

    @Test
    fun format_withoutSymbol() {
        assertEquals("1,234.56", Money.format(123456, withSymbol = false))
        assertEquals("-5.00", Money.format(-500, withSymbol = false))
    }

    @Test
    fun toPlainString_isCsvFriendly() {
        assertEquals("0.00", Money.toPlainString(0))
        assertEquals("15.50", Money.toPlainString(1550))
        assertEquals("5.00", Money.toPlainString(500))
        assertEquals("1234567.89", Money.toPlainString(123456789))
        assertEquals("0.05", Money.toPlainString(5))
        assertEquals("-0.05", Money.toPlainString(-5))
    }

    @Test
    fun parseToCents_acceptsValidInput() {
        assertEquals(1200L, Money.parseToCents("12"))
        assertEquals(1250L, Money.parseToCents("12.5"))
        assertEquals(1250L, Money.parseToCents("12.50"))
        assertEquals(1L, Money.parseToCents("0.01"))
        assertEquals(800L, Money.parseToCents(" 8 "))
        assertEquals(999_999_999_00L, Money.parseToCents("999999999"))
    }

    @Test
    fun parseToCents_rejectsMalformedInput() {
        assertNull(Money.parseToCents(""))
        assertNull(Money.parseToCents("   "))
        assertNull(Money.parseToCents("abc"))
        assertNull(Money.parseToCents("-1"))
        assertNull(Money.parseToCents("1.234"))
        assertNull(Money.parseToCents("1.2.3"))
        assertNull(Money.parseToCents(".5"))
        assertNull(Money.parseToCents("12."))
        assertNull(Money.parseToCents("1234567890")) // 超过 9 位整数
        assertNull(Money.parseToCents("1e3"))
    }

    @Test
    fun parseToCents_onlyChecksFormat_rangeIsSeparate() {
        val cents = Money.parseToCents("999999999")!!
        assertEquals(99_999_999_900L, cents)
        assertFalse(Money.isValidAmount(cents)) // 超过单笔上限 ¥99,999,999.99
    }

    @Test
    fun isValidAmount_boundaries() {
        assertFalse(Money.isValidAmount(0))
        assertFalse(Money.isValidAmount(-1))
        assertTrue(Money.isValidAmount(Money.MIN_CENTS))
        assertTrue(Money.isValidAmount(Money.MAX_CENTS))
        assertFalse(Money.isValidAmount(Money.MAX_CENTS + 1))
    }
}
