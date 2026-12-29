package com.iwip.qingci.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode

/** 语义色（收入 / 支出 / 转账 / 退款 / 警告 / 危险 / 顶部渐变）。页面通过 [MaterialTheme.semanticColors] 读取。 */
val LocalSemanticColors = staticCompositionLocalOf { QingciPalette.of(SkinId.DAILAN, false).semantic }

/** 当前完整调色板（需要中性层额外 token 时使用）。 */
val LocalQingciPalette = staticCompositionLocalOf { QingciPalette.of(SkinId.DAILAN, false) }

val MaterialTheme.semanticColors: SemanticColors
    @Composable get() = LocalSemanticColors.current

val MaterialTheme.qingciPalette: QingciPalette
    @Composable get() = LocalQingciPalette.current

/**
 * 全局主题：皮肤 × 主题模式 × 可选动态取色（方案 7.4）。
 * - 主题模式为 [ThemeMode.SYSTEM] 时跟随系统深浅变化，不重建 Activity；
 * - 开启动态取色（Android 12+）时系统壁纸配色优先于皮肤，语义色仍取当前皮肤所在深浅模式的值。
 */
@Composable
fun QingciTheme(
    skin: SkinId = SkinId.DAILAN,
    themeMode: ThemeMode = ThemeMode.LIGHT,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = QingciPalette.of(skin, dark)
    val context = LocalContext.current
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> palette.toColorScheme()
    }
    CompositionLocalProvider(
        LocalQingciPalette provides palette,
        LocalSemanticColors provides palette.semantic,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QingciTypography,
            content = content,
        )
    }
}

private fun QingciPalette.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primarySoft,
        onPrimaryContainer = if (isDark) primary else primaryStrong,
        inversePrimary = primarySoft,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primarySoft,
        onSecondaryContainer = onBackground,
        tertiary = primaryStrong,
        onTertiary = onPrimary,
        tertiaryContainer = primarySoft,
        onTertiaryContainer = onBackground,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = primary,
        inverseSurface = snackBackground,
        inverseOnSurface = onSnack,
        error = danger,
        onError = Color.White,
        outline = outline,
        outlineVariant = outline.copy(alpha = 0.62f),
        scrim = Color.Black,
        surfaceBright = surface,
        surfaceDim = background,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = surfaceVariant,
    )
}
