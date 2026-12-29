package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillsFilterTest {

    private fun item(
        id: Long,
        type: TxnType,
        amount: Long,
        day: Long = 20_000L,
        note: String = "",
    ) = BillItem(
        id = id,
        type = type,
        amount = amount,
        categoryName = null,
        categoryIcon = null,
        categoryColor = null,
        accountName = "支付宝",
        toAccountName = null,
        occurredOn = day,
        occurredTime = null,
        note = note,
    )

    @Test
    fun defaultFilter_isInactive() {
        val filter = BillsFilter()
        assertFalse(filter.isActive)
        assertFalse(filter.hasKeyword)
        assertFalse(filter.hasAdvanced)
        assertEquals(0, filter.advancedCount)
        assertNull(filter.type)
        assertNull(filter.startDay)
        assertNull(filter.minAmount)
    }

    @Test
    fun keywordOnly_activatesSearchWithoutCountingAdvanced() {
        val keywordOnly = BillsFilter(keyword = " 午饭 ")
        assertEquals("午饭", keywordOnly.trimmedKeyword)
        assertTrue(keywordOnly.hasKeyword)
        assertFalse(keywordOnly.hasAdvanced)
        assertTrue(keywordOnly.isActive)
        assertEquals(0, keywordOnly.advancedCount)

        // 纯空白关键词视为未输入
        val blank = BillsFilter(keyword = "   ")
        assertFalse(blank.hasKeyword)
        assertFalse(blank.isActive)
    }

    @Test
    fun advancedCount_countsConditionGroups() {
        assertEquals(1, BillsFilter(type = TxnType.EXPENSE).advancedCount)
        assertEquals(1, BillsFilter(categoryId = 7L).advancedCount)
        assertEquals(1, BillsFilter(accountId = 3L).advancedCount)
        assertEquals(1, BillsFilter(startDay = 100L).advancedCount)
        assertEquals(1, BillsFilter(endDay = 200L).advancedCount)
        assertEquals(1, BillsFilter(minAmount = 100L).advancedCount)
        assertEquals(1, BillsFilter(maxAmount = 500L).advancedCount)

        // 日期上下界或金额上下界只算一组
        assertEquals(1, BillsFilter(startDay = 100L, endDay = 200L).advancedCount)
        assertEquals(1, BillsFilter(minAmount = 100L, maxAmount = 500L).advancedCount)

        val all = BillsFilter(
            keyword = "饭",
            type = TxnType.EXPENSE,
            categoryId = 7L,
            accountId = 3L,
            startDay = 100L,
            endDay = 200L,
            minAmount = 100L,
            maxAmount = 500L,
        )
        assertEquals(5, all.advancedCount)
        assertTrue(all.hasAdvanced)
        assertTrue(all.isActive)
    }

    @Test
    fun normalized_swapsReversedRangesAndClampsNegativeAmounts() {
        val reversed = BillsFilter(
            startDay = 200L,
            endDay = 100L,
            minAmount = 5_000L,
            maxAmount = 1_000L,
        ).normalized()
        assertEquals(100L, reversed.startDay)
        assertEquals(200L, reversed.endDay)
        assertEquals(1_000L, reversed.minAmount)
        assertEquals(5_000L, reversed.maxAmount)

        // 负数金额按 0 处理
        val negative = BillsFilter(minAmount = -500L, maxAmount = 900L).normalized()
        assertEquals(0L, negative.minAmount)
        assertEquals(900L, negative.maxAmount)
        assertEquals(0L, BillsFilter(maxAmount = -1L).normalized().maxAmount)

        // 单边与已有序的区间保持不变
        val single = BillsFilter(startDay = 100L, minAmount = 300L).normalized()
        assertEquals(100L, single.startDay)
        assertNull(single.endDay)
        assertEquals(300L, single.minAmount)
        assertNull(single.maxAmount)
    }

    @Test
    fun withStartDay_andWithEndDay_keepRangeValid() {
        val base = BillsFilter(startDay = 10L, endDay = 20L)

        // 开始日期晚于已选结束日期：清空结束日期，区间变为「起」
        val movedStart = base.withStartDay(25L)
        assertEquals(25L, movedStart.startDay)
        assertNull(movedStart.endDay)

        // 开始日期仍在结束日期之前：两端保留
        val keptStart = base.withStartDay(5L)
        assertEquals(5L, keptStart.startDay)
        assertEquals(20L, keptStart.endDay)

        // 结束日期早于已选开始日期：清空开始日期，区间变为「至」
        val movedEnd = base.withEndDay(8L)
        assertNull(movedEnd.startDay)
        assertEquals(8L, movedEnd.endDay)

        // 结束日期仍在开始日期之后：两端保留
        val keptEnd = base.withEndDay(30L)
        assertEquals(10L, keptEnd.startDay)
        assertEquals(30L, keptEnd.endDay)

        // 清空单端
        val cleared = base.withStartDay(null).withEndDay(30L)
        assertNull(cleared.startDay)
        assertEquals(30L, cleared.endDay)
    }

    @Test
    fun withType_clearsCategoryOnlyWhenIncompatibleOrTransfer() {
        val withCategory = BillsFilter(categoryId = 7L)

        // 切到转账：转账无分类，分类被清空
        val transfer = withCategory.withType(TxnType.TRANSFER, CategoryType.EXPENSE)
        assertEquals(TxnType.TRANSFER, transfer.type)
        assertNull(transfer.categoryId)

        // 支出分类配收入类型：清空分类
        assertNull(withCategory.withType(TxnType.INCOME, CategoryType.EXPENSE).categoryId)
        // 收入分类配收入类型：保留
        assertEquals(7L, withCategory.withType(TxnType.INCOME, CategoryType.INCOME).categoryId)
        // 支出分类配支出 / 退款：保留（退款按支出分类）
        assertEquals(7L, withCategory.withType(TxnType.EXPENSE, CategoryType.EXPENSE).categoryId)
        assertEquals(7L, withCategory.withType(TxnType.REFUND, CategoryType.EXPENSE).categoryId)
        // 收入分类配退款：清空
        assertNull(withCategory.withType(TxnType.REFUND, CategoryType.INCOME).categoryId)

        // 清空类型（全部）：分类保留
        assertEquals(7L, withCategory.withType(null, CategoryType.EXPENSE).categoryId)

        // 未选分类时切换类型不产生分类
        assertNull(BillsFilter().withType(TxnType.INCOME, null).categoryId)
    }

    @Test
    fun compatibleCategoryType_matchesDraftValidatorConvention() {
        assertEquals(CategoryType.EXPENSE, TxnType.EXPENSE.compatibleCategoryType())
        assertEquals(CategoryType.EXPENSE, TxnType.REFUND.compatibleCategoryType())
        assertEquals(CategoryType.INCOME, TxnType.INCOME.compatibleCategoryType())
        assertNull(TxnType.TRANSFER.compatibleCategoryType())
    }

    @Test
    fun likePattern_escapesWildcardsAndTrims() {
        assertEquals("", BillsFilter.likePattern(""))
        assertEquals("", BillsFilter.likePattern("   "))
        assertEquals("%午饭%", BillsFilter.likePattern(" 午饭 "))
        assertEquals("%50\\%%", BillsFilter.likePattern("50%"))
        assertEquals("%a\\_b%", BillsFilter.likePattern("a_b"))
        assertEquals("%c\\\\d%", BillsFilter.likePattern("c\\d"))
        assertEquals("100\\%\\_\\\\", BillsFilter.escapeLike("100%_\\"))
        assertEquals("plain", BillsFilter.escapeLike("plain"))
    }

    @Test
    fun summaryCalculator_usesExpenseMinusRefundAndExcludesTransfer() {
        val items = listOf(
            item(1, TxnType.EXPENSE, 3_000L, day = 20_000L),
            item(2, TxnType.REFUND, 1_000L, day = 20_000L),
            item(3, TxnType.INCOME, 5_000L, day = 20_000L),
            item(4, TxnType.TRANSFER, 2_000L, day = 20_000L),
            item(5, TxnType.EXPENSE, 200L, day = 19_999L),
        )
        val summary = BillSearchSummaryCalculator.fromGroups(BillGrouper.group(items))
        assertEquals(5, summary.count)
        assertEquals(2_200L, summary.expenseTotal)
        assertEquals(5_000L, summary.incomeTotal)
        assertEquals(2_800L, summary.balance)

        // 退款大于支出时支出为负，原样保留；结余相应增加
        val refundHeavy = BillSearchSummaryCalculator.fromGroups(
            BillGrouper.group(listOf(item(1, TxnType.REFUND, 500L))),
        )
        assertEquals(1, refundHeavy.count)
        assertEquals(-500L, refundHeavy.expenseTotal)
        assertEquals(0L, refundHeavy.incomeTotal)
        assertEquals(500L, refundHeavy.balance)

        // 空结果全为 0
        val empty = BillSearchSummaryCalculator.fromGroups(emptyList())
        assertEquals(0, empty.count)
        assertEquals(0L, empty.expenseTotal)
        assertEquals(0L, empty.incomeTotal)
        assertEquals(0L, empty.balance)
    }
}
