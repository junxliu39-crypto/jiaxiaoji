package com.iwip.qingci.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.iwip.qingci.domain.model.SkinId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QingciPaletteTest {

    private val allSkins = SkinId.entries
    private val allCombos = allSkins.flatMap { skin -> listOf(false, true).map { dark -> skin to dark } }

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }

    @Test
    fun everySkinHasLightAndDarkVariant() {
        assertEquals(5, allSkins.size)
        assertEquals(10, allCombos.size)
        allCombos.forEach { (skin, dark) ->
            val palette = QingciPalette.of(skin, dark)
            assertEquals("${skin.key} dark=$dark", dark, palette.isDark)
        }
    }

    @Test
    fun skinPrimaryDiffersAcrossSkinsWithinSameMode() {
        listOf(false, true).forEach { dark ->
            val primaries = allSkins.map { QingciPalette.of(it, dark).primary }
            assertEquals("同一深浅模式下 5 套皮肤主色应互不相同", 5, primaries.distinct().size)
        }
    }

    @Test
    fun darkPrimaryIsDifferentFromLightPrimary() {
        allSkins.forEach { skin ->
            assertNotEquals(skin.key, QingciPalette.of(skin, false).primary, QingciPalette.of(skin, true).primary)
        }
    }

    @Test
    fun semanticColorsDoNotChangeWithSkin() {
        // 语义层固定不随皮肤变化；hero 渐变与 textTertiary 属于品牌 / 中性层，随皮肤变化，不参与比较
        fun fixedColors(p: QingciPalette) = listOf(
            p.income, p.expense, p.transfer, p.refund, p.warning, p.danger,
        )

        listOf(false, true).forEach { dark ->
            val reference = fixedColors(QingciPalette.of(SkinId.QINGCI, dark))
            allSkins.drop(1).forEach { skin ->
                assertEquals(
                    "${skin.key} dark=$dark 语义色（收支/转账/退款/警告/危险）不应随皮肤变化",
                    reference,
                    fixedColors(QingciPalette.of(skin, dark)),
                )
            }
        }
    }

    @Test
    fun bodyTextMeetsContrastOnBackground() {
        allCombos.forEach { (skin, dark) ->
            val p = QingciPalette.of(skin, dark)
            val ratio = contrast(p.onBackground, p.background)
            assertTrue("${skin.key} dark=$dark 正文与背景对比度 $ratio < 4.5", ratio >= 4.5f)
            val ratioOnSurface = contrast(p.onBackground, p.surface)
            assertTrue("${skin.key} dark=$dark 正文与卡片对比度 $ratioOnSurface < 4.5", ratioOnSurface >= 4.5f)
        }
    }

    @Test
    fun heroCardUsesSkinGradientAndContrastingForeground() {
        allCombos.forEach { (skin, dark) ->
            val p = QingciPalette.of(skin, dark)
            assertNotEquals("${skin.key} dark=$dark 顶部卡片渐变两端应有区分", p.heroStart, p.heroEnd)
            val ratio = contrast(p.onHero, p.heroStart)
            assertTrue("${skin.key} dark=$dark 顶部卡片文字对比度 $ratio < 3", ratio >= 3f)
        }
    }
}
