package com.iwip.qingci.feature.budget

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.R
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.dao.BudgetDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.BudgetCalculator
import com.iwip.qingci.domain.model.BudgetCategoryInfo
import com.iwip.qingci.domain.model.BudgetRecord
import com.iwip.qingci.domain.model.BudgetSummary
import com.iwip.qingci.domain.model.StatsCategoryAmount
import com.iwip.qingci.domain.usecase.DeleteBudgetResult
import com.iwip.qingci.domain.usecase.DeleteBudgetUseCase
import com.iwip.qingci.domain.usecase.SaveBudgetResult
import com.iwip.qingci.domain.usecase.SaveBudgetUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/** 预算页状态（方案 6.8）：当月总预算、分类预算、可添加分类与当月剩余天数。 */
data class BudgetUiState(
    val loading: Boolean = true,
    val month: YearMonth = DateUtil.currentMonth(),
    val today: Long = 0L,
    /** 当月剩余天数（含今日），用于「日均可用」 */
    val daysLeft: Int = 1,
    val summary: BudgetSummary = BudgetSummary.EMPTY,
)

/** 预算页一次性事件（Snackbar 提示与弹层关闭）。 */
sealed interface BudgetEvent {
    data object Saved : BudgetEvent
    data class SaveFailed(@StringRes val messageRes: Int) : BudgetEvent
    data object Deleted : BudgetEvent
    data class DeleteFailed(@StringRes val messageRes: Int) : BudgetEvent
}

/**
 * 预算页（方案 6.8）：单账本、当月。
 * - 已用 = 当月「支出 − 退款」（复用统计页的 observeStatsCategories 聚合，口径一致，排除软删除与转账）；
 * - 总预算取全部分类支出合计，分类预算取对应分类，两者独立不重复扣减；
 * - 总预算与分类预算各作用域最多一行（唯一索引），修改额度后 Room Flow 自动刷新。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BudgetViewModel @Inject constructor(
    private val ledgerRepository: CurrentLedgerRepository,
    budgetDao: BudgetDao,
    txnDao: TxnDao,
    categoryDao: CategoryDao,
    private val saveBudgetUseCase: SaveBudgetUseCase,
    private val deleteBudgetUseCase: DeleteBudgetUseCase,
) : ViewModel() {

    private val today: Long = DateUtil.today()
    private val currentMonth: YearMonth = DateUtil.currentMonthOf(today)
    private val monthRange = DateUtil.monthRange(currentMonth)
    private val daysLeft: Int =
        (currentMonth.lengthOfMonth() - LocalDate.ofEpochDay(today).dayOfMonth + 1).coerceAtLeast(1)

    private val initial = BudgetUiState(
        loading = true,
        month = currentMonth,
        today = today,
        daysLeft = daysLeft,
        summary = BudgetSummary.EMPTY,
    )

    val uiState: StateFlow<BudgetUiState> = ledgerRepository.observeCurrent()
        .flatMapLatest { ledger ->
            if (ledger == null) {
                flowOf(initial.copy(loading = false))
            } else {
                combine(
                    budgetDao.observeByLedger(ledger.id),
                    txnDao.observeStatsCategories(ledger.id, monthRange.first, monthRange.last),
                    categoryDao.observeAll(),
                ) { budgets, usage, categories ->
                    val summary = BudgetCalculator.compute(
                        budgets = budgets.map {
                            BudgetRecord(
                                id = it.id,
                                categoryId = it.categoryId,
                                amount = it.amount,
                                enabled = it.enabled,
                            )
                        },
                        usage = usage.map {
                            StatsCategoryAmount(
                                categoryId = it.categoryId,
                                expenseAmount = it.expenseAmount,
                                incomeAmount = it.incomeAmount,
                                expenseCount = it.expenseCount,
                                incomeCount = it.incomeCount,
                            )
                        },
                        categories = categories.map {
                            BudgetCategoryInfo(
                                id = it.id,
                                name = it.name,
                                icon = it.icon,
                                color = it.color,
                                type = it.type,
                                archived = it.archived,
                                sortOrder = it.sortOrder,
                            )
                        },
                    )
                    BudgetUiState(
                        loading = false,
                        month = currentMonth,
                        today = today,
                        daysLeft = daysLeft,
                        summary = summary,
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private val _events = MutableSharedFlow<BudgetEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    fun saveBudget(budgetId: Long?, categoryId: Long?, amountCents: Long) {
        viewModelScope.launch {
            when (val result = saveBudgetUseCase(budgetId, categoryId, amountCents, monthRange.first)) {
                is SaveBudgetResult.Saved -> _events.emit(BudgetEvent.Saved)
                is SaveBudgetResult.Invalid -> _events.emit(BudgetEvent.SaveFailed(result.error.messageRes()))
            }
        }
    }

    fun deleteBudget(budgetId: Long) {
        viewModelScope.launch {
            when (val result = deleteBudgetUseCase(budgetId)) {
                DeleteBudgetResult.Deleted -> _events.emit(BudgetEvent.Deleted)
                is DeleteBudgetResult.Invalid -> _events.emit(BudgetEvent.DeleteFailed(result.error.messageRes()))
            }
        }
    }

    private fun SaveBudgetResult.Error.messageRes(): Int = when (this) {
        SaveBudgetResult.Error.INVALID_AMOUNT -> R.string.budget_err_amount
        SaveBudgetResult.Error.CATEGORY_INVALID -> R.string.budget_err_category
        SaveBudgetResult.Error.NOT_FOUND -> R.string.budget_err_not_found
        SaveBudgetResult.Error.NO_LEDGER -> R.string.editor_error_no_ledger
        SaveBudgetResult.Error.FAILED -> R.string.budget_err_failed
    }

    private fun DeleteBudgetResult.Error.messageRes(): Int = when (this) {
        DeleteBudgetResult.Error.NOT_FOUND -> R.string.budget_err_not_found
        DeleteBudgetResult.Error.FAILED -> R.string.budget_err_failed
    }
}
