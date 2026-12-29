package com.iwip.qingci.domain.model

import com.iwip.qingci.core.util.DateUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** 统计口径（方案 6.7）：退款冲减、收支切换、排行排序、趋势分桶、期间切换与下钻目标。 */
class StatsCalculatorTest {

    private val dec = StatsPeriod(StatsDimension.MONTH, YearMonth.of(2026, 12))
    private val food = StatsCategoryMeta(1, "餐饮", "food", "#C2603F")
    private val transport = StatsCategoryMeta(2, "交通", "bus", "#2F6FD0")
    private val salary = StatsCategoryMeta(3, "工资", "wallet", "#1F9D63")
    private val categories = mapOf(1L to food, 2L to transport, 3L to salary)

    private fun day(
        epochDay: Long,
        expense: Long,
        income: Long,
        expenseCount: Int,
        incomeCount: Int,
    ) = StatsDayAmount(epochDay, expense, income, expenseCount, incomeCount)

    private fun category(
        id: Long?,
        expense: Long,
        income: Long,
        expenseCount: Int,
        incomeCount: Int,
    ) = StatsCategoryAmount(id, expense, income, expenseCount, incomeCount)

    @Test
    fun monthExpense_refundsOffsetPerCategory_andIncomeIsNotReduced() {
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay()
        val dec25 = LocalDate.of(2026, 12, 25).toEpochDay()
        val days = listOf(
            day(dec1, expense = 8000, income = 0, expenseCount = 2, incomeCount = 0),
            day(dec25, expense = 5000, income = 30000, expenseCount = 1, incomeCount = 1),
        )
        val categoryRows = listOf(
            category(1, expense = 8000, income = 0, expenseCount = 2, incomeCount = 0),
            category(2, expense = 5000, income = 0, expenseCount = 1, incomeCount = 0),
            category(3, expense = 0, income = 30000, expenseCount = 0, incomeCount = 1),
        )

        val expense = StatsCalculator.compute(dec, StatsMetric.EXPENSE, days, categoryRows, categories)
        assertEquals(13000L, expense.total)
        assertEquals(3, expense.count)
        assertTrue(expense.hasData)
        assertTrue(expense.canDrawDonut)
        assertEquals(2, expense.categoryCount)
        assertEquals(StatsTotals(expense = 13000, income = 30000, expenseCount = 3, incomeCount = 1), expense.totals)
        assertEquals(17000L, expense.totals.balance)

        val foodTotal = expense.categories[0]
        assertEquals(1L, foodTotal.categoryId)
        assertEquals("餐饮", foodTotal.name)
        assertEquals(8000L, foodTotal.amount)
        assertEquals(2, foodTotal.count)
        assertEquals(4000L, foodTotal.average)
        assertEquals(8000f / 13000f, foodTotal.share, 0.0001f)
        assertEquals(foodTotal, expense.topPositive)

        val transportTotal = expense.categories[1]
        assertEquals(5000L, transportTotal.amount)
        assertEquals(5000L, transportTotal.average)
        assertEquals(5000f / 13000f, transportTotal.share, 0.0001f)

        // 月内每日分桶：index 0 = 1 日，index 24 = 25 日
        assertEquals(31, expense.buckets.size)
        assertEquals(8000L, expense.buckets[0].amount)
        assertEquals(0L, expense.buckets[1].amount)
        assertEquals(5000L, expense.buckets[24].amount)

        val income = StatsCalculator.compute(dec, StatsMetric.INCOME, days, categoryRows, categories)
        assertEquals(30000L, income.total)
        assertEquals(1, income.count)
        assertEquals(1, income.categoryCount)
        val salaryTotal = income.categories.single()
        assertEquals("工资", salaryTotal.name)
        assertEquals(30000L, salaryTotal.amount)
        assertEquals(30000L, salaryTotal.average)
        assertEquals(1f, salaryTotal.share, 0.0001f)
        assertEquals(30000L, income.buckets[24].amount)
        assertEquals(0L, income.buckets[0].amount)
        // 收支合并不受口径切换影响
        assertEquals(expense.totals, income.totals)
    }

