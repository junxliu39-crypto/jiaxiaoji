package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class BudgetAlertRulesTest {

    private val ledgerId = 1L
    private val monthKey = BudgetAlertRules.monthKey(YearMonth.of(2026, 12))

    private fun target(
        categoryId: Long? = null,
        name: String? = null,
        budget: Long,
        used: Long,
    ) = BudgetAlertTarget(categoryId = categoryId, name = name, budget = budget, used = used)

    @Test
    fun monthAndScopeKeys_areStableAndParseable() {
        assertEquals("2026-12", monthKey)
        assertEquals("2026-01", BudgetAlertRules.monthKey(YearMonth.of(2026, 1)))
        assertEquals("1:total:2026-12", BudgetAlertRules.scopeKey(1L, null, monthKey))
        assertEquals("2:7:2026-12", BudgetAlertRules.scopeKey(2L, 7L, monthKey))
        val entry = BudgetAlertRules.entryKey("1:total:2026-12", BudgetAlertLevel.WARNING)
        assertEquals("1:total:2026-12:warning", entry)
        assertEquals("2026-12", BudgetAlertRules.monthOfEntry(entry))
        assertNull(BudgetAlertRules.monthOfEntry("garbage"))
        assertEquals(BudgetAlertRules.MAX_ALERTS_PER_MONTH, 2)
    }

    @Test
    fun pruneOtherMonths_keepsOnlyCurrentMonth() {
        val entries = setOf(
            "1:total:2026-12:warning",
            "1:7:2026-12:exceeded",
            "1:total:2026-11:exceeded",
            "2:7:2026-12:warning",
            "garbage",
        )
        val pruned = BudgetAlertRules.pruneOtherMonths(entries, "2026-12")
        assertEquals(setOf("1:total:2026-12:warning", "1:7:2026-12:exceeded", "2:7:2026-12:warning"), pruned)
        // 其他月份被裁剪后状态不共享
        assertTrue(BudgetAlertRules.notifiedLevels(pruned, "1:total:2026-12").contains(BudgetAlertLevel.WARNING))
        assertTrue(BudgetAlertRules.notifiedLevels(pruned, "1:total:2026-11").isEmpty())
    }

    @Test
    fun belowWarningThresholdOrInvalidTargets_noAlert() {
        val evaluation = BudgetAlertRules.evaluate(
            ledgerId = ledgerId,
            monthKey = monthKey,
            targets = listOf(
                target(budget = 1_000L, used = 799L),
                target(categoryId = 7L, name = "餐饮", budget = 1_000L, used = 0L),
                target(categoryId = 8L, name = "交通", budget = 1_000L, used = -200L),
                target(categoryId = 9L, name = "购物", budget = 0L, used = 500L),
                target(categoryId = 10L, name = "娱乐", budget = -1L, used = 500L),
            ),
            notified = emptySet(),
        )
        assertTrue(evaluation.alerts.isEmpty())
        assertTrue(evaluation.addedEntries.isEmpty())
    }

    @Test
    fun exactlyEightyPercent_warnsOnce() {
        val input = target(budget = 1_000L, used = 800L)
        val first = BudgetAlertRules.evaluate(ledgerId, monthKey, listOf(input), emptySet())
        assertEquals(1, first.alerts.size)
        val alert = first.alerts.single()
        assertEquals(BudgetAlertLevel.WARNING, alert.level)
        assertNull(alert.categoryId)
        assertEquals(80, alert.percent)
        assertEquals(setOf("1:total:2026-12:warning"), first.addedEntries)

        // 再次检查（已记录）不重复提醒
        val second = BudgetAlertRules.evaluate(ledgerId, monthKey, listOf(input), first.addedEntries)
        assertTrue(second.alerts.isEmpty())
        assertTrue(second.addedEntries.isEmpty())

        // 已用继续上涨到 99% 仍只发过 warning
        val rising = BudgetAlertRules.evaluate(ledgerId, monthKey, listOf(input.copy(used = 990L)), first.addedEntries)
        assertTrue(rising.alerts.isEmpty())
    }

    @Test
    fun jumpsDirectlyToExceeded_sendsOnlyExceededAndMarksWarningToo() {
        val input = target(budget = 1_000L, used = 1_000L)
        val first = BudgetAlertRules.evaluate(ledgerId, monthKey, listOf(input), emptySet())
        assertEquals(1, first.alerts.size)
        val alert = first.alerts.single()
        assertEquals(BudgetAlertLevel.EXCEEDED, alert.level)
        assertEquals(100, alert.percent)
        // 同时补记 warning：之后回落再涨不会补发 warning
        assertEquals(
            setOf("1:total:2026-12:warning", "1:total:2026-12:exceeded"),
            first.addedEntries,
        )
        val later = BudgetAlertRules.evaluate(
            ledgerId,
            monthKey,
            listOf(input.copy(used = 850L)),
            first.addedEntries,
        )
        assertTrue(later.alerts.isEmpty())
        assertTrue(later.addedEntries.isEmpty())
    }

    @Test
    fun warningThenExceeded_twoAlertsPerMonthThenStops() {
        val notified = LinkedHashSet<String>()

        val step1 = BudgetAlertRules.evaluate(ledgerId, monthKey, listOf(target(budget = 1_000L, used = 850L)), notified)
        assertEquals(BudgetAlertLevel.WARNING, step1.alerts.single().level)
        assertEquals(85, step1.alerts.single().percent)
        notified += step1.addedEntries

        val step2 = BudgetAlertRules.evaluate(ledgerId, monthKey, listOf(target(budget = 1_000L, used = 1_050L)), notified)
        assertEquals(1, step2.alerts.size)
        val exceeded = step2.alerts.single()
        assertEquals(BudgetAlertLevel.EXCEEDED, exceeded.level)
        assertEquals(105, exceeded.percent)
        assertEquals(setOf("1:total:2026-12:exceeded"), step2.addedEntries)
        notified += step2.addedEntries
        assertEquals(2, notified.size)

        // 第三、第四次都不再提醒（每预算每月最多两条）
        val step3 = BudgetAlertRules.evaluate(ledgerId, monthKey, listOf(target(budget = 1_000L, used = 2_000L)), notified)
        assertTrue(step3.alerts.isEmpty())
        assertTrue(step3.addedEntries.isEmpty())
    }

    @Test
    fun multipleBudgets_areEvaluatedIndependently() {
        val targets = listOf(
            target(categoryId = null, name = null, budget = 1_000L, used = 900L),
            target(categoryId = 7L, name = "餐饮", budget = 500L, used = 400L),
            target(categoryId = 8L, name = "交通", budget = 100L, used = 50L),
        )
        val first = BudgetAlertRules.evaluate(ledgerId, monthKey, targets, emptySet())
        assertEquals(2, first.alerts.size)
        assertEquals(setOf<Long?>(null, 7L), first.alerts.map { it.categoryId }.toSet())
        assertTrue(first.alerts.all { it.level == BudgetAlertLevel.WARNING })
        assertEquals(
            setOf("1:total:2026-12:warning", "1:7:2026-12:warning"),
            first.addedEntries,
        )

        // 下一次检查：总预算与餐饮超支，交通仍未达阈值
        val second = BudgetAlertRules.evaluate(
            ledgerId,
            monthKey,
            listOf(
                targets[0].copy(used = 1_200L),
                targets[1].copy(used = 500L),
                targets[2].copy(used = 79L),
            ),
            first.addedEntries,
        )
        assertEquals(setOf<Long?>(null, 7L), second.alerts.map { it.categoryId }.toSet())
        assertTrue(second.alerts.all { it.level == BudgetAlertLevel.EXCEEDED })
        assertEquals(setOf("1:total:2026-12:exceeded", "1:7:2026-12:exceeded"), second.addedEntries)
    }

    @Test
    fun otherLedgerOrOtherMonthNotifications_doNotSuppressCurrentMonth() {
        val notified = setOf(
            "2:total:2026-12:warning",
            "2:total:2026-12:exceeded",
            "1:total:2026-11:warning",
            "1:total:2026-11:exceeded",
            "1:7:2026-12:warning",
        )
        val result = BudgetAlertRules.evaluate(
            ledgerId = 1L,
            monthKey = monthKey,
            targets = listOf(
                target(budget = 1_000L, used = 1_100L),
                target(categoryId = 7L, name = "餐饮", budget = 1_000L, used = 900L),
            ),
            notified = notified,
        )
        // 总预算本月未发过 → 发 exceeded；分类 7 本月已发 warning → 不再发
        assertEquals(1, result.alerts.size)
        assertEquals(BudgetAlertLevel.EXCEEDED, result.alerts.single().level)
        assertNull(result.alerts.single().categoryId)
        assertEquals(setOf("1:total:2026-12:warning", "1:total:2026-12:exceeded"), result.addedEntries)
    }

    @Test
    fun percent_roundsHalfUpAndHandlesEdgeCases() {
        assertEquals(85, BudgetAlert(null, null, BudgetAlertLevel.WARNING, 1_000L, 854L).percent)
        assertEquals(86, BudgetAlert(null, null, BudgetAlertLevel.WARNING, 1_000L, 855L).percent)
        assertEquals(100, BudgetAlert(null, null, BudgetAlertLevel.EXCEEDED, 1_000L, 1_000L).percent)
        assertEquals(150, BudgetAlert(null, null, BudgetAlertLevel.EXCEEDED, 1_000L, 1_500L).percent)
        assertEquals(0, BudgetAlert(null, null, BudgetAlertLevel.WARNING, 1_000L, 0L).percent)
        assertEquals(0, BudgetAlert(null, null, BudgetAlertLevel.WARNING, 1_000L, -50L).percent)
        assertEquals(0, BudgetAlert(null, null, BudgetAlertLevel.WARNING, 0L, 500L).percent)
    }
}
