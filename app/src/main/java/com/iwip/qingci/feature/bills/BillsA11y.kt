package com.iwip.qingci.feature.bills

/**
 * 明细页无障碍与大字布局规则（纯 JVM，便于单测，方案 9.4）：
 * 流水行 / 日期组头本身是可点击或可朗读的聚合节点，这里统一生成朗读文本；
 * 并集中定义“大字体”阈值，供多处从横排切为纵排。
 */
internal object BillsA11y {
    /** 字体缩放达到该值时，日期组头等窄容器改为上下两行，避免互相挤压。 */
    const val LARGE_FONT_SCALE = 1.5f

    fun isLargeFont(fontScale: Float): Boolean = fontScale >= LARGE_FONT_SCALE

    /**
     * 流水行朗读文本：分类（退款时附标注）→ 备注 / 账户 → 金额，用中文逗号分隔并跳过空白片段。
     * 例：「餐饮，午饭 · 支付宝，-¥32.50」「购物（退款），退货款 · 支付宝，+¥12.00」。
     */
    fun rowLabel(
        title: String,
        subtitle: String?,
        amount: String,
        refundBadge: String? = null,
    ): String = buildList {
        add(if (refundBadge.isNullOrBlank()) title else "$title（$refundBadge）")
        subtitle?.takeIf { it.isNotBlank() }?.let(::add)
        add(amount)
    }.joinToString("，")

    /** 日期组头朗读文本：日期 + 当日小计；小计为空时只读日期。 */
    fun dayLabel(heading: String, parts: List<String>): String = buildList {
        add(heading)
        addAll(parts.filter { it.isNotBlank() })
    }.joinToString("，")
}
