package com.iwip.qingci.feature.bills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 明细页无障碍朗读与大字布局规则单测。 */
class BillsA11yTest {

    @Test
    fun rowLabel_joinsTitleSubtitleAndAmount() {
        assertEquals(
            "餐饮，午饭 · 支付宝，-¥32.50",
            BillsA11y.rowLabel(title = "餐饮", subtitle = "午饭 · 支付宝", amount = "-¥32.50"),
        )
    }

    @Test
    fun rowLabel_skipsBlankSubtitle_andMarksRefund() {
        assertEquals(
            "餐饮，-¥32.50",
            BillsA11y.rowLabel(title = "餐饮", subtitle = null, amount = "-¥32.50"),
        )
        assertEquals(
            "餐饮，-¥32.50",
            BillsA11y.rowLabel(title = "餐饮", subtitle = "   ", amount = "-¥32.50"),
        )
        assertEquals(
            "购物（退款），退货款 · 支付宝，+¥12.00",
            BillsA11y.rowLabel(
                title = "购物",
                subtitle = "退货款 · 支付宝",
                amount = "+¥12.00",
                refundBadge = "退款",
            ),
        )
    }

    @Test
    fun dayLabel_includesOnlyNonBlankParts() {
        assertEquals("今天 12月25日", BillsA11y.dayLabel("今天 12月25日", emptyList()))
        assertEquals(
            "今天 12月25日，支出 ¥32.50 · 收入 ¥8,000.00",
            BillsA11y.dayLabel("今天 12月25日", listOf("支出 ¥32.50 · 收入 ¥8,000.00")),
        )
        assertEquals(
            "昨天 12月24日，支出 ¥10.00，收入 ¥5.00",
            BillsA11y.dayLabel("昨天 12月24日", listOf("支出 ¥10.00", "", "收入 ¥5.00")),
        )
    }

    @Test
    fun isLargeFont_thresholdAt150Percent() {
        assertFalse(BillsA11y.isLargeFont(1.0f))
        assertFalse(BillsA11y.isLargeFont(1.49f))
        assertTrue(BillsA11y.isLargeFont(1.5f))
        assertTrue(BillsA11y.isLargeFont(2.0f))
    }
}
