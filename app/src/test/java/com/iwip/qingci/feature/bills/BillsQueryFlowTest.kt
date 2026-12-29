package com.iwip.qingci.feature.bills

import com.iwip.qingci.domain.model.BillsFilter
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 搜索关键词防抖（[debouncedQueryFilters]）：连续输入只查询一次，清空 / 高级条件立即生效，
 * 首次订阅立即发射当前条件。用协程测试调度器的虚拟时间验证，不依赖 Android。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BillsQueryFlowTest {

    private fun TestScope.collectFilters(
        source: MutableStateFlow<BillsFilter>,
        into: MutableList<BillsFilter>,
    ) {
        backgroundScope.launch {
            source.debouncedQueryFilters().collect { into += it }
        }
    }

    @Test
    fun continuousTyping_queriesOnceAfterPause() = runTest {
        val source = MutableStateFlow(BillsFilter())
        val emitted = mutableListOf<BillsFilter>()
        collectFilters(source, emitted)
        runCurrent()
        assertEquals(listOf(""), emitted.map { it.trimmedKeyword })

        source.value = BillsFilter(keyword = "午")
        advanceTimeBy(100L)
        runCurrent()
        // 停顿未到：第一次输入被后续输入取代，不产生查询
        source.value = BillsFilter(keyword = "午饭")
        // 尾部空白去除后关键词未变：不计为新输入、也不重新计时
        advanceTimeBy(100L)
        runCurrent()
        source.value = BillsFilter(keyword = "午饭 ")
        // 此时 t=200，距「午饭」输入（t=100）已过 100ms：再等 199ms 仍未满停顿
        advanceTimeBy(KEYWORD_DEBOUNCE_MILLIS - 101L)
        runCurrent()
        assertEquals(listOf(""), emitted.map { it.trimmedKeyword })

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(listOf("", "午饭"), emitted.map { it.trimmedKeyword })
    }

    @Test
    fun clearingOrBlankKeyword_appliesImmediately() = runTest {
        val source = MutableStateFlow(BillsFilter())
        val emitted = mutableListOf<BillsFilter>()
        collectFilters(source, emitted)
        runCurrent()

        source.value = BillsFilter(keyword = "午饭")
        advanceTimeBy(KEYWORD_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals(listOf("", "午饭"), emitted.map { it.trimmedKeyword })

        // 退化为纯空白：立即视为未输入关键词，无需等待防抖
        source.value = BillsFilter(keyword = "   ")
        runCurrent()
        assertEquals(listOf("", "午饭", ""), emitted.map { it.trimmedKeyword })

        source.value = BillsFilter(keyword = "晚饭")
        advanceTimeBy(KEYWORD_DEBOUNCE_MILLIS)
        runCurrent()
        // 清空：立即去掉关键词
        source.value = BillsFilter(keyword = "")
        runCurrent()
        assertEquals(listOf("", "午饭", "", "晚饭", ""), emitted.map { it.trimmedKeyword })
    }

    @Test
    fun advancedFilter_appliesImmediatelyWithoutPendingKeyword() = runTest {
        val source = MutableStateFlow(BillsFilter())
        val emitted = mutableListOf<BillsFilter>()
        collectFilters(source, emitted)
        runCurrent()

        source.value = BillsFilter(keyword = "午")
        advanceTimeBy(100L)
        runCurrent()

        // 关键词尚在防抖等待中：高级条件立即生效，且不会把未生效的关键词带进查询
        source.value = BillsFilter(keyword = "午", type = TxnType.EXPENSE)
        runCurrent()
        assertEquals(2, emitted.size)
        assertEquals(BillsFilter(type = TxnType.EXPENSE), emitted.last())

        // 原防抖计时继续：到期后补上关键词，高级条件保持
        advanceTimeBy(KEYWORD_DEBOUNCE_MILLIS - 100L)
        runCurrent()
        assertEquals(3, emitted.size)
        assertEquals(BillsFilter(keyword = "午", type = TxnType.EXPENSE), emitted.last())
    }

    @Test
    fun initialSubscription_emitsCurrentFilterImmediately() = runTest {
        // 模拟页面重建 / 重新订阅：当前已有生效的关键词与高级条件，不应先发空条件或等待防抖
        val source = MutableStateFlow(BillsFilter(keyword = " 午饭 ", type = TxnType.INCOME))
        val emitted = mutableListOf<BillsFilter>()
        collectFilters(source, emitted)
        runCurrent()
        assertEquals(listOf(BillsFilter(keyword = "午饭", type = TxnType.INCOME)), emitted)
    }

    @Test
    fun sameQuery_doesNotRepeatEmission() = runTest {
        val source = MutableStateFlow(BillsFilter(keyword = "午饭", type = TxnType.EXPENSE))
        val emitted = mutableListOf<BillsFilter>()
        collectFilters(source, emitted)
        runCurrent()
        assertEquals(1, emitted.size)

        // 仅空白变化 / 无关字段写法变化导致查询条件相同：不重复查询
        source.value = BillsFilter(keyword = "午饭  ", type = TxnType.EXPENSE)
        advanceTimeBy(KEYWORD_DEBOUNCE_MILLIS * 2)
        runCurrent()
        assertEquals(1, emitted.size)
    }
}
