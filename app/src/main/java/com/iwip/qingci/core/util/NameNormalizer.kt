package com.iwip.qingci.core.util

/**
 * 名称归一化（方案 3.3 / 6.5）：保存与比较前统一「去首尾空格 + 全半角归一 + 去空白 + 大小写不敏感」。
 * 归一化结果直接入库，因此唯一索引即等价于业务重名校验。
 */
object NameNormalizer {

    /** 全角 ASCII（U+FF01..U+FF5E）转半角，全角空格转普通空格，去空白并转小写。 */
    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val half = when {
                ch == '\u3000' -> ' '
                ch in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
                else -> ch
            }
            if (!half.isWhitespace()) sb.append(half)
        }
        return sb.toString().lowercase()
    }

    /** 归一化后的字符数（按 Unicode 码点计，中文汉字与 emoji 均按 1 个字符）。 */
    fun normalizedLength(raw: String): Int {
        val normalized = normalize(raw)
        return normalized.codePointCount(0, normalized.length)
    }

    /** 归一化并校验长度；空名或超长返回 null。 */
    fun normalizedOrNull(raw: String, maxLength: Int): String? {
        val normalized = normalize(raw)
        if (normalized.isEmpty()) return null
        if (normalized.codePointCount(0, normalized.length) > maxLength) return null
        return normalized
    }
}
