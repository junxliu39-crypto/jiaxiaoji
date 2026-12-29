package com.iwip.qingci.feature.mine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「我的」页无障碍朗读与大字布局规则单测。 */
class MineA11yTest {

    @Test
    fun entryLabel_joinsTitleAndValueWithChineseComma() {
        assertEquals("账本管理，3 个账本", MineA11y.entryLabel("账本管理", "3 个账本"))
        assertEquals("设置，青瓷 · 跟随系统", MineA11y.entryLabel("设置", "青瓷 · 跟随系统"))
    }

    @Test
    fun entryLabel_skipsBlankParts() {
        assertEquals("账本管理", MineA11y.entryLabel("账本管理", ""))
        assertEquals("账本管理", MineA11y.entryLabel("账本管理", "   "))
        assertEquals("", MineA11y.entryLabel("  ", ""))
    }

    @Test
    fun isLargeFont_thresholdAt150Percent() {
        assertFalse(MineA11y.isLargeFont(1.0f))
        assertFalse(MineA11y.isLargeFont(1.49f))
        assertTrue(MineA11y.isLargeFont(1.5f))
        assertTrue(MineA11y.isLargeFont(2.0f))
    }
}
