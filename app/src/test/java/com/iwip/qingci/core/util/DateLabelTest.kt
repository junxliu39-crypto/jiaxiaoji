package com.iwip.qingci.core.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DateLabelTest {

    private val today = LocalDate.of(2026, 12, 25).toEpochDay()

    @Test
    fun formatDateLabel_todayAndYesterday() {
        assertEquals("今天", DateUtil.formatDateLabel(today, today))
        assertEquals("昨天", DateUtil.formatDateLabel(today - 1, today))
    }

    @Test
    fun formatDateLabel_sameYearOmitsYear() {
        assertEquals("12月20日", DateUtil.formatDateLabel(LocalDate.of(2026, 12, 20).toEpochDay(), today))
        assertEquals("1月1日", DateUtil.formatDateLabel(LocalDate.of(2026, 1, 1).toEpochDay(), today))
    }

    @Test
    fun formatDateLabel_otherYearKeepsYear() {
        assertEquals("2025年12月31日", DateUtil.formatDateLabel(LocalDate.of(2025, 12, 31).toEpochDay(), today))
        assertEquals("1970年1月1日", DateUtil.formatDateLabel(0L, today))
    }

    @Test
    fun utcMillis_roundTripsEpochDay() {
        listOf(0L, 1L, today - 1, today).forEach { day ->
            val millis = DateUtil.epochDayToUtcMillis(day)
            assertEquals(day, DateUtil.utcMillisToEpochDay(millis))
        }
        assertEquals(0L, DateUtil.MIN_SELECTABLE_EPOCH_DAY)
    }
}
