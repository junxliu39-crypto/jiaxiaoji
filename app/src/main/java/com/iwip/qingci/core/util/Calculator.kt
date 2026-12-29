package com.iwip.qingci.core.util

import java.math.BigDecimal
import java.math.RoundingMode

/** 记一笔页计算器按键。 */
enum class CalculatorKey(val token: String) {
    D0("0"), D1("1"), D2("2"), D3("3"), D4("4"),
    D5("5"), D6("6"), D7("7"), D8("8"), D9("9"),
    DOT("."), PLUS("+"), MINUS("-"),
    EQUALS("="), BACKSPACE("⌫"), CLEAR("C"),
    ;

    val isDigit: Boolean get() = token.length == 1 && token[0] in '0'..'9'
    val isOperator: Boolean get() = this == PLUS || this == MINUS
}

/**
 * 金额计算器规则（docs/设计方案.md 3.3）：
 * - 只支持 + / -，从左到右顺序求值，不做优先级；
 * - 不允许连续运算符（新运算符替换前一个）；首个字符不接受运算符；
 * - 每个操作数整数最多 9 位、小数最多 2 位；"." 只能出现一次；
 * - 求值结果保留 2 位小数（HALF_UP）；结果是否可保存由 [Money.isValidAmount] 决定。
 */
object Calculator {
    private const val MAX_INT_DIGITS = 9
    private const val MAX_DECIMALS = 2
    private val OPERAND_PATTERN = Regex("^\\d{1,9}(\\.\\d{1,2})?$")

    /** 按键 -> 新的表达式文本。 */
    fun press(expression: String, key: CalculatorKey): String = when {
        key == CalculatorKey.CLEAR -> ""
        key == CalculatorKey.BACKSPACE -> expression.dropLast(1)
        key == CalculatorKey.EQUALS -> evaluate(expression)?.let(::toExpressionText) ?: expression
        key.isOperator -> pressOperator(expression, key.token[0])
        key == CalculatorKey.DOT -> pressDot(expression)
        key.isDigit -> pressDigit(expression, key.token[0])
        else -> expression
    }

    /**
     * 从左到右求值，返回「分」。
     * 表达式为空、以运算符结尾、包含连续运算符或非法操作数时返回 null。
     * 结果可能 <= 0 或超上限，需调用方用 [Money.isValidAmount] 判断能否保存。
     */
    fun evaluate(expression: String): Long? {
        var text = expression
        if (text.isEmpty()) return null
        if (text.last().isOperatorChar()) return null
        if (text.last() == '.') text = text.dropLast(1) // "12." 视为 12
        if (text.isEmpty()) return null

        val operands = mutableListOf<BigDecimal>()
        val operators = mutableListOf<Char>()
        val buffer = StringBuilder()
        for (c in text) {
            when {
                c == '+' || c == '-' -> {
                    if (buffer.isEmpty()) return null
                    val raw = buffer.toString()
                    if (!OPERAND_PATTERN.matches(raw)) return null
                    operands += BigDecimal(raw)
                    operators += c
                    buffer.clear()
                }
                c.isDigit() || c == '.' -> buffer.append(c)
                else -> return null
            }
        }
        if (buffer.isEmpty()) return null
        val tail = buffer.toString()
        if (!OPERAND_PATTERN.matches(tail)) return null
        operands += BigDecimal(tail)

        var acc = operands[0]
        for (i in operators.indices) {
            acc = if (operators[i] == '+') acc + operands[i + 1] else acc - operands[i + 1]
        }
        return acc.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
    }

    /** 分 -> 可继续运算的表达式文本（去掉多余的 0）：1550 -> "15.5"，1200 -> "12"。 */
    fun toExpressionText(cents: Long): String {
        val stripped = BigDecimal.valueOf(cents, 2).stripTrailingZeros()
        return if (stripped.scale() < 0) stripped.setScale(0).toPlainString() else stripped.toPlainString()
    }

    private fun pressOperator(expr: String, op: Char): String = when {
        expr.isEmpty() -> expr
        expr.last().isOperatorChar() -> expr.dropLast(1) + op
        expr.last() == '.' -> expr.dropLast(1) + op
        else -> expr + op
    }

    private fun pressDot(expr: String): String {
        val operand = expr.substringAfterLastOperator()
        return when {
            operand.contains('.') -> expr
            operand.isEmpty() -> if (expr.isEmpty()) "0." else expr + "0."
            else -> expr + "."
        }
    }

    private fun pressDigit(expr: String, digit: Char): String {
        val operand = expr.substringAfterLastOperator()
        return if (operand.contains('.')) {
            val decimals = operand.substringAfter('.')
            if (decimals.length >= MAX_DECIMALS) expr else expr + digit
        } else {
            when {
                operand == "0" -> if (digit == '0') expr else expr.dropLast(1) + digit
                operand.length >= MAX_INT_DIGITS -> expr
                else -> expr + digit
            }
        }
    }

    private fun String.substringAfterLastOperator(): String {
        val idx = indexOfLast { it.isOperatorChar() }
        return if (idx < 0) this else substring(idx + 1)
    }

    private fun Char.isOperatorChar(): Boolean = this == '+' || this == '-'
}
