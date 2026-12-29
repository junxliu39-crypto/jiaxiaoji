package com.iwip.qingci.feature.budget

/**
 * 预算页无障碍与大字布局规则（纯 JVM，便于单测，方案 9.4）：
 * - 总预算卡 / 分类预算行 / 摘要项统一生成朗读文本（中文逗号分隔，自动跳过空白）；
 * - 集中定义「大字体」阈值，供总预算卡主数字、摘要行与分类预算行从横排切为纵排。
 */
internal object BudgetA11y {
    /** 字体缩放达到该值时，总预算卡摘要项与分类预算行改为上下堆叠，避免 200% 字体互相挤压。 */
    const val LARGE_FONT_SCALE = 1.5f

    fun isLargeFont(fontScale: Float): Boolean = fontScale >= LARGE_FONT_SCALE

    /**
     * 预算卡合并朗读文本：标题在前，随后按顺序拼接各片段（已用 / 额度、进度、剩余可用、日均可用等），
     * 空标题 / 空片段自动跳过。
     * 例：「12月总预算，已用 ¥3,260 / ¥4,000，81%，剩余可用，¥740」。
     */
    fun cardLabel(title: String, parts: List<String>): String = buildList {
        title.takeIf { it.isNotBlank() }?.let(::add)
        addAll(parts.filter { it.isNotBlank() })
    }.joinToString("，")

    /** 分类预算行朗读文本：分类名 → 已用 / 额度 → 百分比（超支时为「超 N%」），跳过空白。 */
    fun categoryLabel(name: String, amount: String, percent: String): String =
        listOf(name, amount, percent).filter { it.isNotBlank() }.joinToString("，")

    /** 摘要项朗读文本：标签 + 值，空标签 / 空值自动跳过。例：「剩余可用，¥740」。 */
    fun metricLabel(label: String, value: String): String = listOf(label, value)
        .filter { it.isNotBlank() }
        .joinToString("，")
}
