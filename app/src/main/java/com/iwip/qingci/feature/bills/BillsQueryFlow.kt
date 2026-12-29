package com.iwip.qingci.feature.bills

import com.iwip.qingci.domain.model.BillsFilter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.withIndex

/** 搜索关键词防抖时长（毫秒）：输入停顿超过该时长才触发一次查询。 */
const val KEYWORD_DEBOUNCE_MILLIS: Long = 300L

/**
 * 把界面筛选条件转换为实际查询条件（方案 6.2 / 6.11）：
 * - 关键词去首尾空白后防抖 [debounceMillis]，连续输入只在停顿后查询一次；纯空白视为未输入；
 *   清空关键词（或退化为纯空白）立即生效，无需等待防抖；
 * - 类型 / 分类 / 账户 / 日期区间 / 金额区间等高级条件立即生效；
 * - 防抖等待期间高级条件变化，不会把尚未生效的关键词带进查询；
 * - 首次订阅立即发射当前条件（不延迟，便于页面重建 / 重新订阅后马上恢复结果）；
 * - 完全相同的查询条件只发射一次，避免重复查询。
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<BillsFilter>.debouncedQueryFilters(
    debounceMillis: Long = KEYWORD_DEBOUNCE_MILLIS,
): Flow<BillsFilter> {
    val advanced = map { it.copy(keyword = "") }.distinctUntilChanged()
    val keyword = map { it.trimmedKeyword }
        .distinctUntilChanged()
        .withIndex()
        .transformLatest { (index, value) ->
            // 首次发射立即生效；后续的非空关键词等待输入停顿后再生效
            if (index > 0 && value.isNotEmpty() && debounceMillis > 0L) delay(debounceMillis)
            emit(value)
        }
    return combine(advanced, keyword) { base, kw -> base.copy(keyword = kw) }
        .distinctUntilChanged()
}
