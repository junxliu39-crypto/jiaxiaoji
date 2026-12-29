package com.iwip.qingci.domain.model

import com.iwip.qingci.core.util.DateUtil
import java.time.LocalDate
import java.time.YearMonth

/** 统计时间维度：v1.0 只有月度与年度（自定义区间留 v1.1，方案 6.7）。 */
enum class StatsDimension(val key: String) {
    MONTH("month"),
    YEAR("year"),
    ;

    companion object {
        fun fromKey(key: String?): StatsDimension = entries.firstOrNull { it.key == key } ?: MONTH
    }
}

/** 统计口径：支出（已扣退款）或收入（只算 income）。 */
enum class StatsMetric(val key: String) {
    EXPENSE("expense"),
    INCOME("income"),
    ;

    companion object {
        fun fromKey(key: String?): StatsMetric = entries.firstOrNull { it.key == key } ?: EXPENSE
    }
}

/** 统计页当前查看的期间（按 occurred_on 归月 / 归年，方案 6.7）。 */
data class StatsPeriod(
    val dimension: StatsDimension,
    /** 锚点月份：月度看当月，年度取该月的年份；切换维度时保留锚点。 */
    val month: YearMonth,
) {
    val year: Int get() = month.year

    /** 闭区间 [首日 epoch day, 末日 epoch day]（月或自然年）。 */
    fun range(): LongRange = when (dimension) {
        StatsDimension.MONTH -> DateUtil.monthRange(month)
        StatsDimension.YEAR -> DateUtil.yearRange(month.year)
    }

    /** 上一期（月度 −1 月、年度 −1 年），下限 1970-01 / 1970 年，越界保持不动。 */
    fun previous(): StatsPeriod = when (dimension) {
        StatsDimension.MONTH -> copy(month = if (month > DateUtil.MIN_MONTH) month.minusMonths(1) else month)
        StatsDimension.YEAR -> {
            val prevYear = maxOf(month.year - 1, DateUtil.MIN_MONTH.year)
            copy(month = if (prevYear == month.year) month else YearMonth.of(prevYear, month.monthValue))
        }
    }

    /** 下一期（月度 +1 月、年度 +1 年），上限当前自然月 / 当前自然年，越界保持不动。 */
    fun next(currentMonth: YearMonth): StatsPeriod = when (dimension) {
        StatsDimension.MONTH -> copy(month = if (month < currentMonth) month.plusMonths(1) else month)
        StatsDimension.YEAR -> {
            val nextYear = month.year + 1
            if (nextYear > currentMonth.year) {
                this
            } else {
                val candidate = YearMonth.of(nextYear, month.monthValue)
                copy(month = if (candidate > currentMonth) currentMonth else candidate)
            }
        }
    }

    fun canGoPrevious(): Boolean = when (dimension) {
        StatsDimension.MONTH -> month > DateUtil.MIN_MONTH
        StatsDimension.YEAR -> month.year > DateUtil.MIN_MONTH.year
    }

    fun canGoNext(currentMonth: YearMonth): Boolean = when (dimension) {
        StatsDimension.MONTH -> month < currentMonth
        StatsDimension.YEAR -> month.year < currentMonth.year
    }

    fun isCurrent(currentMonth: YearMonth): Boolean = when (dimension) {
        StatsDimension.MONTH -> month == currentMonth
        StatsDimension.YEAR -> month.year == currentMonth.year
    }

    /** 期间标题："2026年12月" / "2026年"。 */
    fun label(): String = when (dimension) {
        StatsDimension.MONTH -> DateUtil.formatMonth(month)
        StatsDimension.YEAR -> DateUtil.formatYear(month.year)
    }

    fun withDimension(target: StatsDimension): StatsPeriod = copy(dimension = target)
}

/** 每日汇总（统计页趋势与总额的原始输入，支出已扣退款）。 */
data class StatsDayAmount(
    val epochDay: Long,
    val expenseAmount: Long,
    val incomeAmount: Long,
    val expenseCount: Int,
    val incomeCount: Int,
)

/** 分类汇总（统计页环形图与排行的原始输入，同时携带支出与收入口径）。 */
data class StatsCategoryAmount(
    val categoryId: Long?,
    val expenseAmount: Long,
    val incomeAmount: Long,
    val expenseCount: Int,
    val incomeCount: Int,
)

/** 计算排名时需要的分类展示字段（含已归档分类，历史统计仍归入）。 */
data class StatsCategoryMeta(
    val id: Long,
    val name: String,
    val icon: String,
    val color: String?,
)

