package com.iwip.qingci.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.iwip.qingci.domain.model.SkinId

/** 解析 #RRGGBB / RRGGBB 色值；非法或为空时返回 [fallback]。 */
fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    val normalized = if (hex.startsWith("#")) hex else "#$hex"
    return try {
        Color(android.graphics.Color.parseColor(normalized))
    } catch (_: IllegalArgumentException) {
        fallback
    }
}

/**
 * 分类 / 账户自定义色在深色模式下的自适应（方案 6.3）：
 * 亮度过低时向白色混合，保证图标与文字在深色底上可辨认；浅色模式原样使用。
 */
fun adaptiveCustomColor(base: Color, isDark: Boolean): Color {
    if (!isDark) return base
    return if (base.luminance() >= 0.36f) base else lerp(base, Color.White, 0.42f)
}

/**
 * 一套皮肤在某一深浅模式下的完整配色 token（来源：docs/prototype/index.html 的 CSS 变量）。
 * 分层约定（方案 7.4）：
 * - 品牌层：primary / primaryStrong / primarySoft / heroStart / heroEnd —— 随皮肤 × 深浅变化；
 * - 中性层：background / surface / surfaceVariant / outline / onBackground —— 随皮肤变化；
 * - 语义层：income / expense / transfer / refund / warning / danger —— 固定，不随皮肤变化。
 */
@Immutable
data class QingciPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    val textTertiary: Color,
    val primary: Color,
    val primaryStrong: Color,
    val primarySoft: Color,
    val onPrimary: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val onHero: Color,
    val income: Color,
    val expense: Color,
    val transfer: Color,
    val refund: Color,
    val warning: Color,
    val danger: Color,
    val snackBackground: Color,
    val onSnack: Color,
) {
    val semantic: SemanticColors
        get() = SemanticColors(
            income = income,
            expense = expense,
            transfer = transfer,
            refund = refund,
            warning = warning,
            danger = danger,
            heroStart = heroStart,
            heroEnd = heroEnd,
            onHero = onHero,
            textTertiary = textTertiary,
        )

    companion object {
        fun of(skin: SkinId, dark: Boolean): QingciPalette = when (skin) {
            SkinId.QINGCI -> if (dark) QINGCI_DARK else QINGCI_LIGHT
            SkinId.DAILAN -> if (dark) DAILAN_DARK else DAILAN_LIGHT
            SkinId.NUANTAO -> if (dark) NUANTAO_DARK else NUANTAO_LIGHT
            SkinId.OUZI -> if (dark) OUZI_DARK else OUZI_LIGHT
            SkinId.SHIMO -> if (dark) SHIMO_DARK else SHIMO_LIGHT
        }
    }
}

/** 语义色（通过 [LocalSemanticColors] 提供给页面；收入 / 支出 / 转账 / 退款 / 警告 / 危险 + 顶部渐变）。 */
@Immutable
data class SemanticColors(
    val income: Color,
    val expense: Color,
    val transfer: Color,
    val refund: Color,
    val warning: Color,
    val danger: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val onHero: Color,
    val textTertiary: Color,
)

// ---------- 青瓷（默认） ----------
private val QINGCI_LIGHT = QingciPalette(
    isDark = false,
    background = Color(0xFFF4F7F5), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFEEF3F0), outline = Color(0xFFE2E9E4),
    onBackground = Color(0xFF16211D), onSurfaceVariant = Color(0xFF6B7A74), textTertiary = Color(0xFF95A39D),
    primary = Color(0xFF2E7D6B), primaryStrong = Color(0xFF245F53), primarySoft = Color(0xFFE2F1EC), onPrimary = Color(0xFFFFFFFF),
    heroStart = Color(0xFF2E7D6B), heroEnd = Color(0xFF245F53), onHero = Color(0xFFFFFFFF),
    income = Color(0xFF1F9D63), expense = Color(0xFF1B2622), transfer = Color(0xFF2F6FD0), refund = Color(0xFF1F9D63),
    warning = Color(0xFFDD8A1E), danger = Color(0xFFD24F4A),
    snackBackground = Color(0xFF1C2A25), onSnack = Color(0xFFFFFFFF),
)
private val QINGCI_DARK = QingciPalette(
    isDark = true,
    background = Color(0xFF0E1311), surface = Color(0xFF18201D), surfaceVariant = Color(0xFF202B27), outline = Color(0xFF2B3833),
    onBackground = Color(0xFFE9F0ED), onSurfaceVariant = Color(0xFF93A39D), textTertiary = Color(0xFF6F7F79),
    primary = Color(0xFF57B8A1), primaryStrong = Color(0xFF3D9480), primarySoft = Color(0xFF1C322C), onPrimary = Color(0xFF08110E),
    heroStart = Color(0xFF20544A), heroEnd = Color(0xFF183F37), onHero = Color(0xFFEAF6F2),
    income = Color(0xFF4CC38A), expense = Color(0xFFEEF4F1), transfer = Color(0xFF72AAFF), refund = Color(0xFF4CC38A),
    warning = Color(0xFFF0A63A), danger = Color(0xFFEF7B76),
    snackBackground = Color(0xFFE9F0ED), onSnack = Color(0xFF101815),
)

