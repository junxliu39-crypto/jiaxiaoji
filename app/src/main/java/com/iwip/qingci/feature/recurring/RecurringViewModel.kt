package com.iwip.qingci.feature.recurring

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.R
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.RecurringRuleDao
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.AccountVisuals
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.DeleteRecurringRuleResult
import com.iwip.qingci.domain.usecase.DeleteRecurringRuleUseCase
import com.iwip.qingci.domain.usecase.RecurringRuleDraft
import com.iwip.qingci.domain.usecase.RecurringRuleError
import com.iwip.qingci.domain.usecase.SaveRecurringResult
import com.iwip.qingci.domain.usecase.SaveRecurringRuleUseCase
import com.iwip.qingci.domain.usecase.SetRecurringEnabledResult
import com.iwip.qingci.domain.usecase.SetRecurringEnabledUseCase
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
import javax.inject.Inject

/** 周期规则表单可选分类（未归档）。 */
data class RecurringCategoryOption(
    val id: Long,
    val name: String,
    val icon: String,
    val color: String,
    val type: CategoryType,
)

/** 周期规则表单可选账户（当前账本未归档）。 */
data class RecurringAccountOption(
    val id: Long,
    val name: String,
    val icon: String,
    val color: String,
)

/** 周期规则列表行：规则 + 展示所需的分类 / 账户名称与引用有效性。 */
data class RecurringRuleRow(
    val rule: RecurringRuleEntity,
    val categoryName: String?,
    val categoryIcon: String?,
    val categoryColor: String?,
    val accountName: String?,
    val toAccountName: String?,
    /** 引用的账户 / 转入账户 / 分类已归档或缺失：规则无法运行（启动补记会自动停用） */
    val refBroken: Boolean,
) {
    /** 已过结束日期：不再生成新流水（方案 6.9 的 end_on 终止） */
    val ended: Boolean get() = rule.endOn != null && rule.nextRunOn > rule.endOn
}

/** 周期记账页状态（当前账本的规则 + 表单可选项）。 */
data class RecurringUiState(
    val loading: Boolean = true,
    val ledgerName: String = "",
    val today: Long = DateUtil.today(),
    val rows: List<RecurringRuleRow> = emptyList(),
    val categories: List<RecurringCategoryOption> = emptyList(),
    val accounts: List<RecurringAccountOption> = emptyList(),
)

/** 周期记账页一次性事件（Snackbar 提示与弹层关闭）。 */
sealed interface RecurringEvent {
    data class Saved(val created: Boolean, val generated: Int) : RecurringEvent
    data class SaveFailed(@StringRes val messageRes: Int) : RecurringEvent
    data class Toggled(val enabled: Boolean, val generated: Int) : RecurringEvent
    data class ToggleFailed(@StringRes val messageRes: Int) : RecurringEvent
    data class Deleted(val keptTxnCount: Int) : RecurringEvent
    data class DeleteFailed(@StringRes val messageRes: Int) : RecurringEvent
}

