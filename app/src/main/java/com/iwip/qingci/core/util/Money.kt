package com.iwip.qingci.core.util

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 金额工具：数据库与业务一律以「分」为单位的 Long，输入解析与展示用 BigDecimal，
 * 禁止 Double/Float（方案 3.2）。v1 固定人民币、2 位小数。
 */
object Money {
    /** 单笔金额上限：¥99,999,999.99 */
    const val MAX_CENTS: Long = 9_999_999_999L

    /** 单笔金额下限：¥0.01 */
    const val MIN_CENTS: Long = 1L

    private val INPUT_PATTERN = Regex("^\\d{1,9}(\\.\\d{1,2})?$")
    private val SIGNED_INPUT_PATTERN = Regex("^-?\\d{1,9}(\\.\\d{1,2})?$")

    fun isValidAmount(cents: Long): Boolean = cents in MIN_CENTS..MAX_CENTS

    /** 1234550 -> "¥12,345.50"；负数 -> "-¥5.00"。 */
    fun format(cents: Long, withSymbol: Boolean = true): String {
        val negative = cents < 0
        val abs = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else if (negative) -cents else cents
        val integerPart = abs / 100
        val fractionPart = abs % 100
        val grouped = integerPart.toString()
            .reversed()
            .chunked(3)
            .joinToString(",")
            .reversed()
        return buildString {
            if (negative) append('-')
            if (withSymbol) append('¥')
            append(grouped)
            append('.')
            append(fractionPart.toString().padStart(2, '0'))
        }
    }

    /** 1234550 -> "12345.50"（无符号、无分组，用于 CSV / 备份）。 */
    fun toPlainString(cents: Long): String {
        val negative = cents < 0
        val abs = if (negative) -cents else cents
        return buildString {
            if (negative) append('-')
            append(abs / 100)
            append('.')
            append((abs % 100).toString().padStart(2, '0'))
        }
    }

    /**
     * 解析用户输入的金额文本（最多 9 位整数、最多 2 位小数、非负）。
     * 仅校验格式；范围是否在可记账区间请再用 [isValidAmount] 判断。
     */
    fun parseToCents(input: String): Long? {
        val text = input.trim()
        if (!INPUT_PATTERN.matches(text)) return null
        return BigDecimal(text).movePointRight(2).longValueExact()
    }

    /**
     * 解析可带负号的金额文本（最多 9 位整数、最多 2 位小数），用于账户期初余额：
     * 信用卡 / 应付欠款填负数表示。格式非法返回 null。
     */
    fun parseSignedToCents(input: String): Long? {
        val text = input.trim()
        if (!SIGNED_INPUT_PATTERN.matches(text)) return null
        return BigDecimal(text).movePointRight(2).longValueExact()
    }

    /** 以元为单位的 BigDecimal（可能来自计算器结果）-> 分，HALF_UP 四舍五入。 */
    fun yuanToCents(yuan: BigDecimal): Long =
        yuan.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
}
