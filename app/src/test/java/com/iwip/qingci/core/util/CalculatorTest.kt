package com.iwip.qingci.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {

    private fun keyOf(token: String): CalculatorKey = when (token) {
        "." -> CalculatorKey.DOT
        "+" -> CalculatorKey.PLUS
        "-" -> CalculatorKey.MINUS
        "=" -> CalculatorKey.EQUALS
        "<" -> CalculatorKey.BACKSPACE
        "C" -> CalculatorKey.CLEAR
        else -> CalculatorKey.entries.first { it.isDigit && it.token == token }
    }

    private fun pressAll(start: String = "", vararg tokens: String): String =
        tokens.fold(start) { expr, token -> Calculator.press(expr, keyOf(token)) }

    // ---------- 求值规则 ----------

    @Test
    fun evaluate_addsLeftToRight() {
        assertEquals(1550L, Calculator.evaluate("12.5+3"))
        // 从左到右：1 - 2 + 10 = 9（不存在运算符优先级问题，因为只有加减）
        assertEquals(900L, Calculator.evaluate("1-2+10"))
        assertEquals(2000L, Calculator.evaluate("10-20+30"))
    }

    @Test
    fun evaluate_roundsHalfUpToCents() {
        assertEquals(30L, Calculator.evaluate("0.1+0.2"))
        assertEquals(2000L, Calculator.evaluate("19.99+0.01"))
        assertEquals(2950L, Calculator.evaluate("30-0.5"))
    }

    @Test
    fun evaluate_treatsTrailingDotAsWholeNumber() {
        assertEquals(1200L, Calculator.evaluate("12."))
        assertEquals(1250L, Calculator.evaluate("12.5"))
    }

    @Test
    fun evaluate_returnsNullForEmptyOrIncompleteExpression() {
        assertNull(Calculator.evaluate(""))
        assertNull(Calculator.evaluate("12+"))
        assertNull(Calculator.evaluate("5-"))
        assertNull(Calculator.evaluate("+"))
        assertNull(Calculator.evaluate("."))
        assertNull(Calculator.evaluate("1++2"))
        assertNull(Calculator.evaluate("1.2.3"))
        assertNull(Calculator.evaluate("12+abc"))
    }

    @Test
    fun evaluate_mayReturnZeroOrNegative_forCallerToReject() {
        assertEquals(0L, Calculator.evaluate("5-5"))
        assertEquals(-500L, Calculator.evaluate("5-10"))
        assertEquals(false, Money.isValidAmount(0L))
        assertEquals(false, Money.isValidAmount(-500L))
    }

    @Test
    fun evaluate_amountBoundaries() {
        assertEquals(Money.MAX_CENTS, Calculator.evaluate("99999999.99"))
        assertEquals(true, Money.isValidAmount(Money.MAX_CENTS))

        // 上限 + 1 分：仍可求值，但超出可保存范围
        val over = Calculator.evaluate("99999999.99+0.01")
        assertEquals(10_000_000_000L, over)
        assertEquals(false, Money.isValidAmount(over!!))
    }

    // ---------- 按键输入规则 ----------

    @Test
    fun press_ignoresLeadingOperator() {
        assertEquals("", Calculator.press("", CalculatorKey.PLUS))
        assertEquals("", Calculator.press("", CalculatorKey.MINUS))
    }

    @Test
    fun press_replacesConsecutiveOperator() {
        val expr = pressAll("", "1", "2", "+", "-", "3")
        assertEquals("12-3", expr)
        assertEquals(900L, Calculator.evaluate(expr))
    }

    @Test
    fun press_dropsTrailingDotBeforeOperator() {
        assertEquals("12+", pressAll("", "1", "2", ".", "+"))
    }

    @Test
    fun press_dotRules() {
        // 以点开头自动补 0
        assertEquals("0.5", pressAll("", ".", "5"))
        assertEquals(50L, Calculator.evaluate("0.5"))

        // 点只能出现一次，小数最多 2 位
        assertEquals("12.34", pressAll("", "1", "2", ".", ".", "3", "4", "5"))
        assertEquals("12.", pressAll("", "1", "2", ".", "."))

        // 运算符后直接点：补 0.
        assertEquals("12+0.", pressAll("", "1", "2", "+", "."))
    }

    @Test
    fun press_integerDigitsLimitedToNine() {
        assertEquals("123456789", pressAll("", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0"))
        // 每个操作数独立计数
        assertEquals("123456789+12", pressAll("", "1", "2", "3", "4", "5", "6", "7", "8", "9", "+", "1", "2"))
    }

    @Test
    fun press_leadingZeroReplacedByNextDigit() {
        assertEquals("5", pressAll("", "0", "5"))
        assertEquals("0", pressAll("", "0", "0"))
        assertEquals("0.05", pressAll("", "0", ".", "0", "5"))
        assertEquals("5-7", pressAll("", "5", "-", "0", "0", "7"))
    }

    @Test
    fun press_equalsShowsTrimmedResult_andCanContinue() {
        assertEquals("15.5", pressAll("", "1", "2", ".", "5", "+", "3", "="))
        assertEquals("12", pressAll("", "6", "+", "6", "="))
        assertEquals("15.5+2", pressAll("", "1", "2", ".", "5", "+", "3", "=", "+", "2"))
        assertEquals(1750L, Calculator.evaluate("15.5+2"))
    }

    @Test
    fun press_equalsKeepsExpressionWhenIncomplete() {
        assertEquals("12+", pressAll("", "1", "2", "+", "="))
        assertEquals("", pressAll("", "="))
    }

    @Test
    fun press_backspaceAndClear() {
        assertEquals("12", pressAll("", "1", "2", "3", "<"))
        assertEquals("", pressAll("", "1", "2", "<", "<"))
        assertEquals("", pressAll("", "1", "2", "+", "3", "C"))
    }

    @Test
    fun toExpressionText_trimsTrailingZeros() {
        assertEquals("15.5", Calculator.toExpressionText(1550))
        assertEquals("12", Calculator.toExpressionText(1200))
        assertEquals("0.05", Calculator.toExpressionText(5))
        assertEquals("0", Calculator.toExpressionText(0))
        assertEquals("-5", Calculator.toExpressionText(-500))
        assertEquals("1500", Calculator.toExpressionText(150000))
    }
}
