package com.iwip.qingci.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 内置简笔线性图标：由 docs/prototype/index.html 的 SVG symbol 自动生成（tools/gen_icons.py），
 * 24×24 viewBox、描边 1.7、圆头圆角；颜色统一为黑色，由 Icon(tint = ...) 着色。
 * 名称与原型 symbol 对应：i-kebab-case → UpperCamelCase，例如 i-chev-down → ChevDown。
 * 请勿手改本文件；改图标请改原型后重新生成。
 */
object QingciIcons {

    /** i-search */
    val Search: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Search", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 4.5 11 A 6.5 6.5 0 1 0 17.5 11 A 6.5 6.5 0 1 0 4.5 11 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M15.8 15.8L20.5 20.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-more */
    val More: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.More", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 10.9 5.5 A 1.1 1.1 0 1 0 13.1 5.5 A 1.1 1.1 0 1 0 10.9 5.5 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
            addPath(
                pathData = PathParser().parsePathString("M 10.9 12 A 1.1 1.1 0 1 0 13.1 12 A 1.1 1.1 0 1 0 10.9 12 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
            addPath(
                pathData = PathParser().parsePathString("M 10.9 18.5 A 1.1 1.1 0 1 0 13.1 18.5 A 1.1 1.1 0 1 0 10.9 18.5 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-chev-down */
    val ChevDown: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.ChevDown", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M6 9.5l6 6 6-6").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-chev-left */
    val ChevLeft: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.ChevLeft", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M14.5 5.5L8 12l6.5 6.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-chev-right */
    val ChevRight: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.ChevRight", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M9.5 5.5L16 12l-6.5 6.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-plus */
    val Plus: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Plus", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 5v14M5 12h14").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-x */
    val X: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.X", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M6.5 6.5l11 11M17.5 6.5l-11 11").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-check */
    val Check: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Check", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M5 12.5l4.5 4.5L19 7").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-mic */
    val Mic: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Mic", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 12 3 H 12 A 3 3 0 0 1 15 6 V 11 A 3 3 0 0 1 12 14 H 12 A 3 3 0 0 1 9 11 V 6 A 3 3 0 0 1 12 3 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M5.5 11.5a6.5 6.5 0 0 0 13 0").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 18v3").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-camera */
    val Camera: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Camera", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4.5 8.5h2.6l1.4-2h7l1.4 2h2.6A1.5 1.5 0 0 1 21 10v8a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 18v-8a1.5 1.5 0 0 1 1.5-1.5z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 8.8 13.3 A 3.2 3.2 0 1 0 15.2 13.3 A 3.2 3.2 0 1 0 8.8 13.3 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-backspace */
    val Backspace: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Backspace", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M9 5h10.5A1.5 1.5 0 0 1 21 6.5v11a1.5 1.5 0 0 1-1.5 1.5H9l-5.5-7z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 9.6l4 4.8M16 9.6l-4 4.8").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-edit */
    val Edit: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Edit", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4 20h4.2L20.5 7.7l-4.2-4.2L4 15.8z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M13.8 6l4.2 4.2").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-card */
    val Card: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Card", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 5.5 5.5 H 18.5 A 2.5 2.5 0 0 1 21 8 V 16 A 2.5 2.5 0 0 1 18.5 18.5 H 5.5 A 2.5 2.5 0 0 1 3 16 V 8 A 2.5 2.5 0 0 1 5.5 5.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M3 10h18").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-credit */
    val Credit: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Credit", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 5.5 5.5 H 18.5 A 2.5 2.5 0 0 1 21 8 V 16 A 2.5 2.5 0 0 1 18.5 18.5 H 5.5 A 2.5 2.5 0 0 1 3 16 V 8 A 2.5 2.5 0 0 1 5.5 5.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M3 10h18M7 14.8h4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-wallet */
    val Wallet: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Wallet", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M19.5 7.5V6a1.5 1.5 0 0 0-1.8-1.5L5.2 6.3A1.7 1.7 0 0 0 4 7.8V18a1.5 1.5 0 0 0 1.5 1.5h14A1.5 1.5 0 0 0 21 18V9a1.5 1.5 0 0 0-1.5-1.5H4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 15.7 13.75 A 1.1 1.1 0 1 0 17.9 13.75 A 1.1 1.1 0 1 0 15.7 13.75 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-cash */
    val Cash: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Cash", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 5 6 H 19 A 2.5 2.5 0 0 1 21.5 8.5 V 15.5 A 2.5 2.5 0 0 1 19 18 H 5 A 2.5 2.5 0 0 1 2.5 15.5 V 8.5 A 2.5 2.5 0 0 1 5 6 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 9.4 12 A 2.6 2.6 0 1 0 14.6 12 A 2.6 2.6 0 1 0 9.4 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M6 12h.01M18 12h.01").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-sun */
    val Sun: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Sun", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 8 12 A 4 4 0 1 0 16 12 A 4 4 0 1 0 8 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 2.8v2.2M12 19v2.2M2.8 12H5M19 12h2.2M5.5 5.5l1.6 1.6M16.9 16.9l1.6 1.6M18.5 5.5l-1.6 1.6M7.1 16.9l-1.6 1.6").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-swatch */
    val Swatch: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Swatch", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 3.8 9.2 A 5.2 5.2 0 1 0 14.2 9.2 A 5.2 5.2 0 1 0 3.8 9.2 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 9.8 9.2 A 5.2 5.2 0 1 0 20.2 9.2 A 5.2 5.2 0 1 0 9.8 9.2 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 6.8 14.8 A 5.2 5.2 0 1 0 17.2 14.8 A 5.2 5.2 0 1 0 6.8 14.8 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-palette */
    val Palette: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Palette", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 3.5 12 A 8.5 8.5 0 1 0 20.5 12 A 8.5 8.5 0 1 0 3.5 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 7.35 10 A 1.05 1.05 0 1 0 9.45 10 A 1.05 1.05 0 1 0 7.35 10 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
            addPath(
                pathData = PathParser().parsePathString("M 10.95 7.8 A 1.05 1.05 0 1 0 13.05 7.8 A 1.05 1.05 0 1 0 10.95 7.8 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
            addPath(
                pathData = PathParser().parsePathString("M 14.55 10 A 1.05 1.05 0 1 0 16.65 10 A 1.05 1.05 0 1 0 14.55 10 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-calendar */
    val Calendar: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Calendar", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 6 5 H 18 A 2.5 2.5 0 0 1 20.5 7.5 V 17.5 A 2.5 2.5 0 0 1 18 20 H 6 A 2.5 2.5 0 0 1 3.5 17.5 V 7.5 A 2.5 2.5 0 0 1 6 5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M3.5 10h17M8 3v4M16 3v4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-lock */
    val Lock: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Lock", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 7.5 10.5 H 16.5 A 2.5 2.5 0 0 1 19 13 V 17.5 A 2.5 2.5 0 0 1 16.5 20 H 7.5 A 2.5 2.5 0 0 1 5 17.5 V 13 A 2.5 2.5 0 0 1 7.5 10.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M8 10.5V8a4 4 0 0 1 8 0v2.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 11 15.2 A 1 1 0 1 0 13 15.2 A 1 1 0 1 0 11 15.2 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-shield */
    val Shield: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Shield", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 3.5l7 2.7v5.5c0 4.2-2.8 7.3-7 8.8-4.2-1.5-7-4.6-7-8.8V6.2z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M9.2 12l2.1 2.1 4-4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-key */
    val Key: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Key", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 4.4 15.5 A 3.6 3.6 0 1 0 11.6 15.5 A 3.6 3.6 0 1 0 4.4 15.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M10.6 13l8.4-8.4M15.8 6.8l2.6 2.6M13.4 9.2l2 2").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-file */
    val File: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.File", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M7 3.5h7l4 4v13H7z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M14 3.5v4h4M10 12h5M10 15.5h5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-backup */
    val Backup: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Backup", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 6 4 H 18 A 2.5 2.5 0 0 1 20.5 6.5 V 17.5 A 2.5 2.5 0 0 1 18 20 H 6 A 2.5 2.5 0 0 1 3.5 17.5 V 6.5 A 2.5 2.5 0 0 1 6 4 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 8v6M9.2 11.4L12 14.2l2.8-2.8").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-restore */
    val Restore: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Restore", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4.5 12a7.5 7.5 0 1 0 2.6-5.7").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M4.5 4.8v4h4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-bell */
    val Bell: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Bell", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 4a6 6 0 0 1 6 6v4.8l1.6 2.2H4.4L6 14.8V10a6 6 0 0 1 6-6z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M10 20.3a2.2 2.2 0 0 0 4 0").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-trash */
    val Trash: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Trash", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4.5 7h15M9.5 7V4.5h5V7M6.5 7l.9 12.5h9.2L17.5 7").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M10 11v5.5M14 11v5.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-globe */
    val Globe: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Globe", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 3.5 12 A 8.5 8.5 0 1 0 20.5 12 A 8.5 8.5 0 1 0 3.5 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M3.5 12h17").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 3.5c2.5 2.3 3.8 5.2 3.8 8.5s-1.3 6.2-3.8 8.5c-2.5-2.3-3.8-5.2-3.8-8.5S9.5 5.8 12 3.5z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-info */
    val Info: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Info", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 3.5 12 A 8.5 8.5 0 1 0 20.5 12 A 8.5 8.5 0 1 0 3.5 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 11v5.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 11.05 7.9 A 0.95 0.95 0 1 0 12.95 7.9 A 0.95 0.95 0 1 0 11.05 7.9 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-book */
    val Book: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Book", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M5.5 4h11A1.5 1.5 0 0 1 18 5.5V20H7a1.5 1.5 0 0 1-1.5-1.5z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M5.5 18.5H18M9 8h5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-bank */
    val Bank: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Bank", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M3.5 9.5L12 4l8.5 5.5z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M6 10.2v6.8M12 10.2v6.8M18 10.2v6.8").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M4 20h16").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-target */
    val Target: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Target", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 3.5 12 A 8.5 8.5 0 1 0 20.5 12 A 8.5 8.5 0 1 0 3.5 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 7.7 12 A 4.3 4.3 0 1 0 16.3 12 A 4.3 4.3 0 1 0 7.7 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 11 12 A 1 1 0 1 0 13 12 A 1 1 0 1 0 11 12 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-user */
    val User: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.User", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 8.3 8.3 A 3.7 3.7 0 1 0 15.7 8.3 A 3.7 3.7 0 1 0 8.3 8.3 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M4.7 20c.7-3.6 3.6-5.6 7.3-5.6s6.6 2 7.3 5.6").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-receipt */
    val Receipt: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Receipt", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M6 3.5h12v17l-2.4-1.6-2.4 1.6-2.4-1.6-2.4 1.6L6 18.9z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M9 8.5h6M9 12.3h4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-pie */
    val Pie: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Pie", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 3.5v8.5h8.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M20.5 12A8.5 8.5 0 1 1 12 3.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-chart */
    val Chart: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Chart", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4.5 19.5V11M9.5 19.5V5M14.5 19.5v-6.5M19.5 19.5V8.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M3 19.5h18").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-swap */
    val Swap: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Swap", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M6.5 4.5L3 8l3.5 3.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M3 8h13.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M17.5 12.5L21 16l-3.5 3.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M21 16H7.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-tag */
    val Tag: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Tag", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M11.2 3.5H4.5V10l9.3 9.3 6.7-6.7z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 6.9 7.1 A 1.2 1.2 0 1 0 9.3 7.1 A 1.2 1.2 0 1 0 6.9 7.1 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-repeat */
    val Repeat: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Repeat", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4.5 12a5.5 5.5 0 0 1 5.5-5.5h9").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M16 3.5l3 3-3 3").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M19.5 12a5.5 5.5 0 0 1-5.5 5.5H5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M8 14.5l-3 3 3 3").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-upload */
    val Upload: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Upload", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 15.5V5M8.7 8.3L12 5l3.3 3.3").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M4.5 15.5V18a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-2.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-settings */
    val Settings: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Settings", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M5 7h2.2M11.2 7H19").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 7.2 7 A 2 2 0 1 0 11.2 7 A 2 2 0 1 0 7.2 7 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M5 12h8.2M17.2 12H19").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 13.2 12 A 2 2 0 1 0 17.2 12 A 2 2 0 1 0 13.2 12 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M5 17h2.2M11.2 17H19").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 7.2 17 A 2 2 0 1 0 11.2 17 A 2 2 0 1 0 7.2 17 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-wifi-off */
    val WifiOff: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.WifiOff", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M3.5 4.5l17 15").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M5.2 9.6a12.5 12.5 0 0 1 3.6-2.3").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 5.3c2.9 0 5.6 1.3 7.5 3.3").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M8.4 13.1a7.4 7.4 0 0 1 2.4-1.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M13.2 11.5c1.2.3 2.3.8 3.2 1.6").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 10.9 18.4 A 1.1 1.1 0 1 0 13.1 18.4 A 1.1 1.1 0 1 0 10.9 18.4 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-food */
    val Food: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Food", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M6 3.5v5.5a2.5 2.5 0 0 0 5 0V3.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M8.5 3.5v17").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M17 3.5c-1.7 2.1-2.5 4.4-2.5 6.9 0 1.5.8 2.6 2 3v7.1").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-bus */
    val Bus: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Bus", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 7 3.5 H 17 A 2.5 2.5 0 0 1 19.5 6 V 15.5 A 2.5 2.5 0 0 1 17 18 H 7 A 2.5 2.5 0 0 1 4.5 15.5 V 6 A 2.5 2.5 0 0 1 7 3.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M4.5 10.5h15").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M7.5 18v2M16.5 18v2").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 6.85 14.3 A 0.95 0.95 0 1 0 8.75 14.3 A 0.95 0.95 0 1 0 6.85 14.3 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
            addPath(
                pathData = PathParser().parsePathString("M 15.25 14.3 A 0.95 0.95 0 1 0 17.15 14.3 A 0.95 0.95 0 1 0 15.25 14.3 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-cart */
    val Cart: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Cart", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M3.5 4.5h2.3l2.4 10.2h10.1l1.9-7.1H7").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 8.4 19 A 1.4 1.4 0 1 0 11.2 19 A 1.4 1.4 0 1 0 8.4 19 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 15.9 19 A 1.4 1.4 0 1 0 18.7 19 A 1.4 1.4 0 1 0 15.9 19 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-basket */
    val Basket: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Basket", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4 9.5h16l-1.7 9.2H5.7z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M8.6 9.5L11 4.2M15.4 9.5L13 4.2").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-home */
    val Home: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Home", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M3.5 11L12 4l8.5 7").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M6 9.5V20h12V9.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M10 20v-5.3h4V20").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-droplet */
    val Droplet: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Droplet", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 3.5c3.2 3.9 5.5 6.7 5.5 9.6a5.5 5.5 0 0 1-11 0c0-2.9 2.3-5.7 5.5-9.6z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-phone */
    val Phone: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Phone", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 9.5 3 H 14.5 A 2.5 2.5 0 0 1 17 5.5 V 18.5 A 2.5 2.5 0 0 1 14.5 21 H 9.5 A 2.5 2.5 0 0 1 7 18.5 V 5.5 A 2.5 2.5 0 0 1 9.5 3 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M10.6 18h2.8").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-gamepad */
    val Gamepad: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Gamepad", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 7.6 7.5 H 16.4 A 4.6 4.6 0 0 1 21 12.1 V 12.9 A 4.6 4.6 0 0 1 16.4 17.5 H 7.6 A 4.6 4.6 0 0 1 3 12.9 V 12.1 A 4.6 4.6 0 0 1 7.6 7.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M7.3 10.3v4.4M5.2 12.5h4.2").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 14.45 11.2 A 0.95 0.95 0 1 0 16.35 11.2 A 0.95 0.95 0 1 0 14.45 11.2 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
            addPath(
                pathData = PathParser().parsePathString("M 16.65 13.7 A 0.95 0.95 0 1 0 18.55 13.7 A 0.95 0.95 0 1 0 16.65 13.7 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    /** i-pill */
    val Pill: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Pill", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 5.566 13.344 L 13.344 5.566 A 3.6 3.6 0 0 1 18.434 10.656 L 10.656 18.434 A 3.6 3.6 0 0 1 5.566 13.344 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M9.4 9.4l5.2 5.2").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-bookopen */
    val Bookopen: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Bookopen", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 6.6C9.9 5.1 7.2 4.4 4.5 4.8v13.4c2.7-.4 5.4.3 7.5 1.8 2.1-1.5 4.8-2.2 7.5-1.8V4.8c-2.7-.4-5.4.3-7.5 1.8z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 6.6V20").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-gift */
    val Gift: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Gift", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 4.5 8.8 H 19.5 A 1 1 0 0 1 20.5 9.8 V 11.8 A 1 1 0 0 1 19.5 12.8 H 4.5 A 1 1 0 0 1 3.5 11.8 V 9.8 A 1 1 0 0 1 4.5 8.8 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M5.2 12.8V20h13.6v-7.2M12 8.8V20").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 8.8C10.9 6 7.6 5 6.6 6.7 5.8 8.1 8.2 8.8 12 8.8zM12 8.8C13.1 6 16.4 5 17.4 6.7 18.2 8.1 15.8 8.8 12 8.8z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-plane */
    val Plane: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Plane", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 3.2c1 0 1.8.9 1.8 2v4.1l6.2 3.8v1.9l-6.2-1.9v3.7l2.2 1.7v1.6L12 19.2l-4 1.1v-1.6l2.2-1.7v-3.7L4 15v-1.9l6.2-3.8V5.2c0-1.1.8-2 1.8-2z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-paw */
    val Paw: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Paw", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 4.7 10.6 A 1.6 1.6 0 1 0 7.9 10.6 A 1.6 1.6 0 1 0 4.7 10.6 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 8.4 6.9 A 1.6 1.6 0 1 0 11.6 6.9 A 1.6 1.6 0 1 0 8.4 6.9 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 12.4 6.9 A 1.6 1.6 0 1 0 15.6 6.9 A 1.6 1.6 0 1 0 12.4 6.9 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 16.1 10.6 A 1.6 1.6 0 1 0 19.3 10.6 A 1.6 1.6 0 1 0 16.1 10.6 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M12 11.3c2.7 0 5.1 2 5.1 4.5 0 1.7-1.4 2.8-3.1 2.8-1 0-1.3-.4-2-.4s-1 .4-2 .4c-1.7 0-3.1-1.1-3.1-2.8 0-2.5 2.4-4.5 5.1-4.5z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-box */
    val Box: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Box", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M12 3.5l8 4.2v8.6l-8 4.2-8-4.2V7.7z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M4 7.7l8 4.2 8-4.2M12 11.9v8.6").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-award */
    val Award: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Award", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 6.5 9 A 5.5 5.5 0 1 0 17.5 9 A 5.5 5.5 0 1 0 6.5 9 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M8.4 13.6L7.4 20.5 12 18.1l4.6 2.4-1-6.9").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-briefcase */
    val Briefcase: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Briefcase", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 6 7.5 H 18 A 2.5 2.5 0 0 1 20.5 10 V 17 A 2.5 2.5 0 0 1 18 19.5 H 6 A 2.5 2.5 0 0 1 3.5 17 V 10 A 2.5 2.5 0 0 1 6 7.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M9 7.5V6a1.8 1.8 0 0 1 1.8-1.8h2.4A1.8 1.8 0 0 1 15 6v1.5M3.5 12.6h17").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-trending */
    val Trending: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Trending", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M3.5 17l6-6 4 4 7-7").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M15.5 8h5v5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-envelope */
    val Envelope: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Envelope", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 6 5.5 H 18 A 2.5 2.5 0 0 1 20.5 8 V 16 A 2.5 2.5 0 0 1 18 18.5 H 6 A 2.5 2.5 0 0 1 3.5 16 V 8 A 2.5 2.5 0 0 1 6 5.5 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M4.2 7.6L12 13l7.8-5.4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-arrow-dl */
    val ArrowDl: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.ArrowDl", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M17 7L7 17M7 10.5V17h6.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-arrow-ur */
    val ArrowUr: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.ArrowUr", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M7 17L17 7M10.5 7H17v6.5").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-signal */
    val Signal: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Signal", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M4 18v-3M9 18V10.5M14 18V6.5M19 18V4").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    /** i-battery */
    val Battery: ImageVector by lazy {
        ImageVector.Builder(name = "QingciIcons.Battery", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = PathParser().parsePathString("M 4.5 8 H 16.5 A 2 2 0 0 1 18.5 10 V 14 A 2 2 0 0 1 16.5 16 H 4.5 A 2 2 0 0 1 2.5 14 V 10 A 2 2 0 0 1 4.5 8 Z").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M21 11v2").toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = PathParser().parsePathString("M 5.5 10 H 13 A 1 1 0 0 1 14 11 V 13 A 1 1 0 0 1 13 14 H 5.5 A 1 1 0 0 1 4.5 13 V 11 A 1 1 0 0 1 5.5 10 Z").toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }

    private val byName: Map<String, ImageVector> by lazy {
        mapOf(
            "i-search" to Search,
            "i-more" to More,
            "i-chev-down" to ChevDown,
            "i-chev-left" to ChevLeft,
            "i-chev-right" to ChevRight,
            "i-plus" to Plus,
            "i-x" to X,
            "i-check" to Check,
            "i-mic" to Mic,
            "i-camera" to Camera,
            "i-backspace" to Backspace,
            "i-edit" to Edit,
            "i-card" to Card,
            "i-credit" to Credit,
            "i-wallet" to Wallet,
            "i-cash" to Cash,
            "i-sun" to Sun,
            "i-swatch" to Swatch,
            "i-palette" to Palette,
            "i-calendar" to Calendar,
            "i-lock" to Lock,
            "i-shield" to Shield,
            "i-key" to Key,
            "i-file" to File,
            "i-backup" to Backup,
            "i-restore" to Restore,
            "i-bell" to Bell,
            "i-trash" to Trash,
            "i-globe" to Globe,
            "i-info" to Info,
            "i-book" to Book,
            "i-bank" to Bank,
            "i-target" to Target,
            "i-user" to User,
            "i-receipt" to Receipt,
            "i-pie" to Pie,
            "i-chart" to Chart,
            "i-swap" to Swap,
            "i-tag" to Tag,
            "i-repeat" to Repeat,
            "i-upload" to Upload,
            "i-settings" to Settings,
            "i-wifi-off" to WifiOff,
            "i-food" to Food,
            "i-bus" to Bus,
            "i-cart" to Cart,
            "i-basket" to Basket,
            "i-home" to Home,
            "i-droplet" to Droplet,
            "i-phone" to Phone,
            "i-gamepad" to Gamepad,
            "i-pill" to Pill,
            "i-bookopen" to Bookopen,
            "i-gift" to Gift,
            "i-plane" to Plane,
            "i-paw" to Paw,
            "i-box" to Box,
            "i-award" to Award,
            "i-briefcase" to Briefcase,
            "i-trending" to Trending,
            "i-envelope" to Envelope,
            "i-arrow-dl" to ArrowDl,
            "i-arrow-ur" to ArrowUr,
            "i-signal" to Signal,
            "i-battery" to Battery,
        )
    }

    /** 按原型 symbol 名（含或不含 i- 前缀）取图标；未知名称回退到 Tag。 */
    fun of(name: String?): ImageVector {
        val key = name?.takeIf { it.isNotBlank() } ?: return Tag
        return byName[key] ?: byName["i-$key"] ?: Tag
    }

    /** 原型中全部图标名（不含 i- 前缀），用于图标选择器。 */
    val names: List<String> = listOf(
        "search", "more", "chev-down", "chev-left", "chev-right", "plus", "x", "check",
        "mic", "camera", "backspace", "edit", "card", "credit", "wallet", "cash",
        "sun", "swatch", "palette", "calendar", "lock", "shield", "key", "file",
        "backup", "restore", "bell", "trash", "globe", "info", "book", "bank",
        "target", "user", "receipt", "pie", "chart", "swap", "tag", "repeat",
        "upload", "settings", "wifi-off", "food", "bus", "cart", "basket", "home",
        "droplet", "phone", "gamepad", "pill", "bookopen", "gift", "plane", "paw",
        "box", "award", "briefcase", "trending", "envelope", "arrow-dl", "arrow-ur", "signal",
        "battery",
    )
}
