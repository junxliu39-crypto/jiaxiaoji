package com.iwip.qingci.feature.editor

/**
 * 记一笔页无障碍与大字布局规则（纯 JVM，便于单测，方案 9.4）：
 * - 表单胶囊 / 摘要行的朗读文本统一拼接（标签 + 值，自动跳过空白）；
 * - 集中定义「大字体」阈值，供语音确认卡片等窄容器从横排切为纵排。
 */
internal object EditorA11y {
    /** 字体缩放达到该值时，语音确认卡片操作按钮等窄容器改为纵向堆叠，避免文字互相挤压。 */
    const val LARGE_FONT_SCALE = 1.5f

    fun isLargeFont(fontScale: Float): Boolean = fontScale >= LARGE_FONT_SCALE

    /**
     * 表单字段朗读文本：标签 + 值，用中文逗号分隔，空标签 / 空值自动省略。
     * 例：("账户", "支付宝") → 「账户，支付宝」；("日期", "12月28日") → 「日期，12月28日」。
     */
    fun fieldLabel(label: String?, value: String): String = buildList {
        label?.takeIf { it.isNotBlank() }?.let(::add)
        value.takeIf { it.isNotBlank() }?.let(::add)
    }.joinToString("，")
}
