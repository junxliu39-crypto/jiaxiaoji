package com.iwip.qingci.feature.settings

/**
 * 设置页无障碍与大字布局规则（纯 JVM，便于单测，方案 9.4）：
 * 集中定义「大字体」阈值，供设置行把右侧当前值移到副标题下方、以及分段切换改为纵向可增长高度。
 */
internal object SettingsA11y {
    /** 字体缩放达到该值时，设置行的当前值换行到标题 / 副标题下方，避免 200% 字体挤压标题。 */
    const val LARGE_FONT_SCALE = 1.5f

    fun isLargeFont(fontScale: Float): Boolean = fontScale >= LARGE_FONT_SCALE
}