    @Test
    fun totalAtOrBelowZero_hasNoDonutButStillListsCategories() {
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay()
        val zeroDays = listOf(day(dec1, expense = 0, income = 0, expenseCount = 2, incomeCount = 0))
        val zeroRows = listOf(category(1, expense = 0, income = 0, expenseCount = 2, incomeCount = 0))
        val zero = StatsCalculator.compute(dec, StatsMetric.EXPENSE, zeroDays, zeroRows, categories)
        assertTrue(zero.hasData)
        assertEquals(0L, zero.total)
        assertEquals(2, zero.count)
        assertFalse(zero.canDrawDonut)
        assertNull(zero.topPositive)
        val zeroFood = zero.categories.single()
        assertEquals(0L, zeroFood.amount)
        assertEquals(0f, zeroFood.share, 0f)
        assertEquals(0L, zeroFood.average)

        val negativeDays = listOf(day(dec1, expense = -500, income = 0, expenseCount = 2, incomeCount = 0))
        val negativeRows = listOf(category(1, expense = -500, income = 0, expenseCount = 2, incomeCount = 0))
        val negative = StatsCalculator.compute(dec, StatsMetric.EXPENSE, negativeDays, negativeRows, categories)
        assertTrue(negative.hasData)
        assertEquals(-500L, negative.total)
        assertFalse(negative.canDrawDonut)
        assertNull(negative.topPositive)
        assertEquals(-500L, negative.totals.expense)
        assertEquals(500L, negative.totals.balance)
        val negativeFood = negative.categories.single()
        assertEquals(-500L, negativeFood.amount)
        assertEquals(0f, negativeFood.share, 0f)
        assertEquals(-250L, negativeFood.average)
    }

    @Test
    fun ranking_sortsByAmountThenCount_andFallsBackToUnclassified() {
        val days = listOf(day(LocalDate.of(2026, 12, 2).toEpochDay(), 17000, 0, 6, 0))
        val rows = listOf(
            category(1, expense = 5000, income = 0, expenseCount = 2, incomeCount = 0),
            category(2, expense = 5000, income = 0, expenseCount = 3, incomeCount = 0),
            // 分类已不存在 → 归入「未分类」
            category(99, expense = 7000, income = 0, expenseCount = 1, incomeCount = 0),
            // 当前口径无流水（如只有收入）→ 不进入支出排行
            category(3, expense = 0, income = 0, expenseCount = 0, incomeCount = 4),
        )
        val summary = StatsCalculator.compute(dec, StatsMetric.EXPENSE, days, rows, categories)
        assertEquals(17000L, summary.total)
        assertEquals(listOf("未分类", "交通", "餐饮"), summary.categories.map { it.name })
        assertEquals(listOf<Long?>(99L, 2L, 1L), summary.categories.map { it.categoryId })

        val unclassified = summary.categories[0]
        assertEquals("tag", unclassified.icon)
        assertNull(unclassified.color)
        assertEquals(7000f / 17000f, unclassified.share, 0.0001f)
        assertEquals(7000L, unclassified.average)
        assertEquals(summary.categories[0], summary.topPositive)
    }