/** 期间收支合计：支出已扣退款，结余 = 收入 − 支出。 */
data class StatsTotals(
    val expense: Long,
    val income: Long,
    val expenseCount: Int,
    val incomeCount: Int,
) {
    val balance: Long get() = income - expense
}

/** 分类占比 / 排行的一行。 */
data class StatsCategoryTotal(
    val categoryId: Long?,
    val name: String,
    val icon: String,
    /** 原始 #RRGGBB，可能为空（由 UI 按 HSL 旋转补色）。 */
    val color: String?,
    val amount: Long,
    val count: Int,
    /** 0f..1f；总额 ≤ 0 或本项金额 ≤ 0 时为 0f。 */
    val share: Float,
    /** 笔均金额（四舍五入到分；金额为负时按绝对值舍入后取负）。 */
    val average: Long,
)

/** 趋势图单个柱：月度为 1..当月天数（index 0 为 1 日），年度为 1..12 月（index 0 为 1 月）。 */
data class StatsBucket(
    val index: Int,
    val amount: Long,
)

/** 统计页一次计算的完整结果。 */
data class StatsSummary(
    val totals: StatsTotals,
    /** 当前口径（支出 / 收入）的期间总额，已扣退款。 */
    val total: Long,
    /** 当前口径的流水笔数（支出口径含退款流水）。 */
    val count: Int,
    /** 按金额降序；仅含当前口径有流水的分类（含净额 ≤ 0 的分类）。 */
    val categories: List<StatsCategoryTotal>,
    /** 趋势柱，长度 = 当月天数或 12。 */
    val buckets: List<StatsBucket>,
) {
    val hasData: Boolean get() = count > 0

    /** 总额 > 0 且至少有一个正贡献分类时才画环形图（方案 6.7）。 */
    val canDrawDonut: Boolean get() = total > 0 && categories.any { it.amount > 0 }

    /** 排行最高的正贡献分类（默认高亮扇区 / 最高说明）；无正贡献时为 null。 */
    val topPositive: StatsCategoryTotal? get() = categories.firstOrNull { it.amount > 0 }

    val categoryCount: Int get() = categories.size

    companion object {
        /** 空汇总（加载中 / 加载失败时占位，避免 UI 判空）。 */
        fun empty(period: StatsPeriod): StatsSummary {
            val slots = when (period.dimension) {
                StatsDimension.MONTH -> period.month.lengthOfMonth()
                StatsDimension.YEAR -> 12
            }
            return StatsSummary(
                totals = StatsTotals(expense = 0, income = 0, expenseCount = 0, incomeCount = 0),
                total = 0,
                count = 0,
                categories = emptyList(),
                buckets = List(slots) { StatsBucket(index = it, amount = 0) },
            )
        }
    }
}

/**
 * 统计口径计算（方案 6.7，纯 Kotlin 可 JVM 单测）：
 * - 仅使用传入的未删除流水聚合，转账由 DAO 计为 0 金额 / 0 笔；
 * - 支出 = expense − refund，按分类分别冲减；收入只算 income；
 * - 分类按当前口径金额降序，占比分母为当前口径总额（总额 ≤ 0 时占比记 0）；
 * - 已删除分类 / 未匹配分类回退为「未分类」。
 */
object StatsCalculator {
    const val UNCLASSIFIED_NAME = "未分类"
    private const val FALLBACK_ICON = "tag"

