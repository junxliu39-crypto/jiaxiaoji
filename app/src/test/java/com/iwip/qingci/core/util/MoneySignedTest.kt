package com.iwip.qingci.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 有符号金额解析（账户期初余额）：正数普通余额、负数表示信用卡 / 应付欠款。 */
class MoneySignedTest {

    @Test
    fun parsesPositiveNegativeAndZero() {
        assertEquals(0L, Money.parseSignedToCents("0"))
        assertEquals(150_000L, Money.parseSignedToCents("1500"))
        assertEquals(-150_000L, Money.parseSignedToCents("-1500"))
        assertEquals(-50L, Money.parseSignedToCents("-0.5"))
        assertEquals(1_234L, Money.parseSignedToCents(" 12.34 "))
        assertEquals(-99_999_999_999L, Money.parseSignedToCents("-999999999.99"))
    }

    @Test
    fun rejectsMalformedInput() {
        assertNull(Money.parseSignedToCents(""))
        assertNull(Money.parseSignedToCents("   "))
        assertNull(Money.parseSignedToCents("-"))
        assertNull(Money.parseSignedToCents("--1"))
        assertNull(Money.parseSignedToCents("1.234"))
        assertNull(Money.parseSignedToCents("1234567890"))
        assertNull(Money.parseSignedToCents("1,500"))
        assertNull(Money.parseSignedToCents("abc"))
        assertNull(Money.parseSignedToCents("12.3.4"))
    }

    @Test
    fun roundTripsWithPlainString() {
        assertEquals("-1500.00", Money.toPlainString(-150_000L))
        assertEquals(-150_000L, Money.parseSignedToCents(Money.toPlainString(-150_000L)))
        assertEquals(0L, Money.parseSignedToCents(Money.toPlainString(0L)))
    }
}
