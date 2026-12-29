package com.iwip.qingci.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameNormalizerTest {

    @Test
    fun normalize_trimsAndRemovesWhitespace() {
        assertEquals("餐饮", NameNormalizer.normalize("  餐 饮  "))
        assertEquals("coffee", NameNormalizer.normalize("\tCoffee\n"))
        assertEquals("", NameNormalizer.normalize("   \u3000 "))
    }

    @Test
    fun normalize_convertsFullWidthAsciiToHalfWidth() {
        // 全角字母、数字、符号与全角空格
        assertEquals("abc123", NameNormalizer.normalize("ＡＢＣ１２３"))
        assertEquals("a+b", NameNormalizer.normalize("Ａ＋Ｂ"))
        assertEquals("", NameNormalizer.normalize("\u3000"))
    }

    @Test
    fun normalize_isCaseInsensitive() {
        assertEquals("mcdonald", NameNormalizer.normalize("McDonald"))
        assertEquals(NameNormalizer.normalize("Lunch"), NameNormalizer.normalize("lunch"))
    }

    @Test
    fun normalizedOrNull_enforcesLengthByCodePoints() {
        // 8 个汉字合法，9 个超限
        assertEquals("一二三四五六七八", NameNormalizer.normalizedOrNull(" 一二三四五六七八 ", 8))
        assertNull(NameNormalizer.normalizedOrNull("一二三四五六七八九", 8))
        // 归一化后去空格再计长：原始 11 字符但归一化后 8 个汉字
        assertEquals("一二三四五六七八", NameNormalizer.normalizedOrNull("一 二 三 四 五 六 七 八", 8))
        // emoji 按码点计 1 个字符（surrogate pair 不拆半）
        assertEquals(1, NameNormalizer.normalizedLength("🍜"))
        assertNull(NameNormalizer.normalizedOrNull("   ", 8))
    }
}
