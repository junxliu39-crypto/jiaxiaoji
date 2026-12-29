package com.iwip.qingci.feature.mine

/**
 * 「我的」页无障碍与大字布局规则（纯 JVM，便于单测，方案 9.4）：
 * - 入口行合并朗读文本（标题 + 右侧计数 / 状态，跳过空白）；
 * - 集中定义「大字体」阈值，供入口行与首页卡片从横排切为纵排。
 */
internal object MineA11y {
    /** 字体缩放达到该值时，入口行的右侧值改为换行到标题下方，避免 200% 字体挤压标题。 */
    const val LARGE_FONT_SCALE = 1.5f

    fun isLargeFont(fontScale: Float): Boolean = fontScale >= LARGE_FONT_SCALE

    /**
     * 入口行朗读文本：标题 → 值（账本数 / 账户数 / 当前皮肤与主题等），用中文逗号分隔并跳过空白。
     * 例：「账本管理，3 个账本」「设置，青瓷 · 跟随系统」。
     */
    fun entryLabel(title: String, value: String): String = buildList {
        title.takeIf { it.isNotBlank() }?.let(::add)
        value.takeIf { it.isNotBlank() }?.let(::add)
    }.joinToString("，")
}