    fun compute(
        period: StatsPeriod,
        metric: StatsMetric,
        days: List<StatsDayAmount>,
        categoryAmounts: List<StatsCategoryAmount>,
        categories: Map<Long, StatsCategoryMeta>,
    ): StatsSummary {
        val slotCount = when (period.dimension) {
            StatsDimension.MONTH -> period.month.lengthOfMonth()
            StatsDimension.YEAR -> 12
        }
        val bucketAmounts = LongArray(slotCount)
        var expenseTotal = 0L
        var incomeTotal = 0L
        var expenseCount = 0
        var incomeCount = 0

        for (day in days) {
            val date = LocalDate.ofEpochDay(day.epochDay)
            val index = when (period.dimension) {
                StatsDimension.MONTH ->
                    if (YearMonth.from(date) == period.month) date.dayOfMonth - 1 else -1
                StatsDimension.YEAR ->
                    if (date.year == period.year) date.monthValue - 1 else -1
            }
            if (index !in 0 until slotCount) continue
            expenseTotal += day.expenseAmount
            incomeTotal += day.incomeAmount
            expenseCount += day.expenseCount
            incomeCount += day.incomeCount
            when (metric) {
                StatsMetric.EXPENSE -> bucketAmounts[index] += day.expenseAmount
                StatsMetric.INCOME -> bucketAmounts[index] += day.incomeAmount
            }
        }

        val totals = StatsTotals(
            expense = expenseTotal,
            income = incomeTotal,
            expenseCount = expenseCount,
            incomeCount = incomeCount,
        )
        val total = when (metric) {
            StatsMetric.EXPENSE -> expenseTotal
            StatsMetric.INCOME -> incomeTotal
        }
        val count = when (metric) {
            StatsMetric.EXPENSE -> expenseCount
            StatsMetric.INCOME -> incomeCount
        }

        val rows = categoryAmounts.mapNotNull { row ->
            val amount: Long
            val rowCount: Int
            when (metric) {
                StatsMetric.EXPENSE -> {
                    amount = row.expenseAmount
                    rowCount = row.expenseCount
                }
                StatsMetric.INCOME -> {
                    amount = row.incomeAmount
                    rowCount = row.incomeCount
                }
            }
            if (rowCount <= 0) return@mapNotNull null
            val meta = row.categoryId?.let { categories[it] }
            StatsCategoryTotal(
                categoryId = row.categoryId,
                name = meta?.name ?: UNCLASSIFIED_NAME,
                icon = meta?.icon?.takeIf { it.isNotBlank() } ?: FALLBACK_ICON,
                color = meta?.color,
                amount = amount,
                count = rowCount,
                share = if (total > 0 && amount > 0) amount.toFloat() / total.toFloat() else 0f,
                average = average(amount, rowCount),
            )
        }.sortedWith(
            compareByDescending<StatsCategoryTotal> { it.amount }
                .thenByDescending { it.count }
                .thenBy { it.name }
                .thenBy { it.categoryId ?: Long.MAX_VALUE },
        )

        val buckets = List(slotCount) { index -> StatsBucket(index = index, amount = bucketAmounts[index]) }
        return StatsSummary(
            totals = totals,
            total = total,
            count = count,
            categories = rows,
            buckets = buckets,
        )
    }

    /** 笔均金额（整数分，四舍五入到分，不经过浮点）。 */
    fun average(amount: Long, count: Int): Long {
        if (count <= 0) return 0L
        val n = count.toLong()
        return if (amount >= 0) (amount + n / 2) / n else -((-amount + n / 2) / n)
    }
}

/** 统计页下钻目标：某日 / 某月 / 某分类在当前统计期间内的流水列表。 */
data class StatsDrillTarget(
    val startDay: Long,
    val endDay: Long,
    val metric: StatsMetric,
    /** 为空表示不按分类过滤（按日 / 按月下钻）。 */
    val categoryId: Long?,
    val title: String,
)

/** 下钻目标构造（纯函数，便于单测）。 */
object StatsDrillTargets {
    /** 月度趋势点击第 [dayIndex] 根柱（0 基）→ 当日流水，标题「12月25日」。 */
    fun day(period: StatsPeriod, dayIndex: Int, metric: StatsMetric, today: Long): StatsDrillTarget {
        val month = period.month
        val day = dayIndex.coerceIn(0, month.lengthOfMonth() - 1) + 1
        val epochDay = month.atDay(day).toEpochDay()
        return StatsDrillTarget(
            startDay = epochDay,
            endDay = epochDay,
            metric = metric,
            categoryId = null,
            title = DateUtil.formatShortDate(epochDay, today),
        )
    }

    /** 年度趋势点击第 [monthIndex] 根柱（0 基）→ 该自然月流水，标题「2026年3月」。 */
    fun month(period: StatsPeriod, monthIndex: Int, metric: StatsMetric): StatsDrillTarget {
        val year = if (period.dimension == StatsDimension.YEAR) period.year else period.month.year
        val month = YearMonth.of(year, monthIndex.coerceIn(0, 11) + 1)
        val range = DateUtil.monthRange(month)
        return StatsDrillTarget(
            startDay = range.first,
            endDay = range.last,
            metric = metric,
            categoryId = null,
            title = DateUtil.formatMonth(month),
        )
    }

    /** 分类排行点击某分类 → 当前期间内该分类的流水，标题「餐饮 · 2026年12月」。 */
    fun category(period: StatsPeriod, category: StatsCategoryTotal, metric: StatsMetric): StatsDrillTarget {
        val range = period.range()
        return StatsDrillTarget(
            startDay = range.first,
            endDay = range.last,
            metric = metric,
            categoryId = category.categoryId,
            title = "${category.name} · ${period.label()}",
        )
    }
}