// ---------- 黛蓝 ----------
private val DAILAN_LIGHT = QingciPalette(
    isDark = false,
    background = Color(0xFFF3F6FA), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFECF1F8), outline = Color(0xFFDFE6F0),
    onBackground = Color(0xFF15202B), onSurfaceVariant = Color(0xFF68778A), textTertiary = Color(0xFF93A1B2),
    primary = Color(0xFF2F6FD0), primaryStrong = Color(0xFF2358A8), primarySoft = Color(0xFFE2EDFB), onPrimary = Color(0xFFFFFFFF),
    heroStart = Color(0xFF2F6FD0), heroEnd = Color(0xFF2358A8), onHero = Color(0xFFFFFFFF),
    income = Color(0xFF1F9D63), expense = Color(0xFF1B2622), transfer = Color(0xFF2F6FD0), refund = Color(0xFF1F9D63),
    warning = Color(0xFFDD8A1E), danger = Color(0xFFD24F4A),
    snackBackground = Color(0xFF16202C), onSnack = Color(0xFFFFFFFF),
)
private val DAILAN_DARK = QingciPalette(
    isDark = true,
    background = Color(0xFF0C1118), surface = Color(0xFF161F2A), surfaceVariant = Color(0xFF1F2A38), outline = Color(0xFF2A3747),
    onBackground = Color(0xFFE8EFF6), onSurfaceVariant = Color(0xFF92A1B3), textTertiary = Color(0xFF6D7D8F),
    primary = Color(0xFF6AA7F5), primaryStrong = Color(0xFF4483D8), primarySoft = Color(0xFF1A2C43), onPrimary = Color(0xFF07111E),
    heroStart = Color(0xFF1D3F6B), heroEnd = Color(0xFF152D4F), onHero = Color(0xFFE6F0FB),
    income = Color(0xFF4CC38A), expense = Color(0xFFEEF4F1), transfer = Color(0xFF72AAFF), refund = Color(0xFF4CC38A),
    warning = Color(0xFFF0A63A), danger = Color(0xFFEF7B76),
    snackBackground = Color(0xFFE8EFF6), onSnack = Color(0xFF0C141D),
)

// ---------- 暖陶 ----------
private val NUANTAO_LIGHT = QingciPalette(
    isDark = false,
    background = Color(0xFFFAF6F2), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFF5EEE9), outline = Color(0xFFECE1D9),
    onBackground = Color(0xFF241A15), onSurfaceVariant = Color(0xFF7C6A61), textTertiary = Color(0xFFA7958C),
    primary = Color(0xFFC2603F), primaryStrong = Color(0xFF9D4A2D), primarySoft = Color(0xFFF8E9E2), onPrimary = Color(0xFFFFFFFF),
    heroStart = Color(0xFFC2603F), heroEnd = Color(0xFF9D4A2D), onHero = Color(0xFFFFFFFF),
    income = Color(0xFF1F9D63), expense = Color(0xFF1B2622), transfer = Color(0xFF2F6FD0), refund = Color(0xFF1F9D63),
    warning = Color(0xFFDD8A1E), danger = Color(0xFFD24F4A),
    snackBackground = Color(0xFF2A1C16), onSnack = Color(0xFFFFFFFF),
)
private val NUANTAO_DARK = QingciPalette(
    isDark = true,
    background = Color(0xFF130E0C), surface = Color(0xFF1E1714), surfaceVariant = Color(0xFF2A201C), outline = Color(0xFF392A23),
    onBackground = Color(0xFFF2E9E3), onSurfaceVariant = Color(0xFFB39F94), textTertiary = Color(0xFF85716A),
    primary = Color(0xFFEB8F6B), primaryStrong = Color(0xFFC96B49), primarySoft = Color(0xFF3A2219), onPrimary = Color(0xFF1B0C06),
    heroStart = Color(0xFF5A2E1E), heroEnd = Color(0xFF3F2015), onHero = Color(0xFFF8ECE4),
    income = Color(0xFF4CC38A), expense = Color(0xFFEEF4F1), transfer = Color(0xFF72AAFF), refund = Color(0xFF4CC38A),
    warning = Color(0xFFF0A63A), danger = Color(0xFFEF7B76),
    snackBackground = Color(0xFFF2E9E3), onSnack = Color(0xFF160F0C),
)

