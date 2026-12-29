package com.iwip.qingci.domain.model

import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import java.time.LocalDate
import java.time.YearMonth

/**
 * 周期记账纯规则（方案 6.9 / 8.2，可 JVM 单测）：
 * - 频率字段校验：daily 仅用 interval_n；weekly 必填 weekday；monthly 必填 day_of_month；
 *   yearly 必填 month_of_year + day_of_month；
 * - 日期序列以 start_on 为锚点：每天 / 每 N 天 = start_on + k·N；每周 = 不早于 start_on 的第一个匹配周 X 起每 7·N 天；
 *   每月 = start_on 所在月起每 N 个月的目标日（当月不足取月末）；每年 = start_on 所在年起每 N 年的目标月日（2/29 平年取 2/28）；
 * - firstOnOrAfter 求「不早于 fromDay 的第一个出现日」，nextAfter 求严格晚于某日的下一个出现日。
 */
object RecurringRules {
    /** 备注上限（与流水备注一致，方案 3.3） */
    const val MAX_NOTE_LENGTH = 100

    const val MIN_INTERVAL = 1
    const val MAX_INTERVAL = 999

    /** 补记预估 / 展示的最大计数，超出按该值封顶 */
    const val MAX_ESTIMATE = 999

    /** 推算参数（与实体解耦，方便编辑时在落库前试算）。 */
    data class Schedule(
        val freq: RecurrenceFreq,
        val intervalN: Int,
        val weekday: Int? = null,
        val dayOfMonth: Int? = null,
        val monthOfYear: Int? = null,
        val startOn: Long,
    )

    fun scheduleOf(rule: RecurringRuleEntity): Schedule = Schedule(
        freq = rule.freq,
        intervalN = rule.intervalN,
        weekday = rule.weekday,
        dayOfMonth = rule.dayOfMonth,
        monthOfYear = rule.monthOfYear,
        startOn = rule.startOn,
    )

    fun scheduleOf(
        freq: RecurrenceFreq,
        intervalN: Int,
        weekday: Int?,
        dayOfMonth: Int?,
        monthOfYear: Int?,
        startOn: Long,
    ): Schedule = Schedule(freq, intervalN, weekday, dayOfMonth, monthOfYear, startOn)

    /** 频率字段是否合法（不含金额 / 分类 / 账户引用校验）。 */
    fun isValidFrequency(
        freq: RecurrenceFreq,
        intervalN: Int,
        weekday: Int?,
        dayOfMonth: Int?,
        monthOfYear: Int?,
    ): Boolean {
        if (intervalN !in MIN_INTERVAL..MAX_INTERVAL) return false
        return when (freq) {
            RecurrenceFreq.DAILY -> true
            RecurrenceFreq.WEEKLY -> weekday != null && weekday in 1..7
            RecurrenceFreq.MONTHLY -> dayOfMonth != null && dayOfMonth in 1..31
            RecurrenceFreq.YEARLY ->
                monthOfYear != null && monthOfYear in 1..12 && dayOfMonth != null && dayOfMonth in 1..31
        }
    }

    /**
     * 不早于 [fromDay] 的第一个出现日（同时不早于 start_on）。
     * 调用前应保证频率字段合法；非法字段按最宽松解释避免崩溃（day=1 / month=1 / 当天周几）。
     */
    fun firstOnOrAfter(schedule: Schedule, fromDay: Long): Long {
        val startOn = schedule.startOn
        val lower = maxOf(fromDay, startOn)
        val n = schedule.intervalN.coerceAtLeast(1).toLong()
        return when (schedule.freq) {
            RecurrenceFreq.DAILY -> if (lower <= startOn) startOn else startOn + ceilDiv(lower - startOn, n) * n
            RecurrenceFreq.WEEKLY -> {
                val startDate = LocalDate.ofEpochDay(startOn)
                val targetDow = (schedule.weekday ?: startDate.dayOfWeek.value).coerceIn(1, 7)
                val offset = ((targetDow - startDate.dayOfWeek.value) + 7) % 7
                val first = startOn + offset
                val step = 7L * n
                if (lower <= first) first else first + ceilDiv(lower - first, step) * step
            }
            RecurrenceFreq.MONTHLY -> {
                val anchor = YearMonth.from(LocalDate.ofEpochDay(startOn))
                val day = (schedule.dayOfMonth ?: 1).coerceIn(1, 31)
                val fromMonth = YearMonth.from(LocalDate.ofEpochDay(lower))
                val monthsDiff = (fromMonth.year - anchor.year) * 12L + (fromMonth.monthValue - anchor.monthValue)
                var k = maxOf(0L, Math.floorDiv(monthsDiff, n) - 1)
                var result = Long.MIN_VALUE
                while (result == Long.MIN_VALUE) {
                    val ym = anchor.plusMonths(k * n)
                    val date = ym.atDay(minOf(day, ym.lengthOfMonth()))
                    if (date.toEpochDay() >= lower) {
                        result = date.toEpochDay()
                    } else {
                        k++
                    }
                }
                result
            }
            RecurrenceFreq.YEARLY -> {
                val anchorYear = LocalDate.ofEpochDay(startOn).year
                val month = (schedule.monthOfYear ?: 1).coerceIn(1, 12)
                val day = (schedule.dayOfMonth ?: 1).coerceIn(1, 31)
                val fromYear = LocalDate.ofEpochDay(lower).year
                var k = maxOf(0L, Math.floorDiv((fromYear - anchorYear).toLong(), n) - 1)
                var result = Long.MIN_VALUE
                while (result == Long.MIN_VALUE) {
                    val year = anchorYear + k * n
                    val ym = YearMonth.of(year.toInt(), month)
                    val date = ym.atDay(minOf(day, ym.lengthOfMonth()))
                    if (date.toEpochDay() >= lower) {
                        result = date.toEpochDay()
                    } else {
                        k++
                    }
                }
                result
            }
        }
    }

    /** 严格晚于 [day] 的下一个出现日（生成器推进用）。 */
    fun nextAfter(schedule: Schedule, day: Long): Long = firstOnOrAfter(schedule, day + 1)

    /** 闭区间 [fromDay, toDay] 内的出现次数（封顶 [MAX_ESTIMATE]，用于「预计补记 N 笔」与暂停补记数量）。 */
    fun countOccurrences(schedule: Schedule, fromDay: Long, toDay: Long): Int {
        if (toDay < fromDay) return 0
        var d = firstOnOrAfter(schedule, fromDay)
        var count = 0
        while (d <= toDay && count < MAX_ESTIMATE) {
            count++
            val next = nextAfter(schedule, d)
            if (next <= d) break
            d = next
        }
        return count
    }

    private fun ceilDiv(a: Long, b: Long): Long = (a + b - 1) / b
}
