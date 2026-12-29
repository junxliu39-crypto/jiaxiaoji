package com.iwip.qingci.feature.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 记一笔页无障碍朗读与大字布局规则单测。 */
class EditorA11yTest {

    @Test
    fun fieldLabel_joinsLabelAndValueWithChineseComma() {
        assertEquals("账户，支付宝", EditorA11y.fieldLabel("账户", "支付宝"))
        assertEquals("日期，12月28日", EditorA11y.fieldLabel("日期", "12月28日"))
    }

    @Test
    fun fieldLabel_skipsBlankParts() {
        assertEquals("12月28日", EditorA11y.fieldLabel(null, "12月28日"))
        assertEquals("12月28日", EditorA11y.fieldLabel("   ", "12月28日"))
        assertEquals("账户", EditorA11y.fieldLabel("账户", "  "))
        assertEquals("", EditorA11y.fieldLabel(null, ""))
    }

    @Test
    fun fieldLabel_keepsArchivedNoticeInValue() {
        assertEquals(
            "账户，「招商银行」已归档",
            EditorA11y.fieldLabel("账户", "「招商银行」已归档"),
        )
    }

    @Test
    fun isLargeFont_thresholdAt150Percent() {
        assertFalse(EditorA11y.isLargeFont(1.0f))
        assertFalse(EditorA11y.isLargeFont(1.49f))
        assertTrue(EditorA11y.isLargeFont(1.5f))
        assertTrue(EditorA11y.isLargeFont(2.0f))
    }
}