// ---------- 藕紫 ----------
private val OUZI_LIGHT = QingciPalette(
    isDark = false,
    background = Color(0xFFF7F4FB), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFF0EBF8), outline = Color(0xFFE5DFF0),
    onBackground = Color(0xFF1E1A26), onSurfaceVariant = Color(0xFF70697F), textTertiary = Color(0xFF9C96AB),
    primary = Color(0xFF7B5EA7), primaryStrong = Color(0xFF5F4785), primarySoft = Color(0xFFEDE7F7), onPrimary = Color(0xFFFFFFFF),
    heroStart = Color(0xFF7B5EA7), heroEnd = Color(0xFF5F4785), onHero = Color(0xFFFFFFFF),
    income = Color(0xFF1F9D63), expense = Color(0xFF1B2622), transfer = Color(0xFF2F6FD0), refund = Color(0xFF1F9D63),
    warning = Color(0xFFDD8A1E), danger = Color(0xFFD24F4A),
    snackBackground = Color(0xFF1E1A28), onSnack = Color(0xFFFFFFFF),
)
private val OUZI_DARK = QingciPalette(
    isDark = true,
    background = Color(0xFF100E15), surface = Color(0xFF1A1722), surfaceVariant = Color(0xFF231F2E), outline = Color(0xFF312B3F),
    onBackground = Color(0xFFEEEEF5), onSurfaceVariant = Color(0xFFA29BB2), textTertiary = Color(0xFF7C758D),
    primary = Color(0xFFAB8FE0), primaryStrong = Color(0xFF8366BB), primarySoft = Color(0xFF2B223F), onPrimary = Color(0xFF0F0A1B),
    heroStart = Color(0xFF3A2A5C), heroEnd = Color(0xFF2A1F44), onHero = Color(0xFFEFE9FB),
    income = Color(0xFF4CC38A), expense = Color(0xFFEEF4F1), transfer = Color(0xFF72AAFF), refund = Color(0xFF4CC38A),
    warning = Color(0xFFF0A63A), danger = Color(0xFFEF7B76),
    snackBackground = Color(0xFFEEEEF5), onSnack = Color(0xFF12101A),
)

// ---------- 石墨 ----------
private val SHIMO_LIGHT = QingciPalette(
    isDark = false,
    background = Color(0xFFF5F6F7), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFEEF0F3), outline = Color(0xFFE2E6EA),
    onBackground = Color(0xFF181D23), onSurfaceVariant = Color(0xFF69737D), textTertiary = Color(0xFF96A0A9),
    primary = Color(0xFF4D5B6B), primaryStrong = Color(0xFF38444F), primarySoft = Color(0xFFE8EDF1), onPrimary = Color(0xFFFFFFFF),
    heroStart = Color(0xFF4D5B6B), heroEnd = Color(0xFF38444F), onHero = Color(0xFFFFFFFF),
    income = Color(0xFF1F9D63), expense = Color(0xFF1B2622), transfer = Color(0xFF2F6FD0), refund = Color(0xFF1F9D63),
    warning = Color(0xFFDD8A1E), danger = Color(0xFFD24F4A),
    snackBackground = Color(0xFF1A2026), onSnack = Color(0xFFFFFFFF),
)
private val SHIMO_DARK = QingciPalette(
    isDark = true,
    background = Color(0xFF0E1012), surface = Color(0xFF181B1F), surfaceVariant = Color(0xFF21252A), outline = Color(0xFF2E3339),
    onBackground = Color(0xFFECEEF0), onSurfaceVariant = Color(0xFF99A2AA), textTertiary = Color(0xFF757E86),
    primary = Color(0xFF9AABBB), primaryStrong = Color(0xFF76899B), primarySoft = Color(0xFF202931), onPrimary = Color(0xFF0A0F13),
    heroStart = Color(0xFF2C3844), heroEnd = Color(0xFF1F2831), onHero = Color(0xFFEEF2F5),
    income = Color(0xFF4CC38A), expense = Color(0xFFEEF4F1), transfer = Color(0xFF72AAFF), refund = Color(0xFF4CC38A),
    warning = Color(0xFFF0A63A), danger = Color(0xFFEF7B76),
    snackBackground = Color(0xFFECEEF0), onSnack = Color(0xFF0F1215),
)
