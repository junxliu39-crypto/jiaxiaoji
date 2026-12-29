package com.iwip.qingci.feature.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 设置页无障碍与大字布局规则单测。 */
class SettingsA11yTest {

    @Test
    fun isLargeFont_falseBelowThreshold() {
        assertFalse(SettingsA11y.isLargeFont(1.0f))
        assertFalse(SettingsA11y.isLargeFont(1.49f))
    }

    @Test
    fun isLargeFont_trueAtAndAboveThreshold() {
        assertTrue(SettingsA11y.isLargeFont(1.5f))
        assertTrue(SettingsA11y.isLargeFont(2.0f))
    }
}
