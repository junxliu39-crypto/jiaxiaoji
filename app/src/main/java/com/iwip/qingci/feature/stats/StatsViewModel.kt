package com.iwip.qingci.feature.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.StatsCalculator
import com.iwip.qingci.domain.model.StatsCategoryAmount
import com.iwip.qingci.domain.model.StatsCategoryMeta
import com.iwip.qingci.domain.model.StatsDayAmount
import com.iwip.qingci.domain.model.StatsDimension
import com.iwip.qingci.domain.model.StatsMetric
import com.iwip.qingci.domain.model.StatsPeriod
import com.iwip.qingci.domain.model.StatsSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.YearMonth
import javax.inject.Inject

/** 统计页状态（方案 6.7）：月度 / 年度、支出 / 收入、期间位置与计算结果。 */
data class StatsUiState(
    val loading: Boolean = true,
    val period: StatsPeriod = StatsPeriod(StatsDimension.MONTH, DateUtil.currentMonth()),
    val metric: StatsMetric = StatsMetric.EXPENSE,
    /** 今天 epoch day（用于柱状图「今天」高亮与期间边界判断） */
    val today: Long = 0L,
    val isCurrentPeriod: Boolean = true,
    val canGoPrevious: Boolean = false,
    val canGoNext: Boolean = false,
    val summary: StatsSummary = StatsSummary.empty(StatsPeriod(StatsDimension.MONTH, DateUtil.currentMonth())),
)

/**
 * 统计页（方案 6.7）：单账本、月度与年度两个维度，按业务日期 occurred_on 归期；
 * 退款在支出口径下冲减、转账不计入收支；分类颜色与名称取分类表（含已归档分类）。
 * 所有聚合在 SQL 内完成，这里只做口径计算与期间切换。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(
    ledgerRepository: CurrentLedgerRepository,
    txnDao: TxnDao,
    categoryDao: CategoryDao,
) : ViewModel() {

    private val today: Long = DateUtil.today()
    private val currentMonth: YearMonth = DateUtil.currentMonthOf(today)
    private val period = MutableStateFlow(StatsPeriod(StatsDimension.MONTH, currentMonth))
    private val metric = MutableStateFlow(StatsMetric.EXPENSE)

    private val initial = StatsUiState(
        loading = true,
        period = StatsPeriod(StatsDimension.MONTH, currentMonth),
        metric = StatsMetric.EXPENSE,
        today = today,
        isCurrentPeriod = true,
        canGoPrevious = false,
        canGoNext = false,
        summary = StatsSummary.empty(StatsPeriod(StatsDimension.MONTH, currentMonth)),
    )

    val uiState: StateFlow<StatsUiState> = combine(period, metric) { p, m -> p to m }
        .flatMapLatest { (p, m) ->
            val range = p.range()
            ledgerRepository.observeCurrent().flatMapLatest { ledger ->
                if (ledger == null) {
                    flowOf(emptyState(p, m))
                } else {
                    combine(
                        txnDao.observeStatsDaily(ledger.id, range.first, range.last),
                        txnDao.observeStatsCategories(ledger.id, range.first, range.last),
                        categoryDao.observeAll(),
                    ) { daily, categoryRows, categories ->
                        val meta = categories.associate { c ->
                            c.id to StatsCategoryMeta(id = c.id, name = c.name, icon = c.icon, color = c.color)
                        }
                        val summary = StatsCalculator.compute(
                            period = p,
                            metric = m,
                            days = daily.map {
                                StatsDayAmount(
                                    epochDay = it.epochDay,
                                    expenseAmount = it.expenseAmount,
                                    incomeAmount = it.incomeAmount,
                                    expenseCount = it.expenseCount,
                                    incomeCount = it.incomeCount,
                                )
                            },
                            categoryAmounts = categoryRows.map {
                                StatsCategoryAmount(
                                    categoryId = it.categoryId,
                                    expenseAmount = it.expenseAmount,
                                    incomeAmount = it.incomeAmount,
                                    expenseCount = it.expenseCount,
                                    incomeCount = it.incomeCount,
                                )
                            },
                            categories = meta,
                        )
                        StatsUiState(
                            loading = false,
                            period = p,
                            metric = m,
                            today = today,
                            isCurrentPeriod = p.isCurrent(currentMonth),
                            canGoPrevious = p.canGoPrevious(),
                            canGoNext = p.canGoNext(currentMonth),
                            summary = summary,
                        )
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private fun emptyState(p: StatsPeriod, m: StatsMetric): StatsUiState = StatsUiState(
        loading = false,
        period = p,
        metric = m,
        today = today,
        isCurrentPeriod = p.isCurrent(currentMonth),
        canGoPrevious = p.canGoPrevious(),
        canGoNext = p.canGoNext(currentMonth),
        summary = StatsSummary.empty(p),
    )

    fun setMetric(target: StatsMetric) {
        metric.value = target
    }

    fun setDimension(target: StatsDimension) {
        period.update { p -> if (p.dimension == target) p else p.withDimension(target) }
    }

    fun previousPeriod() {
        period.update { it.previous() }
    }

    fun nextPeriod() {
        period.update { it.next(currentMonth) }
    }
}