/**
 * 周期记账页（方案 6.9）：当前账本的周期规则列表、新建 / 编辑、暂停 / 恢复（两种恢复方式）、删除。
 * 生成与补记由启动补记 / WorkManager 兜底 / 保存与恢复时立即补记完成，页面只负责规则管理。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecurringViewModel @Inject constructor(
    private val ledgerRepository: CurrentLedgerRepository,
    recurringRuleDao: RecurringRuleDao,
    categoryDao: CategoryDao,
    accountDao: AccountDao,
    private val saveRecurringRuleUseCase: SaveRecurringRuleUseCase,
    private val setRecurringEnabledUseCase: SetRecurringEnabledUseCase,
    private val deleteRecurringRuleUseCase: DeleteRecurringRuleUseCase,
) : ViewModel() {

    private val today: Long = DateUtil.today()

    val uiState: StateFlow<RecurringUiState> = ledgerRepository.observeCurrent()
        .flatMapLatest { ledger ->
            if (ledger == null) {
                flowOf(RecurringUiState(loading = false, today = today))
            } else {
                combine(
                    recurringRuleDao.observeByLedger(ledger.id),
                    categoryDao.observeAll(),
                    accountDao.observeAllWithBalance(ledger.id),
                ) { rules, categories, accounts ->
                    val categoryMap = categories.associateBy { it.id }
                    val accountMap = accounts.associateBy { it.account.id }
                    val rows = rules.map { rule ->
                        val category = rule.categoryId?.let { categoryMap[it] }
                        val account = accountMap[rule.accountId]?.account
                        val toAccount = rule.toAccountId?.let { accountMap[it]?.account }
                        val isTransfer = rule.type == TxnType.TRANSFER
                        val accountBroken = account == null || account.archived || account.ledgerId != ledger.id
                        val toAccountBroken = isTransfer && (
                            toAccount == null || toAccount.archived ||
                                toAccount.ledgerId != ledger.id || toAccount.id == account?.id
                            )
                        val expectedType = if (rule.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                        val categoryBroken = !isTransfer && (
                            category == null || category.archived || category.type != expectedType
                            )
                        RecurringRuleRow(
                            rule = rule,
                            categoryName = category?.name,
                            categoryIcon = category?.icon,
                            categoryColor = category?.color,
                            accountName = account?.name,
                            toAccountName = toAccount?.name?.takeIf { isTransfer },
                            refBroken = accountBroken || toAccountBroken || categoryBroken,
                        )
                    }
                    RecurringUiState(
                        loading = false,
                        ledgerName = ledger.name,
                        today = today,
                        rows = rows,
                        categories = categories
                            .filter { !it.archived }
                            .sortedWith(compareBy({ it.type.ordinal }, { it.sortOrder }, { it.id }))
                            .map {
                                RecurringCategoryOption(
                                    id = it.id,
                                    name = it.name,
                                    icon = it.icon,
                                    color = it.color ?: "#2E7D6B",
                                    type = it.type,
                                )
                            },
                        accounts = accounts
                            .map { it.account }
                            .filter { !it.archived }
                            .sortedWith(compareBy({ it.sortOrder }, { it.id }))
                            .map {
                                val visual = AccountVisuals.of(it.type)
                                RecurringAccountOption(
                                    id = it.id,
                                    name = it.name,
                                    icon = it.icon?.takeIf { icon -> icon.isNotBlank() } ?: visual.icon,
                                    color = it.color?.takeIf { color -> color.isNotBlank() } ?: visual.color,
                                )
                            },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecurringUiState(today = today))

    private val _events = MutableSharedFlow<RecurringEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    /** 新建 / 编辑周期规则；到期或补记历史时保存后立即补记，[RecurringEvent.Saved.generated] 为补记笔数。 */
    fun saveRule(ruleId: Long?, draft: RecurringRuleDraft) {
        viewModelScope.launch {
            when (val result = saveRecurringRuleUseCase(ruleId, draft, DateUtil.today())) {
                is SaveRecurringResult.Saved -> _events.emit(
                    RecurringEvent.Saved(created = result.created, generated = result.generated),
                )
                is SaveRecurringResult.Invalid -> _events.emit(
                    RecurringEvent.SaveFailed(result.error.messageRes()),
                )
            }
        }
    }

    /** 暂停 / 恢复规则；[restartFromToday] 仅恢复时生效（false = 从上次继续并补暂停期间）。 */
    fun setEnabled(row: RecurringRuleRow, enabled: Boolean, restartFromToday: Boolean = false) {
        viewModelScope.launch {
            when (val result = setRecurringEnabledUseCase(row.rule.id, enabled, restartFromToday, DateUtil.today())) {
                is SetRecurringEnabledResult.Updated -> _events.emit(
                    RecurringEvent.Toggled(enabled = result.enabled, generated = result.generated),
                )
                is SetRecurringEnabledResult.Invalid -> _events.emit(
                    RecurringEvent.ToggleFailed(result.error.messageRes()),
                )
            }
        }
    }

    fun deleteRule(row: RecurringRuleRow) {
        viewModelScope.launch {
            when (val result = deleteRecurringRuleUseCase(row.rule.id)) {
                is DeleteRecurringRuleResult.Deleted -> _events.emit(
                    RecurringEvent.Deleted(result.keptTxnCount),
                )
                is DeleteRecurringRuleResult.Invalid -> _events.emit(
                    RecurringEvent.DeleteFailed(result.error.messageRes()),
                )
            }
        }
    }

    private fun RecurringRuleError.messageRes(): Int = when (this) {
        RecurringRuleError.UNSUPPORTED_TYPE -> R.string.recurring_err_frequency
        RecurringRuleError.AMOUNT -> R.string.recurring_err_amount
        RecurringRuleError.CATEGORY_REQUIRED -> R.string.recurring_err_category
        RecurringRuleError.CATEGORY_TYPE_MISMATCH -> R.string.recurring_err_category
        RecurringRuleError.ACCOUNT_REQUIRED -> R.string.recurring_err_account
        RecurringRuleError.TRANSFER_SAME_ACCOUNT -> R.string.recurring_err_to_account
        RecurringRuleError.NOTE_TOO_LONG -> R.string.recurring_err_note
        RecurringRuleError.INVALID_FREQUENCY -> R.string.recurring_err_frequency
        RecurringRuleError.INVALID_DATE -> R.string.recurring_err_date
        RecurringRuleError.ACCOUNT_INVALID -> R.string.recurring_err_account_invalid
        RecurringRuleError.CATEGORY_INVALID -> R.string.recurring_err_category_invalid
        RecurringRuleError.NO_LEDGER -> R.string.recurring_err_no_ledger
        RecurringRuleError.NOT_FOUND -> R.string.recurring_err_not_found
        RecurringRuleError.FAILED -> R.string.recurring_err_failed
    }

    private fun SetRecurringEnabledResult.Error.messageRes(): Int = when (this) {
        SetRecurringEnabledResult.Error.NOT_FOUND -> R.string.recurring_err_not_found
        SetRecurringEnabledResult.Error.NO_LEDGER -> R.string.recurring_err_no_ledger
        SetRecurringEnabledResult.Error.ACCOUNT_INVALID -> R.string.recurring_err_account_invalid
        SetRecurringEnabledResult.Error.CATEGORY_INVALID -> R.string.recurring_err_category_invalid
        SetRecurringEnabledResult.Error.FAILED -> R.string.recurring_err_failed
    }

    private fun DeleteRecurringRuleResult.Error.messageRes(): Int = when (this) {
        DeleteRecurringRuleResult.Error.NOT_FOUND -> R.string.recurring_err_not_found
        DeleteRecurringRuleResult.Error.FAILED -> R.string.recurring_err_failed
    }
}
