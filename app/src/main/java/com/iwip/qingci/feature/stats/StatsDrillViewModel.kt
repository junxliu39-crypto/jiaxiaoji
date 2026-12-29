package com.iwip.qingci.feature.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.db.dao.TxnWithRefs
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.BillDayGroup
import com.iwip.qingci.domain.model.BillGrouper
import com.iwip.qingci.domain.model.BillItem
import com.iwip.qingci.domain.model.StatsMetric
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 统计下钻页状态：指定区间 / 口径 / 分类下的流水列表，按日分组。 */
data class StatsDrillUiState(
    val loading: Boolean = true,
    val title: String = "",
    val metric: StatsMetric = StatsMetric.EXPENSE,
    /** 当前口径合计（支出已扣退款 / 仅收入） */
    val total: Long = 0L,
    val count: Int = 0,
    val groups: List<BillDayGroup> = emptyList(),
) {
    val hasData: Boolean get() = count > 0
}

/**
 * 统计下钻（方案 6.7「点击某日 / 某月 / 某分类下钻」）：
 * 路由参数 [AppRouteArgs] 由统计页构造，区间按业务日期闭区间过滤；
 * 流水只读，点击行进入记一笔编辑页，返回后 Room Flow 自动刷新。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsDrillViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    ledgerRepository: CurrentLedgerRepository,
    txnDao: TxnDao,
) : ViewModel() {

    private val startDay: Long = savedStateHandle.get<Long>(ARG_START_DAY) ?: 0L
    private val endDay: Long = savedStateHandle.get<Long>(ARG_END_DAY) ?: 0L
    private val metric: StatsMetric = StatsMetric.fromKey(savedStateHandle.get<String>(ARG_METRIC))
    private val categoryId: Long? = savedStateHandle.get<Long>(ARG_CATEGORY_ID)?.takeIf { it > 0 }
    private val title: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty()

    val uiState: StateFlow<StatsDrillUiState> = ledgerRepository.observeCurrent()
        .flatMapLatest { ledger ->
            if (ledger == null) {
                flowOf(StatsDrillUiState(loading = false, title = title, metric = metric))
            } else {
                txnDao.observeStatsDrill(ledger.id, startDay, endDay, metric.key, categoryId)
                    .map { rows ->
                        val items = rows.map { it.toBillItem() }
                        val groups = BillGrouper.group(items)
                        val total = when (metric) {
                            StatsMetric.EXPENSE -> groups.sumOf { it.expenseTotal }
                            StatsMetric.INCOME -> groups.sumOf { it.incomeTotal }
                        }
                        StatsDrillUiState(
                            loading = false,
                            title = title,
                            metric = metric,
                            total = total,
                            count = items.size,
                            groups = groups,
                        )
                    }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            StatsDrillUiState(loading = true, title = title, metric = metric),
        )

    private fun TxnWithRefs.toBillItem(): BillItem = BillItem(
        id = txn.id,
        type = txn.type,
        amount = txn.amount,
        categoryName = categoryName,
        categoryIcon = categoryIcon,
        categoryColor = categoryColor,
        accountName = accountName,
        toAccountName = toAccountName,
        occurredOn = txn.occurredOn,
        occurredTime = txn.occurredTime,
        note = txn.note,
    )

    /** 与 AppRoute.StatsDrill 的属性名保持一致（类型安全路由参数键）。 */
    object AppRouteArgs {
        const val START_DAY = "startDay"
        const val END_DAY = "endDay"
        const val METRIC = "metricKey"
        const val CATEGORY_ID = "categoryId"
        const val TITLE = "title"
    }

    companion object {
        private const val ARG_START_DAY = AppRouteArgs.START_DAY
        private const val ARG_END_DAY = AppRouteArgs.END_DAY
        private const val ARG_METRIC = AppRouteArgs.METRIC
        private const val ARG_CATEGORY_ID = AppRouteArgs.CATEGORY_ID
        private const val ARG_TITLE = AppRouteArgs.TITLE
    }
}