    @Test
    fun yearBuckets_aggregateByMonth_andIgnoreRowsOutsideYear() {
        val period = StatsPeriod(StatsDimension.YEAR, YearMonth.of(2026, 6))
        val days = listOf(
            day(LocalDate.of(2026, 1, 15).toEpochDay(), expense = 1000, income = 0, expenseCount = 1, incomeCount = 0),
            day(LocalDate.of(2026, 3, 1).toEpochDay(), expense = 2000, income = 0, expenseCount = 1, incomeCount = 0),
            day(LocalDate.of(2026, 3, 31).toEpochDay(), expense = 500, income = 0, expenseCount = 1, incomeCount = 0),
            day(LocalDate.of(2026, 7, 4).toEpochDay(), expense = 0, income = 4000, expenseCount = 0, incomeCount = 1),
            // 越界行（防御性忽略）
            day(LocalDate.of(2025, 12, 31).toEpochDay(), expense = 9999, income = 0, expenseCount = 1, incomeCount = 0),
            day(LocalDate.of(2027, 1, 1).toEpochDay(), expense = 8888, income = 0, expenseCount = 1, incomeCount = 0),
        )
        val rows = listOf(
            category(1, expense = 3500, income = 0, expenseCount = 3, incomeCount = 0),
            category(3, expense = 0, income = 4000, expenseCount = 0, incomeCount = 1),
        )

        val expense = StatsCalculator.compute(period, StatsMetric.EXPENSE, days, rows, categories)
        assertEquals(12, expense.buckets.size)
        assertEquals(3500L, expense.total)
        assertEquals(3, expense.count)
        assertEquals(1000L, expense.buckets[0].amount)
        assertEquals(2500L, expense.buckets[2].amount)
        assertEquals(0L, expense.buckets[6].amount)
        assertEquals(4000L, expense.totals.income)
        assertEquals(500L, expense.totals.balance)
        assertEquals(3500L, expense.buckets.sumOf { it.amount })

        val income = StatsCalculator.compute(period, StatsMetric.INCOME, days, rows, categories)
        assertEquals(4000L, income.total)
        assertEquals(1, income.count)
        assertEquals(4000L, income.buckets[6].amount)
        assertEquals(0L, income.buckets[0].amount)
    }

    @Test
    fun average_roundsHalfAwayFromZero() {
        assertEquals(3333L, StatsCalculator.average(10000, 3))
        assertEquals(3334L, StatsCalculator.average(10001, 3))
        assertEquals(5L, StatsCalculator.average(10, 2))
        assertEquals(3L, StatsCalculator.average(5, 2))
        assertEquals(-3L, StatsCalculator.average(-5, 2))
        assertEquals(-3334L, StatsCalculator.average(-10001, 3))
        assertEquals(0L, StatsCalculator.average(100, 0))
    }

    @Test
    fun emptyInputs_haveNoDataAndZeroBuckets() {
        val summary = StatsCalculator.compute(dec, StatsMetric.EXPENSE, emptyList(), emptyList(), categories)
        assertFalse(summary.hasData)
        assertFalse(summary.canDrawDonut)
        assertNull(summary.topPositive)
        assertEquals(0L, summary.total)
        assertEquals(0, summary.count)
        assertTrue(summary.categories.isEmpty())
        assertEquals(31, summary.buckets.size)
        assertTrue(summary.buckets.all { it.amount == 0L })

        val yearPeriod = StatsPeriod(StatsDimension.YEAR, YearMonth.of(2026, 12))
        assertEquals(12, StatsSummary.empty(yearPeriod).buckets.size)
        assertEquals(29, StatsSummary.empty(StatsPeriod(StatsDimension.MONTH, YearMonth.of(2024, 2))).buckets.size)
    }

