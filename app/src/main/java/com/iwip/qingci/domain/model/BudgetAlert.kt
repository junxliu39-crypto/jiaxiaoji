package com.iwip.qingci.domain.model

import java.time.YearMonth

/**
 * 预算提醒级别（方案 6.8「超支通知」）：
 * - [WARNING]：已用比例首次跨过 80%；
 * - [EXCEEDED]：已用首次达到 / 超过 100%（达到上限；超过时文案区分「已超出预算」）。
 * 每个预算每月每个级别最多发送一次，合计最多两次。
 */
enum class BudgetAlertLevel(val key: String) {
    WARNING("warning"),
    EXCEEDED("exceeded"),
    ;

    companion object {
        fun fromKey(key: String): BudgetAlertLevel? = entries.firstOrNull { it.key == key }
    }
}

/**
 * 参与提醒判断的一个预算作用域：总预算 `categoryId == null`（[name] 也为 null），
 * 分类预算为对应支出分类；[budget]、[used] 单位分，[used] = 当月「支出 − 退款」。
 */
data class BudgetAlertTarget(
    val categoryId: Long?,
    val name: String?,
    val budget: Long,
    val used: Long,
)

/** 一次检查中待发送的一条预算提醒。 */
data class BudgetAlert(
    val categoryId: Long?,
    val name: String?,
    val level: BudgetAlertLevel,
    val budget: Long,
    val used: Long,
) {
    /** 展示用已用百分比（四舍五入取整；已用 ≤ 0 或额度非法时为 0）；提醒正文只用百分比，不出现金额。 */
    val percent: Int
        get() = when {
            budget <= 0L || used <= 0L -> 0
            else -> ((used * 100L + budget / 2L) / budget).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
}

/** 一次检查结果：[alerts] 为本次要发送的提醒，[addedEntries] 为需要追加写入的已提醒记录。 */
data class BudgetAlertEvaluation(
    val alerts: List<BudgetAlert> = emptyList(),
    val addedEntries: Set<String> = emptySet(),
)

/**
 * 预算提醒纯规则（方案 6.8，可 JVM 单测）：
 * - 仅对启用且额度 > 0 的预算判断（调用方经 `BudgetCalculator.compute` 已过滤停用 / 归档分类）；
 * - `used >= budget` → 达到 / 超过 100%：本月未发过 EXCEEDED 时发一条 EXCEEDED，并同时补记 WARNING，
 *   这样从 0 直接冲到 100% 时只发一条「已达上限」，之后再降回 80% 也不会补发 WARNING；
 * - 否则 `used * 100 >= budget * 80` → 首次跨过 80%：本月未发过 WARNING / EXCEEDED 时发一条 WARNING；
 * - 已发过的级别不重复，每预算每月最多两条（WARNING 一条 + EXCEEDED 一条）；
 * - 状态按 `ledgerId:作用域:yyyy-MM:级别` 记录，作用域为 `total` 或分类 id；跨月自动失效。
 */
object BudgetAlertRules {
    const val WARNING_PERCENT = 80L
    const val EXCEEDED_PERCENT = 100L
    const val MAX_ALERTS_PER_MONTH = 2

    private const val TOTAL_SCOPE = "total"

    /** 月份键，如 `2026-12`。 */
    fun monthKey(month: YearMonth): String = "%04d-%02d".format(month.year, month.monthValue)

    /** 预算作用域在某月的键（不含级别），如 `1:total:2026-12`、`1:7:2026-12`。 */
    fun scopeKey(ledgerId: Long, categoryId: Long?, monthKey: String): String =
        "$ledgerId:${categoryId?.toString() ?: TOTAL_SCOPE}:$monthKey"

    /** 某作用域某级别的已提醒记录键。 */
    fun entryKey(scopeKey: String, level: BudgetAlertLevel): String = "$scopeKey:${level.key}"

    /** 从记录键解析月份（格式不符返回 null）。 */
    fun monthOfEntry(entry: String): String? = entry.split(':').getOrNull(2)

    /** 只保留指定月份的记录（写回 DataStore 前裁剪，避免历史月份无限累积）。 */
    fun pruneOtherMonths(entries: Set<String>, monthKey: String): Set<String> =
        entries.filterTo(HashSet()) { monthOfEntry(it) == monthKey }

    /** 读取某作用域在某月已发送过的级别集合。 */
    fun notifiedLevels(notified: Set<String>, scopeKey: String): Set<BudgetAlertLevel> {
        val prefix = "$scopeKey:"
        return notified.asSequence()
            .filter { it.startsWith(prefix) }
            .mapNotNull { BudgetAlertLevel.fromKey(it.removePrefix(prefix)) }
            .toSet()
    }

    fun evaluate(
        ledgerId: Long,
        monthKey: String,
        targets: List<BudgetAlertTarget>,
        notified: Set<String>,
    ): BudgetAlertEvaluation {
        val alerts = ArrayList<BudgetAlert>()
        val added = LinkedHashSet<String>()
        for (target in targets) {
            if (target.budget <= 0L || target.used <= 0L) continue
            val scope = scopeKey(ledgerId, target.categoryId, monthKey)
            val sent = notifiedLevels(notified, scope)
            if (BudgetAlertLevel.EXCEEDED in sent) continue
            val reachedExceeded = target.used * 100L >= target.budget * EXCEEDED_PERCENT
            val reachedWarning = target.used * 100L >= target.budget * WARNING_PERCENT
            when {
                reachedExceeded -> {
                    alerts += BudgetAlert(
                        categoryId = target.categoryId,
                        name = target.name,
                        level = BudgetAlertLevel.EXCEEDED,
                        budget = target.budget,
                        used = target.used,
                    )
                    // 补记 WARNING：跳级只发一条，且之后金额回落再涨不回补 WARNING
                    if (BudgetAlertLevel.WARNING !in sent) {
                        added += entryKey(scope, BudgetAlertLevel.WARNING)
                    }
                    added += entryKey(scope, BudgetAlertLevel.EXCEEDED)
                }
                reachedWarning -> {
                    if (BudgetAlertLevel.WARNING in sent) continue
                    alerts += BudgetAlert(
                        categoryId = target.categoryId,
                        name = target.name,
                        level = BudgetAlertLevel.WARNING,
                        budget = target.budget,
                        used = target.used,
                    )
                    added += entryKey(scope, BudgetAlertLevel.WARNING)
                }
            }
        }
        return BudgetAlertEvaluation(alerts = alerts, addedEntries = added)
    }
}
