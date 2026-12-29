package com.iwip.qingci.core.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** 时分工具：occurred_time（当天第几分钟）格式化为 HH:mm 与当前分钟数。 */
class TimeFormatTest {

    @Test
    fun formatTime_padsHoursAndMinutes() {
        assertEquals("00:00", DateUtil.formatTime(0))
        assertEquals("09:05", DateUtil.formatTime(9 * 60 + 5))
        assertEquals("16:21", DateUtil.formatTime(16 * 60 + 21))
        assertEquals("23:59", DateUtil.formatTime(DateUtil.MAX_MINUTE_OF_DAY))
    }

    @Test
    fun formatTime_clampsOutOfRange() {
        assertEquals("00:00", DateUtil.formatTime(-1))
        assertEquals("23:59", DateUtil.formatTime(9999))
    }

    @Test
    fun minuteOfDayNow_usesGivenClock() {
        val clock = Clock.fixed(Instant.parse("2026-12-25T07:08:30Z"), ZoneOffset.UTC)
        assertEquals(7 * 60 + 8, DateUtil.minuteOfDayNow(clock))
    }

    @Test
    fun minutesPerDay_matchesMaxMinute() {
        assertEquals(1440, DateUtil.MINUTES_PER_DAY)
        assertEquals(1439, DateUtil.MAX_MINUTE_OF_DAY)
    }
}
