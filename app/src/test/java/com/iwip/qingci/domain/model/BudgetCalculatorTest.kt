package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 预算口径（方案 6.8）：进度阈值与百分比边界、超支 / 净退款、日均可用、计算器（独立作用域、过滤与可添加分类）。 */
class BudgetCalculatorTest {

    // ---------------- 进度与百分比 ----------------

    @Test
    fun progress_levelsFollowThresholds_andFullyUsedIsWarnNotOver() {
        // 79.99% 仍为 OK；80% 整进入 WARN；恰好用完为 WARN（不算超支）；多 1 分为 OVER
        assertEquals(BudgetLevel.OK, BudgetProgress(10_000, 0).level)
        assertEquals(BudgetLevel.OK, BudgetProgress(10_000, 7_999).level)
        assertEquals(BudgetLevel.WARN, BudgetProgress(10_000, 8_000).level)
        assertEquals(BudgetLevel.WARN, BudgetProgress(10_000, 10_000).level)
        assertEquals(BudgetLevel.OVER, BudgetProgress(10_000, 10_001).level)

        val full = BudgetProgress(10_000, 10_000)
        assertFalse(full.isOverspent)
        assertEquals(0L, full.remaining)
        assertEquals(1f, full.barFraction)
        assertFalse(full.showsDecimal)
        assertEquals(1000, full.percentTenths)

        val over = BudgetProgress(10_000, 10_001)
        assertTrue(over.isOverspent)
        assertEquals(-1L, over.remaining)
        assertEquals(1f, over.barFraction)
        // 超支向上取整，至少 101%
        assertEquals(1010, over.percentTenths)
    }

    @Test
    fun progress_percentTextRules_avoidFalseFullAndRoundIntegers() {
        // 未超支且 < 99.5%：四舍五入到整数
        val normal = BudgetProgress(10_000, 7_000)
        assertEquals(700, normal.percentTenths)
        assertFalse(normal.showsDecimal)

        val rounded = BudgetProgress(30_000, 10_000) // 33.33% → 33%
        assertEquals(330, rounded.percentTenths)
        assertFalse(rounded.showsDecimal)

        // 99.5% ~ 99.9%：截断到一位小数，避免显示成 100%
        val nearFull = BudgetProgress(10_000, 9_950)
        assertTrue(nearFull.showsDecimal)
        assertEquals(995, nearFull.percentTenths)

        val nearFull2 = BudgetProgress(10_000, 9_999)
        assertTrue(nearFull2.showsDecimal)
        assertEquals(999, nearFull2.percentTenths)

        // 超支：向上取整（100.5% → 超 101%，150% → 超 150%）
        assertEquals(1010, BudgetProgress(10_000, 10_050).percentTenths)
        assertEquals(1500, BudgetProgress(10_000, 15_000).percentTenths)

        // 已用为负（净退款）：0%、进度条按 0、剩余多于额度、展示已用按 0
        val refund = BudgetProgress(10_000, -3_000)
        assertTrue(refund.isNetRefund)
        assertEquals(BudgetLevel.OK, refund.level)
        assertEquals(0f, refund.barFraction)
        assertEquals(0, refund.percentTenths)
        assertEquals(0L, refund.usedDisplay)
        assertEquals(13_000L, refund.remaining)
        assertFalse(refund.isOverspent)
    }

    @Test
    fun progress_dailyAvailable_dividesRemainingByDaysIncludingToday() {
        val progress = BudgetProgress(10_000, 3_000)
        assertEquals(1_000L, progress.dailyAvailable(7))
        assertEquals(2_333L, progress.dailyAvailable(3)) // 向下取整到分
        assertEquals(0L, progress.dailyAvailable(0))

        // 已用完 / 超支时日均可用为 0
        assertEquals(0L, BudgetProgress(10_000, 10_000).dailyAvailable(5))
        assertEquals(0L, BudgetProgress(10_000, 12_000).dailyAvailable(5))
        // 净退款时剩余仍为正，日均可用按剩余计算
        assertEquals(1_300L, BudgetProgress(10_000, -3_000).dailyAvailable(10))
    }

    // ---------------- 计算器 ----------------

    private val dining = BudgetCategoryInfo(1, "餐饮", "food", "#4A9D8A", CategoryType.EXPENSE, archived = false, sortOrder = 0)
    private val transport = BudgetCategoryInfo(2, "交通", "bus", "#5B7FD6", CategoryType.EXPENSE, archived = false, sortOrder = 1)
    private val shopping = BudgetCategoryInfo(3, "购物", "bag", "#7B5EA7", CategoryType.EXPENSE, archived = false, sortOrder = 2)
    private val archivedExpense = BudgetCategoryInfo(4, "旧分类", "tag", null, CategoryType.EXPENSE, archived = true, sortOrder = 3)
    private val salary = BudgetCategoryInfo(5, "工资", "wallet", "#1F9D63", CategoryType.INCOME, archived = false, sortOrder = 0)
    private val categories = listOf(dining, transport, shopping, archivedExpense, salary)

    private fun usage(categoryId: Long?, expense: Long, income: Long = 0L) =
        StatsCategoryAmount(
            categoryId = categoryId,
            expenseAmount = expense,
            incomeAmount = income,
            expenseCount = if (expense == 0L && income == 0L) 0 else 1,
            incomeCount = if (income == 0L) 0 else 1,
        )

