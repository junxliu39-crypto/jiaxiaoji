package com.iwip.qingci.core.util

import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/**
 * 业务日期工具：occurred_on 存 epoch day（Long），统计区间按设备当前时区的自然月。
 * minSdk 26，可直接使用 java.time，无需 desugaring。
 */
object DateUtil {
    fun today(clock: Clock = Clock.systemDefaultZone()): Long = LocalDate.now(clock).toEpochDay()

    fun currentMonth(clock: Clock = Clock.systemDefaultZone()): YearMonth = YearMonth.now(clock)

    /** 自然月闭区间 [首日 epoch day, 末日 epoch day]。 */
    fun monthRange(month: YearMonth): LongRange =
        month.atDay(1).toEpochDay()..month.atEndOfMonth().toEpochDay()

    /** 自然年闭区间 [1 月 1 日, 12 月 31 日]（统计页年度维度）。 */
    fun yearRange(year: Int): LongRange =
        LocalDate.of(year, 1, 1).toEpochDay()..LocalDate.of(year, 12, 31).toEpochDay()

    /** "2026年12月" */
    fun formatMonth(month: YearMonth): String = "${month.year}年${month.monthValue}月"

    /** "2026年" */
    fun formatYear(year: Int): String = "${year}年"

    /** "2026年12月25日" */
    fun formatEpochDay(epochDay: Long): String {
        val date = LocalDate.ofEpochDay(epochDay)
        return "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
    }

    /** 静态短日期（下钻标题等）：今年内 "12月25日"，跨年 "2025年12月25日"。 */
    fun formatShortDate(epochDay: Long, today: Long = today()): String {
        val date = LocalDate.ofEpochDay(epochDay)
        val todayDate = LocalDate.ofEpochDay(today)
        return if (date.year == todayDate.year) {
            "${date.monthValue}月${date.dayOfMonth}日"
        } else {
            "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
        }
    }

    /**
     * 记一笔日期胶囊文案：今天 / 昨天 / 今年内 "M月d日" / 跨年 "yyyy年M月d日"。
     * [today] 便于单测固定基准日。
     */
    fun formatDateLabel(epochDay: Long, today: Long = today()): String {
        if (epochDay == today) return "今天"
        if (epochDay == today - 1) return "昨天"
        return formatShortDate(epochDay, today)
    }

    /**
     * 明细日期组头（方案 6.2）："今天 · 12月25日 周五" / "昨天 · 12月24日 周四" / "12月20日 周日"；
     * 跨年日期带年份（"2025年12月31日 周三"）。[today] 便于单测固定基准日。
     */
    fun formatDayHeading(epochDay: Long, today: Long = today()): String {
        val date = LocalDate.ofEpochDay(epochDay)
        val todayYear = LocalDate.ofEpochDay(today).year
        val md = if (date.year == todayYear) {
            "${date.monthValue}月${date.dayOfMonth}日"
        } else {
            "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
        }
        val week = "周" + "一二三四五六日"[date.dayOfWeek.value - 1]
        return when (epochDay) {
            today -> "今天 · $md $week"
            today - 1 -> "昨天 · $md $week"
            else -> "$md $week"
        }
    }

    /** 业务月份可回溯下限：1970-01（与日期选择下限一致）。 */
    val MIN_MONTH: YearMonth = YearMonth.of(1970, 1)

    /** 明细页「本月」上限：today 所在自然月。 */
    fun currentMonthOf(epochDay: Long): YearMonth = YearMonth.from(LocalDate.ofEpochDay(epochDay))

    // ---- DatePicker（UTC 毫秒，按日对齐）与 epoch day 互转 ----

    private const val MILLIS_PER_DAY = 86_400_000L

    fun epochDayToUtcMillis(epochDay: Long): Long = epochDay * MILLIS_PER_DAY

    fun utcMillisToEpochDay(utcMillis: Long): Long = Math.floorDiv(utcMillis, MILLIS_PER_DAY)

    /** 日期选择器可选范围下限：1970-01-01（epoch day 0）。 */
    const val MIN_SELECTABLE_EPOCH_DAY = 0L

    // ---- 时分（occurred_time 存当天第几分钟 0..1439） ----

    const val MINUTES_PER_DAY = 1440
    const val MAX_MINUTE_OF_DAY = 1439

    /** 当前时刻的当天分钟数（记一笔默认时间与「不能晚于当前时间」校验）。 */
    fun minuteOfDayNow(clock: Clock = Clock.systemDefaultZone()): Int {
        val time = LocalTime.now(clock)
        return time.hour * 60 + time.minute
    }

    /** 当天第几分钟 → "HH:mm"（24 小时制，超出范围钳制）。 */
    fun formatTime(minuteOfDay: Int): String {
        val clamped = minuteOfDay.coerceIn(0, MAX_MINUTE_OF_DAY)
        return String.format(Locale.ROOT, "%02d:%02d", clamped / 60, clamped % 60)
    }
}