    @Test
    fun periodNavigation_clampsToBounds_andKeepsAnchorMonth() {
        val currentMonth = YearMonth.of(2026, 12)
        assertFalse(dec.canGoNext(currentMonth))
        assertTrue(dec.canGoPrevious())
        assertEquals(dec, dec.next(currentMonth))
        assertEquals(YearMonth.of(2026, 11), dec.previous().month)
        assertEquals("2026年11月", dec.previous().label())
        assertFalse(dec.previous().isCurrent(currentMonth))
        assertTrue(dec.isCurrent(currentMonth))

        val minMonth = StatsPeriod(StatsDimension.MONTH, DateUtil.MIN_MONTH)
        assertFalse(minMonth.canGoPrevious())
        assertEquals(minMonth, minMonth.previous())

        val yearPeriod = StatsPeriod(StatsDimension.YEAR, YearMonth.of(2026, 12))
        assertEquals("2026年", yearPeriod.label())
        assertFalse(yearPeriod.canGoNext(currentMonth))
        assertEquals(yearPeriod, yearPeriod.next(currentMonth))
        val prevYear = yearPeriod.previous()
        assertEquals(2025, prevYear.year)
        assertEquals(YearMonth.of(2025, 12), prevYear.month)
        assertTrue(prevYear.canGoNext(currentMonth))
        assertFalse(prevYear.isCurrent(currentMonth))
        assertTrue(yearPeriod.isCurrent(currentMonth))
        assertEquals(365L, prevYear.range().last - prevYear.range().first + 1)
        // 锚点月份保留：2025-06 的上一期是 2024-06
        assertEquals(
            YearMonth.of(2024, 6),
            yearPeriod.copy(month = YearMonth.of(2025, 6)).previous().month,
        )

        val minYear = StatsPeriod(StatsDimension.YEAR, YearMonth.of(1970, 5))
        assertFalse(minYear.canGoPrevious())
        assertEquals(minYear, minYear.previous())

        // 下一年超过当前自然月时，锚点月份收敛到当前月，避免回到月度维度出现未来月份
        val clamped = StatsPeriod(StatsDimension.YEAR, YearMonth.of(2025, 12))
            .next(currentMonth = YearMonth.of(2026, 3))
        assertEquals(YearMonth.of(2026, 3), clamped.month)
        assertEquals(2026, clamped.year)

        assertEquals(StatsPeriod(StatsDimension.YEAR, YearMonth.of(2026, 12)), dec.withDimension(StatsDimension.YEAR))
        assertEquals(LocalDate.of(2026, 12, 1).toEpochDay(), dec.range().first)
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), dec.range().last)
        assertEquals(LocalDate.of(2026, 1, 1).toEpochDay(), yearPeriod.range().first)
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), yearPeriod.range().last)
    }

    @Test
    fun drillTargets_coverDayMonthAndCategory() {
        val today = LocalDate.of(2026, 12, 25).toEpochDay()
        val dec25 = LocalDate.of(2026, 12, 25).toEpochDay()

        val dayTarget = StatsDrillTargets.day(dec, dayIndex = 24, metric = StatsMetric.EXPENSE, today = today)
        assertEquals(dec25, dayTarget.startDay)
        assertEquals(dec25, dayTarget.endDay)
        assertEquals("12月25日", dayTarget.title)
        assertNull(dayTarget.categoryId)
        assertEquals(StatsMetric.EXPENSE, dayTarget.metric)

        // 跨年标题带年份
        val crossYear = StatsDrillTargets.day(
            period = dec,
            dayIndex = 0,
            metric = StatsMetric.INCOME,
            today = LocalDate.of(2027, 1, 5).toEpochDay(),
        )
        assertEquals(LocalDate.of(2026, 12, 1).toEpochDay(), crossYear.startDay)
        assertEquals("2026年12月1日", crossYear.title)

        val yearPeriod = StatsPeriod(StatsDimension.YEAR, YearMonth.of(2026, 12))
        val monthTarget = StatsDrillTargets.month(yearPeriod, monthIndex = 2, metric = StatsMetric.INCOME)
        assertEquals(LocalDate.of(2026, 3, 1).toEpochDay(), monthTarget.startDay)
        assertEquals(LocalDate.of(2026, 3, 31).toEpochDay(), monthTarget.endDay)
        assertEquals("2026年3月", monthTarget.title)
        assertNull(monthTarget.categoryId)

        val transportTotal = StatsCategoryTotal(
            categoryId = 2,
            name = "交通",
            icon = "bus",
            color = "#2F6FD0",
            amount = 5000,
            count = 1,
            share = 0.5f,
            average = 5000,
        )
        val categoryTarget = StatsDrillTargets.category(dec, transportTotal, StatsMetric.EXPENSE)
        assertEquals(LocalDate.of(2026, 12, 1).toEpochDay(), categoryTarget.startDay)
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), categoryTarget.endDay)
        assertEquals(2L, categoryTarget.categoryId)
        assertEquals("交通 · 2026年12月", categoryTarget.title)

        val categoryYear = StatsDrillTargets.category(yearPeriod, transportTotal, StatsMetric.EXPENSE)
        assertEquals(LocalDate.of(2026, 1, 1).toEpochDay(), categoryYear.startDay)
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), categoryYear.endDay)
        assertEquals("交通 · 2026年", categoryYear.title)

        // 越界索引被钳制
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), StatsDrillTargets.day(dec, 99, StatsMetric.EXPENSE, today).startDay)
        assertEquals(LocalDate.of(2026, 1, 1).toEpochDay(), StatsDrillTargets.month(yearPeriod, -5, StatsMetric.EXPENSE).startDay)
    }
}