    @Test
    fun compute_totalAndCategoryBudgetsAreIndependent_andDisabledOrInvalidRowsAreHidden() {
        val budgets = listOf(
            BudgetRecord(id = 10, categoryId = null, amount = 100_000, enabled = true),
            BudgetRecord(id = 11, categoryId = 1, amount = 20_000, enabled = true), // 餐饮
            BudgetRecord(id = 12, categoryId = 2, amount = 10_000, enabled = true), // 交通
            BudgetRecord(id = 13, categoryId = 3, amount = 5_000, enabled = false), // 购物：已停用 → 隐藏且可重新添加
            BudgetRecord(id = 14, categoryId = 5, amount = 8_000, enabled = true), // 收入分类：不展示
            BudgetRecord(id = 15, categoryId = 4, amount = 1_000, enabled = true), // 已归档分类：不展示
            BudgetRecord(id = 16, categoryId = null, amount = 1, enabled = false), // 停用的历史总额行：忽略
        )
        val usage = listOf(
            usage(1, 15_000), // 餐饮 支出 − 退款 = 15000
            usage(2, -2_000), // 交通 净退款
            usage(4, 4_000), // 已归档分类的历史支出仍计入总额
            usage(5, 0, income = 50_000), // 收入不计入预算
        )

        val summary = BudgetCalculator.compute(budgets, usage, categories)

        // 总预算：已用为全部分类支出合计（支出 − 退款；收入、转账不计）
        val total = summary.total!!
        assertTrue(total.isTotal)
        assertEquals(10L, total.budgetId)
        assertEquals(17_000L, summary.totalUsed)
        assertEquals(17_000L, total.progress.used)
        assertEquals(100_000L, total.progress.budget)
        assertEquals(BudgetLevel.OK, total.progress.level)
        assertEquals(83_000L, total.progress.remaining)

        // 分类预算：仅启用中的支出分类，按分类排序；总预算不扣减分类额度
        assertEquals(listOf("餐饮", "交通"), summary.categories.map { it.name })
        val food = summary.categories[0]
        assertEquals(11L, food.budgetId)
        assertEquals(15_000L, food.progress.used)
        assertEquals(BudgetLevel.OK, food.progress.level)
        val bus = summary.categories[1]
        assertTrue(bus.progress.isNetRefund)
        assertEquals(-2_000L, bus.progress.used)
        assertEquals(0f, bus.progress.barFraction)
        assertEquals(10_000L, bus.progress.budget)

        // 可添加：未归档、支出类型、且当前没有启用预算的分类（购物虽然停用了预算，仍可重新添加）
        assertEquals(listOf("购物"), summary.addableCategories.map { it.name })
        assertEquals(3L, summary.addableCategories.first().id)

        assertTrue(summary.hasAnyBudget)
        assertFalse(summary.hasOverspent)
    }

    @Test
    fun compute_marksOverspent_forTotalAndCategory_andKeepsNetRefundAndOverspend() {
        val budgets = listOf(
            BudgetRecord(id = 20, categoryId = null, amount = 10_000, enabled = true),
            BudgetRecord(id = 21, categoryId = 2, amount = 3_000, enabled = true), // 交通
        )
        val usage = listOf(
            usage(1, 12_000),
            usage(2, 5_000),
            usage(3, 0, income = 9_000),
        )
        val summary = BudgetCalculator.compute(budgets, usage, categories)

        val total = summary.total!!
        assertEquals(17_000L, total.progress.used)
        assertTrue(total.progress.isOverspent)
        assertEquals(-7_000L, total.progress.remaining)
        assertEquals(1700, total.progress.percentTenths)
        assertEquals(BudgetLevel.OVER, total.progress.level)

        val bus = summary.categories.single()
        assertTrue(bus.progress.isOverspent)
        assertEquals(2_000L, -bus.progress.remaining)
        // 5000 / 3000 = 166.7% → 向上取整 167%
        assertEquals(1670, bus.progress.percentTenths)

        assertTrue(summary.hasOverspent)
    }

    @Test
    fun compute_emptyAndRefundOnlyTotal() {
        val empty = BudgetCalculator.compute(emptyList(), emptyList(), categories)
        assertNull(empty.total)
        assertTrue(empty.categories.isEmpty())
        assertEquals(0L, empty.totalUsed)
        assertFalse(empty.hasAnyBudget)
        assertFalse(empty.hasOverspent)
        // 可添加 = 全部未归档支出分类（不含收入分类与已归档分类）
        assertEquals(listOf("餐饮", "交通", "购物"), empty.addableCategories.map { it.name })

        // 总预算被净退款冲减为负：不计超支、不报错
        val refundOnly = BudgetCalculator.compute(
            budgets = listOf(BudgetRecord(id = 30, categoryId = null, amount = 10_000, enabled = true)),
            usage = listOf(usage(1, -1_500)),
            categories = categories,
        )
        val total = refundOnly.total!!
        assertEquals(-1_500L, refundOnly.totalUsed)
        assertTrue(total.progress.isNetRefund)
        assertEquals(0f, total.progress.barFraction)
        assertEquals(0, total.progress.percentTenths)
        assertEquals(11_500L, total.progress.remaining)
        assertFalse(refundOnly.hasOverspent)
    }

    @Test
    fun compute_filtersArchivedCategoriesFromAddable_andSortsByCategoryOrder() {
        val reordered = listOf(
            transport.copy(sortOrder = 0),
            dining.copy(sortOrder = 5),
            shopping.copy(sortOrder = 2),
            archivedExpense,
            salary,
        )
        val summary = BudgetCalculator.compute(emptyList(), emptyList(), reordered)
        assertEquals(listOf("交通", "购物", "餐饮"), summary.addableCategories.map { it.name })
        // 空图标回退 tag
        val noIcon = BudgetCalculator.compute(
            budgets = emptyList(),
            usage = emptyList(),
            categories = listOf(dining.copy(icon = "")),
        )
        assertEquals("tag", noIcon.addableCategories.single().icon)
    }
}
