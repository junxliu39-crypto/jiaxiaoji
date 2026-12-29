package com.iwip.qingci.feature.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 预算页无障碍朗读与大字布局规则单测。 */
class BudgetA11yTest {

    @Test
    fun cardLabel_joinsTitleAndPartsWithChineseComma() {
        val spoken = BudgetA11y.cardLabel(
            title = "12月总预算",
            parts = listOf("已用 ¥3,260 / ¥4,000", "81%", "剩余可用，¥740", "日均可用，¥105.71"),
        )
        assertEquals(
            "12月总预算，已用 ¥3,260 / ¥4,000，81%，剩余可用，¥740，日均可用，¥105.71",
            spoken,
        )
    }

    @Test
    fun cardLabel_skipsBlankTitleAndParts() {
        assertEquals("81%", BudgetA11y.cardLabel("", listOf("", "  ", "81%")))
        assertEquals("12月总预算", BudgetA11y.cardLabel("12月总预算", emptyList()))
        assertEquals("", BudgetA11y.cardLabel("  ", listOf("")))
    }

    @Test
    fun categoryLabel_joinsNameAmountAndPercent() {
        assertEquals("餐饮，已用 ¥562 / ¥600，94%", BudgetA11y.categoryLabel("餐饮", "已用 ¥562 / ¥600", "94%"))
        assertEquals("交通，已用 ¥215 / ¥200，超 107%", BudgetA11y.categoryLabel("交通", "已用 ¥215 / ¥200", "超 107%"))
    }

    @Test
    fun categoryLabel_skipsBlankParts() {
        assertEquals("餐饮，94%", BudgetA11y.categoryLabel("餐饮", "  ", "94%"))
        assertEquals("", BudgetA11y.categoryLabel("", "", ""))
    }

    @Test
    fun metricLabel_joinsLabelAndValue() {
        assertEquals("剩余可用，¥740", BudgetA11y.metricLabel("剩余可用", "¥740"))
        assertEquals("¥740", BudgetA11y.metricLabel("  ", "¥740"))
        assertEquals("剩余可用", BudgetA11y.metricLabel("剩余可用", ""))
    }

    @Test
    fun isLargeFont_thresholdAt150Percent() {
        assertFalse(BudgetA11y.isLargeFont(1.0f))
        assertFalse(BudgetA11y.isLargeFont(1.49f))
        assertTrue(BudgetA11y.isLargeFont(1.5f))
        assertTrue(BudgetA11y.isLargeFont(2.0f))
    }
}
