package com.iwip.qingci.feature.mine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.RecurringRuleDao
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.AppSettings
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 「我的」页状态：账本卡片（账本名、已记笔数、分类数、本月结余）+ 管理入口计数。 */
data class MineUiState(
    val loading: Boolean = true,
    val ledgerName: String = "",
    val ledgerIcon: String = "book",
    val txnCount: Int = 0,
    val accountCount: Int = 0,
    val categoryCount: Int = 0,
    /** 未归档账本数（「账本管理」入口右侧摘要） */
    val ledgerCount: Int = 0,
    /** 当前账本启用中的周期规则数（「周期记账」入口右侧摘要） */
    val recurringCount: Int = 0,
    /** 当前账本回收站中的流水数（「回收站」入口右侧摘要） */
    val trashCount: Int = 0,
    /** 本月结余 = 收入 − 支出（支出已扣退款） */
    val monthBalance: Long = 0,
    /** 当前皮肤与主题模式（「设置」入口右侧摘要） */
    val skin: SkinId = SkinId.QINGCI,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)

/**
 * 「我的」聚合页（方案 7.1）：账本卡片 + 账本管理 / 账户管理 / 分类管理 / 周期记账 / 回收站 / 设置入口；
 * 交易安全（应用锁、截图保护、数据库加密）随 M3 后续批次追加。
 */
private data class MineAux(
    val settings: AppSettings,
    val ledgerCount: Int,
    val recurringCount: Int,
    val trashCount: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MineViewModel @Inject constructor(
    private val ledgerRepository: CurrentLedgerRepository,
    txnDao: TxnDao,
    accountDao: AccountDao,
    categoryDao: CategoryDao,
    recurringRuleDao: RecurringRuleDao,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val monthRange = DateUtil.monthRange(DateUtil.currentMonthOf(DateUtil.today()))

    val uiState: StateFlow<MineUiState> = ledgerRepository.observeCurrent()
        .flatMapLatest { ledger ->
            if (ledger == null) {
                flowOf(MineUiState())
            } else {
                combine(
                    txnDao.observeMonthSummary(ledger.id, monthRange.first, monthRange.last),
                    txnDao.observeActiveCount(ledger.id),
                    accountDao.observeAllWithBalance(ledger.id),
                    categoryDao.observeAll(),
                    combine(
                        settingsRepository.settings,
                        ledgerRepository.observeActive(),
                        recurringRuleDao.observeByLedger(ledger.id),
                        txnDao.observeDeletedCount(ledger.id),
                    ) { settings, activeLedgers, rules, trashCount ->
                        MineAux(
                            settings = settings,
                            ledgerCount = activeLedgers.size,
                            recurringCount = rules.count { it.enabled },
                            trashCount = trashCount,
                        )
                    },
                ) { summary, txnCount, accounts, categories, aux ->
                    MineUiState(
                        loading = false,
                        ledgerName = ledger.name,
                        ledgerIcon = ledger.icon.ifBlank { "book" },
                        txnCount = txnCount,
                        accountCount = accounts.count { !it.account.archived },
                        categoryCount = categories.count { !it.archived },
                        ledgerCount = aux.ledgerCount,
                        recurringCount = aux.recurringCount,
                        trashCount = aux.trashCount,
                        monthBalance = summary.incomeTotal - summary.expenseTotal,
                        skin = aux.settings.skin,
                        themeMode = aux.settings.themeMode,
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MineUiState())
}
