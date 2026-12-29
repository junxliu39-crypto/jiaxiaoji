package com.iwip.qingci.domain.model

import com.iwip.qingci.data.db.entity.BudgetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryMergeRulesTest {

    private fun budget(
        id: Long,
        ledgerId: Long = 1L,
        categoryId: Long? = 10L,
        period: String = "monthly",
        amount: Long = 50_000L,
        enabled: Boolean = true,
    ) = BudgetEntity(
        id = id,
        ledgerId = ledgerId,
        categoryId = categoryId,
        period = period,
        amount = amount,
        effectiveFrom = 20_000L,
        enabled = enabled,
    )

    @Test
    fun conflictCount_matchesSameLedgerAndPeriod() {
        val source = listOf(
            budget(1, ledgerId = 1L, period = "monthly"),
            budget(2, ledgerId = 2L, period = "monthly"),
            budget(3, ledgerId = 1L, period = "yearly"),
        )
        val target = listOf(
            budget(10, ledgerId = 1L, period = "monthly"),
            budget(11, ledgerId = 3L, period = "monthly"),
        )
        assertEquals(1, CategoryMergeRules.conflictCount(source, target))
        // 反向也能命中同一组
        assertEquals(1, CategoryMergeRules.conflictCount(target, source))
    }

    @Test
    fun conflictCount_isZeroWhenEitherSideEmptyOrNoOverlap() {
        val source = listOf(budget(1, ledgerId = 1L))
        assertEquals(0, CategoryMergeRules.conflictCount(emptyList(), source))
        assertEquals(0, CategoryMergeRules.conflictCount(source, emptyList()))
        assertEquals(0, CategoryMergeRules.conflictCount(emptyList(), emptyList()))
        assertEquals(
            0,
            CategoryMergeRules.conflictCount(source, listOf(budget(9, ledgerId = 2L))),
        )
        assertEquals(
            0,
            CategoryMergeRules.conflictCount(source, listOf(budget(9, ledgerId = 1L, period = "weekly"))),
        )
    }

    @Test
    fun conflictCount_countsEachConflictGroupOnce() {
        val source = listOf(budget(1, ledgerId = 1L), budget(2, ledgerId = 2L))
        val target = listOf(budget(10, ledgerId = 2L), budget(11, ledgerId = 1L))
        assertEquals(2, CategoryMergeRules.conflictCount(source, target))
    }

    @Test
    fun mergedAmount_keepTargetOrSum() {
        assertEquals(
            80_000L,
            CategoryMergeRules.mergedAmount(targetAmount = 80_000L, sourceAmount = 30_000L, policy = BudgetMergePolicy.KEEP_TARGET),
        )
        assertEquals(
            110_000L,
            CategoryMergeRules.mergedAmount(targetAmount = 80_000L, sourceAmount = 30_000L, policy = BudgetMergePolicy.SUM),
        )
        assertEquals(
            20_000L,
            CategoryMergeRules.mergedAmount(targetAmount = 20_000L, sourceAmount = 0L, policy = BudgetMergePolicy.SUM),
        )
    }

    @Test
    fun mergedEnabled_keepTargetKeepsTarget_sumIsOr() {
        assertFalse(CategoryMergeRules.mergedEnabled(targetEnabled = false, sourceEnabled = true, policy = BudgetMergePolicy.KEEP_TARGET))
        assertTrue(CategoryMergeRules.mergedEnabled(targetEnabled = true, sourceEnabled = false, policy = BudgetMergePolicy.KEEP_TARGET))
        assertTrue(CategoryMergeRules.mergedEnabled(targetEnabled = true, sourceEnabled = true, policy = BudgetMergePolicy.SUM))
        assertTrue(CategoryMergeRules.mergedEnabled(targetEnabled = false, sourceEnabled = true, policy = BudgetMergePolicy.SUM))
        assertTrue(CategoryMergeRules.mergedEnabled(targetEnabled = true, sourceEnabled = false, policy = BudgetMergePolicy.SUM))
        assertFalse(CategoryMergeRules.mergedEnabled(targetEnabled = false, sourceEnabled = false, policy = BudgetMergePolicy.SUM))
    }

    @Test
    fun preview_derivesTrashedCountAndPolicyFlag() {
        val preview = CategoryMergePreview(
            sourceId = 1L,
            targetId = 2L,
            sourceName = "餐饮",
            targetName = "日用",
            txnCount = 5,
            activeTxnCount = 3,
            ruleCount = 1,
            aliasCount = 2,
            sourceBudgetCount = 1,
            targetBudgetCount = 1,
            budgetConflictCount = 1,
        )
        assertEquals(2, preview.trashedTxnCount)
        assertTrue(preview.requiresBudgetPolicy)

        val noConflict = preview.copy(txnCount = 2, activeTxnCount = 2, budgetConflictCount = 0)
        assertEquals(0, noConflict.trashedTxnCount)
        assertFalse(noConflict.requiresBudgetPolicy)

        // 历史脏数据下 activeTxnCount 大于 txnCount 也不会得到负数
        assertEquals(0, preview.copy(txnCount = 1, activeTxnCount = 3).trashedTxnCount)
    }
}
