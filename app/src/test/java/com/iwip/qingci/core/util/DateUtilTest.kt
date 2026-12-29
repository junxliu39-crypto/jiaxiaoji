package com.iwip.qingci.core.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class DateUtilTest {

    @Test
    fun monthRange_coversWholeNaturalMonth() {
        val dec2026 = DateUtil.monthRange(YearMonth.of(2026, 12))
        assertEquals(LocalDate.of(2026, 12, 1).toEpochDay(), dec2026.first)
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), dec2026.last)
        assertEquals(31L, dec2026.last - dec2026.first + 1)
    }

    @Test
    fun monthRange_handlesLeapAndCommonFebruary() {
        val feb2024 = DateUtil.monthRange(YearMonth.of(2024, 2))
        assertEquals(29L, feb2024.last - feb2024.first + 1)

        val feb2026 = DateUtil.monthRange(YearMonth.of(2026, 2))
        assertEquals(28L, feb2026.last - feb2026.first + 1)
    }

    @Test
    fun formatMonth_isChineseReadable() {
        assertEquals("2026年12月", DateUtil.formatMonth(YearMonth.of(2026, 12)))
        assertEquals("2027年1月", DateUtil.formatMonth(YearMonth.of(2027, 1)))
    }

    @Test
    fun formatEpochDay_isChineseReadable() {
        assertEquals("2026年12月25日", DateUtil.formatEpochDay(LocalDate.of(2026, 12, 25).toEpochDay()))
    }

    @Test
    fun formatDayHeading_usesRelativeNameAndChineseWeekday() {
        val today = LocalDate.of(2026, 12, 25).toEpochDay() // 周五
        assertEquals("今天 · 12月25日 周五", DateUtil.formatDayHeading(today, today))
        assertEquals("昨天 · 12月24日 周四", DateUtil.formatDayHeading(today - 1, today))
        assertEquals("12月20日 周日", DateUtil.formatDayHeading(today - 5, today))
        assertEquals("2025年12月31日 周三", DateUtil.formatDayHeading(LocalDate.of(2025, 12, 31).toEpochDay(), today))
    }

    @Test
    fun currentMonthOf_andMinMonth() {
        assertEquals(YearMonth.of(2026, 12), DateUtil.currentMonthOf(LocalDate.of(2026, 12, 25).toEpochDay()))
        assertEquals(YearMonth.of(1970, 1), DateUtil.MIN_MONTH)
    }

    @Test
    fun todayAndCurrentMonth_useGivenClock() {
        val clock = Clock.fixed(Instant.parse("2026-12-25T01:00:00Z"), ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026, 12, 25).toEpochDay(), DateUtil.today(clock))
        assertEquals(YearMonth.of(2026, 12), DateUtil.currentMonth(clock))
    }

    @Test
    fun yearRange_coversWholeNaturalYear_includingLeapYear() {
        val y2026 = DateUtil.yearRange(2026)
        assertEquals(LocalDate.of(2026, 1, 1).toEpochDay(), y2026.first)
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), y2026.last)
        assertEquals(365L, y2026.last - y2026.first + 1)

        val y2024 = DateUtil.yearRange(2024)
        assertEquals(366L, y2024.last - y2024.first + 1)
    }

    @Test
    fun formatYear_andFormatShortDate() {
        assertEquals("2026年", DateUtil.formatYear(2026))
        val today = LocalDate.of(2026, 12, 25).toEpochDay()
        assertEquals("12月1日", DateUtil.formatShortDate(LocalDate.of(2026, 12, 1).toEpochDay(), today))
        assertEquals("2025年12月31日", DateUtil.formatShortDate(LocalDate.of(2025, 12, 31).toEpochDay(), today))
    }
}
