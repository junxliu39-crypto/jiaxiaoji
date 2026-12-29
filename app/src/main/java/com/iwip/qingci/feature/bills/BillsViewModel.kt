package com.iwip.qingci.feature.bills

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.R
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.voice.VoiceAvailability
import com.iwip.qingci.core.voice.VoiceEngine
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.MonthSummary
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.db.dao.TxnWithRefs
import com.iwip.qingci.data.notify.BudgetAlertNotifier
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.BackupReminder
import com.iwip.qingci.domain.model.BillDayGroup
import com.iwip.qingci.domain.model.BillGrouper
import com.iwip.qingci.domain.model.BillItem
import com.iwip.qingci.domain.model.BillSearchSummary
import com.iwip.qingci.domain.model.BillSearchSummaryCalculator
import com.iwip.qingci.domain.model.BillsFilter
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.usecase.DeleteTxnUseCase
import com.iwip.qingci.domain.usecase.RestoreTxnResult
import com.iwip.qingci.domain.usecase.RestoreTxnUseCase
import com.iwip.qingci.domain.usecase.SelectLedgerUseCase
import com.iwip.qingci.domain.usecase.UndoVoiceTxnUseCase
import com.iwip.qingci.feature.voice.VoiceCaptureSession
import com.iwip.qingci.feature.voice.VoiceTranscriptAnalyzer
import com.iwip.qingci.feature.voice.VoiceUiState
import com.iwip.qingci.feature.voice.voiceFailureMessageRes
import com.iwip.qingci.feature.voice.voiceHomeIssueMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

/** 账本切换列表项（首页顶栏下拉弹层）。 */
data class LedgerChoice(
    val id: Long,
    val name: String,
    val icon: String,
    val isCurrent: Boolean,
)

/** 高级筛选弹层的账户候选项（当前账本未归档账户，按排序）。 */
data class FilterAccountOption(
    val id: Long,
    val name: String,
    val icon: String,
)

/** 高级筛选弹层的分类候选项（全局分类，含已归档以便筛选历史流水；按类型、排序排列）。 */
data class FilterCategoryOption(
    val id: Long,
    val name: String,
    val type: CategoryType,
    val icon: String,
    val color: String?,
)

/** 明细首页状态：加载态 / 内容态（月度汇总 + 按日分组列表 + 当前月份位置 + 搜索筛选条件）。 */
sealed interface BillsUiState {
    data object Loading : BillsUiState

    data class Content(
        val ledgerName: String,
        val month: YearMonth,
        /** 今天所在自然月：月份切换上限 */
        val currentMonth: YearMonth,
        val today: Long,
        /** 本月支出（已扣退款，退款大于支出时可能为负，原样展示） */
        val expenseTotal: Long,
        val incomeTotal: Long,
        /** 本月结余 = 收入 - 支出 */
        val balance: Long,
        val txnCount: Int,
        /** 按业务日倒序分组（组内已按时间 / 创建顺序倒序） */
        val groups: List<BillDayGroup>,
        /** 是否显示备份提醒条（超过 30 天未成功导出 / 备份且未被关闭，方案 6.12） */
        val showBackupReminder: Boolean = false,
        /** 当前账本 id（账本切换弹层高亮用） */
        val currentLedgerId: Long? = null,
        /** 未归档账本列表（账本切换弹层） */
        val ledgers: List<LedgerChoice> = emptyList(),
        /** 当前搜索 / 高级筛选条件（已规范化） */
        val filter: BillsFilter = BillsFilter(),
        /** 搜索 / 筛选模式下的结果汇总（共 N 笔 / 支出已扣退款 / 收入）；按月浏览时为 null */
        val searchSummary: BillSearchSummary? = null,
        /** 高级筛选弹层账户候选项 */
        val filterAccounts: List<FilterAccountOption> = emptyList(),
        /** 高级筛选弹层分类候选项 */
        val filterCategories: List<FilterCategoryOption> = emptyList(),
    ) : BillsUiState {
        val isCurrentMonth: Boolean get() = month == currentMonth

        /**
         * 是否处于搜索 / 筛选模式（跨月展示符合条件的流水，隐藏月份切换与月度汇总卡）。
         * 以已生效的查询结果（[searchSummary] 非空）为准：关键词防抖等待期间保持上一次视图，
         * 避免列表与汇总先切模式再换数据。
         */
        val isFiltering: Boolean get() = searchSummary != null
    }
}

/** 明细首页一次性事件（语音记账识别 / 提示）。 */
sealed interface BillsEvent {
    /** 首页按住说话已完成识别且金额解析清楚：跳转记一笔页并预填（不直接入账）。 */
    data class VoiceReady(val text: String) : BillsEvent

    /** 提示文案（未识别到唯一有效金额 / 权限 / 引擎不可用等），停留在首页。 */
    data class Message(@StringRes val messageRes: Int) : BillsEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BillsViewModel @Inject constructor(
    private val ledgerRepository: CurrentLedgerRepository,
    private val txnDao: TxnDao,
    private val settingsRepository: SettingsRepository,
    private val deleteTxnUseCase: DeleteTxnUseCase,
    private val restoreTxnUseCase: RestoreTxnUseCase,
    private val selectLedgerUseCase: SelectLedgerUseCase,
    private val accountDao: AccountDao,
    private val categoryDao: CategoryDao,
    private val budgetAlertNotifier: BudgetAlertNotifier,
    private val undoVoiceTxnUseCase: UndoVoiceTxnUseCase,
    private val voiceEngine: VoiceEngine,
    private val voiceTranscriptAnalyzer: VoiceTranscriptAnalyzer,
) : ViewModel() {

    private val today: Long = DateUtil.today()
    private val currentMonth: YearMonth = DateUtil.currentMonthOf(today)

    // ---- 首页按住说话（v2.25）：识别 → 本地解析 → 金额清楚才跳记一笔并预填；否则留在首页提示重说 ----
    private val _events = MutableSharedFlow<BillsEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<BillsEvent> = _events.asSharedFlow()

    private val voiceAvailability = MutableStateFlow<Boolean?>(null)
    private var voiceAnalyzing = false
    private val voiceCapture = VoiceCaptureSession(
        scope = viewModelScope,
        engine = voiceEngine,
        onResult = { text -> analyzeVoiceText(text) },
        onError = { failure -> _events.tryEmit(BillsEvent.Message(voiceFailureMessageRes(failure))) },
    )
    val voiceState: StateFlow<VoiceUiState> = voiceCapture.state

    init {
        // 离线语音是否可用（标准版：API 33+ 且已装中文离线包；voice 风味：arm64-v8a 且模型完整）
        viewModelScope.launch {
            voiceAvailability.value = runCatching { voiceEngine.availability() }
                .getOrNull() == VoiceAvailability.Available
        }
    }

    /** 当前查看的月份：左右箭头或年月选择器修改，范围 [1970-01, 本月]。 */
    private val month = MutableStateFlow(currentMonth)

    /**
     * 搜索与高级筛选条件（方案 6.2 / 6.11）：界面回显即时（搜索框文本、条件 Chip），
     * 实际查询条件由 [debouncedQueryFilters] 对关键词防抖后派生；类型 / 分类 / 账户 / 日期 / 金额不防抖。
     */
    private val filterFlow = MutableStateFlow(BillsFilter())

    val uiState: StateFlow<BillsUiState> = combine(
        // 列表与汇总只跟随「月份 + 已生效查询条件」；连续输入关键词不重建上游查询
        combine(month, filterFlow.debouncedQueryFilters()) { ym, queryFilter -> ym to queryFilter }
            .distinctUntilChanged()
            .flatMapLatest { (ym, queryFilter) -> buildContent(ym, queryFilter) },
        filterFlow,
    ) { state, uiFilter ->
        // 界面回显即时跟随输入（规范化后与查询条件同构），与已生效的列表 / 汇总结果合并
        if (state is BillsUiState.Content) state.copy(filter = uiFilter.normalized()) else state
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BillsUiState.Loading)

    /** 按月份与已生效筛选条件组装明细内容流：筛选模式跨月查询，并改用结果汇总（不再加载月度汇总）。 */
    private fun buildContent(ym: YearMonth, rawFilter: BillsFilter): Flow<BillsUiState> {
        val filter = rawFilter.normalized()
        val range = DateUtil.monthRange(ym)
        return ledgerRepository.observeCurrent().flatMapLatest { ledger ->
            if (ledger == null) {
                // 引导未完成（尚无账本）/ 数据被清空
                flowOf(BillsUiState.Loading)
            } else {
                val txnsFlow = if (filter.isActive) {
                    txnDao.observeFiltered(
                        ledgerId = ledger.id,
                        keywordPattern = BillsFilter.likePattern(filter.trimmedKeyword),
                        type = filter.type?.key,
                        categoryId = filter.categoryId,
                        accountId = filter.accountId,
                        startDay = filter.startDay,
                        endDay = filter.endDay,
                        minAmount = filter.minAmount,
                        maxAmount = filter.maxAmount,
                    )
                } else {
                    txnDao.observeMonthTxns(ledger.id, range.first, range.last)
                }
                val summaryFlow = if (filter.isActive) {
                    // 筛选模式改用结果汇总，不再加载月度汇总
                    flowOf(MonthSummary(expenseTotal = 0L, incomeTotal = 0L, txnCount = 0))
                } else {
                    txnDao.observeMonthSummary(ledger.id, range.first, range.last)
                }
                val headerFlow = combine(
                    summaryFlow,
                    settingsRepository.settings,
                    ledgerRepository.observeActive(),
                ) { summary, settings, ledgers -> Triple(summary, settings, ledgers) }
                val optionsFlow = combine(
                    accountDao.observeActive(ledger.id),
                    categoryDao.observeAll(),
                ) { accounts, categories -> accounts to categories }

                combine(txnsFlow, headerFlow, optionsFlow) { txns, header, options ->
                    val (summary, settings, ledgers) = header
                    val (accounts, categories) = options
                    val groups = BillGrouper.group(txns.map { it.toBillItem() })
                    BillsUiState.Content(
                        ledgerName = ledger.name,
                        month = ym,
                        currentMonth = currentMonth,
                        today = today,
                        expenseTotal = summary.expenseTotal,
                        incomeTotal = summary.incomeTotal,
                        balance = summary.incomeTotal - summary.expenseTotal,
                        txnCount = summary.txnCount,
                        groups = groups,
                        showBackupReminder = BackupReminder.isDue(
                            backupReminder = settings.backupReminder,
                            lastBackupAt = settings.lastBackupAt,
                            dismissedAt = settings.bannerDismissedAt,
                            onboardingDoneAt = settings.onboardingDoneAt,
                            now = System.currentTimeMillis(),
                        ),
                        currentLedgerId = ledger.id,
                        ledgers = ledgers.map { item ->
                            LedgerChoice(
                                id = item.id,
                                name = item.name,
                                icon = item.icon.ifBlank { "book" },
                                isCurrent = item.id == ledger.id,
                            )
                        },
                        filter = filter,
                        searchSummary = if (filter.isActive) {
                            BillSearchSummaryCalculator.fromGroups(groups)
                        } else {
                            null
                        },
                        filterAccounts = accounts.map { account ->
                            FilterAccountOption(
                                id = account.id,
                                name = account.name,
                                icon = account.icon?.takeIf { it.isNotBlank() } ?: "wallet",
                            )
                        },
                        filterCategories = categories
                            .sortedWith(compareBy({ it.type.ordinal }, { it.sortOrder }, { it.id }))
                            .map { category ->
                                FilterCategoryOption(
                                    id = category.id,
                                    name = category.name,
                                    type = category.type,
                                    icon = category.icon,
                                    color = category.color,
                                )
                            },
                    )
                }
            }
        }
    }

    fun prevMonth() {
        month.update { if (it > DateUtil.MIN_MONTH) it.minusMonths(1) else it }
    }

    fun nextMonth() {
        month.update { if (it < currentMonth) it.plusMonths(1) else it }
    }

    /** 年月选择器：钳制在 [1970-01, 本月]。 */
    fun selectMonth(target: YearMonth) {
        month.value = when {
            target < DateUtil.MIN_MONTH -> DateUtil.MIN_MONTH
            target > currentMonth -> currentMonth
            else -> target
        }
    }

    // ---------------- 搜索与高级筛选（方案 6.2 / 6.11） ----------------

    /** 搜索框关键词：界面立即回显，查询在输入停顿 [KEYWORD_DEBOUNCE_MILLIS] 后触发（纯空白不启用，清空立即生效）。 */
    fun setKeyword(keyword: String) {
        filterFlow.update { it.copy(keyword = keyword) }
    }

    /** 应用高级筛选弹层条件（保留搜索框当前关键词，规范化后生效）。 */
    fun applyAdvancedFilter(filter: BillsFilter) {
        filterFlow.update { current ->
            filter.copy(keyword = current.keyword).normalized()
        }
    }

    /** 移除「类型」条件（分类保留）。 */
    fun clearType() {
        filterFlow.update { it.copy(type = null) }
    }

    /** 移除「分类」条件。 */
    fun clearCategory() {
        filterFlow.update { it.copy(categoryId = null) }
    }

    /** 移除「账户」条件。 */
    fun clearAccount() {
        filterFlow.update { it.copy(accountId = null) }
    }

    /** 移除「日期区间」条件。 */
    fun clearDateRange() {
        filterFlow.update { it.copy(startDay = null, endDay = null) }
    }

    /** 移除「金额区间」条件。 */
    fun clearAmountRange() {
        filterFlow.update { it.copy(minAmount = null, maxAmount = null) }
    }

    /** 清空搜索关键词（保留高级筛选）。 */
    fun clearKeyword() {
        filterFlow.update { it.copy(keyword = "") }
    }

    /** 一键清空全部搜索与筛选条件，回到按月明细视图。 */
    fun clearAllFilters() {
        filterFlow.value = BillsFilter()
    }

    /** 左滑删除（软删除进回收站）；返回是否命中。 */
    suspend fun deleteTxn(txnId: Long): Boolean = deleteTxnUseCase(txnId)

    /** 语音确认 / 语音预填草稿保存后的即时撤销：物理删除流水（不进回收站，方案 6.14.1 / 6.14.6）。 */
    suspend fun undoVoiceTxn(txnId: Long): Boolean = undoVoiceTxnUseCase(txnId)

    /** 撤销左滑删除（恢复回收站中的流水）；周期流水冲突或未命中返回 false；恢复成功后检查预算提醒。 */
    suspend fun restoreTxn(txnId: Long): Boolean {
        val restored = restoreTxnUseCase(txnId) == RestoreTxnResult.Restored
        if (restored) budgetAlertNotifier.checkAfterTxnSaved()
        return restored
    }

    /** 关闭备份提醒条：7 天内不再出现（方案 6.12）。 */
    fun dismissBackupReminder() {
        viewModelScope.launch { settingsRepository.setBannerDismissedAt(System.currentTimeMillis()) }
    }

    /** 首页顶栏切换当前账本：成功后回到本月并清空筛选，避免停留在旧账本条件。 */
    fun selectLedger(ledgerId: Long) {
        viewModelScope.launch {
            if (selectLedgerUseCase(ledgerId)) {
                month.value = currentMonth
                filterFlow.value = BillsFilter()
            }
        }
    }

    // ---------------- 首页按住说话（v2.25） ----------------

    /** 按住「语音记账」：开始一次离线识别会话；离线引擎不可用时只提示原因，不回退在线。 */
    fun startVoiceListening() {
        if (voiceCapture.isActive || voiceAnalyzing) return
        if (voiceAvailability.value == false) {
            _events.tryEmit(BillsEvent.Message(R.string.voice_error_unavailable))
            return
        }
        voiceCapture.start()
    }

    /** 松手：停止录音并等待引擎最终结果；15 秒上限同样走这里。 */
    fun stopVoiceListening() = voiceCapture.stop()

    /** 取消（返回键 / 离开页面 / 点取消）：立即释放麦克风，不产生结果。 */
    fun cancelVoiceListening() = voiceCapture.cancel()

    /**
     * 识别完成 → 本地规则引擎解析（分析清楚）：
     * - 解析成功（有唯一有效金额）：发 [BillsEvent.VoiceReady] 由首页跳转记一笔页并预填；
     * - 解析失败（无金额 / 多金额 / 金额无效）或异常：发提示并留在首页，不带着空金额跳转。
     */
    private fun analyzeVoiceText(text: String) {
        val raw = text.trim()
        if (raw.isEmpty()) {
            _events.tryEmit(BillsEvent.Message(R.string.voice_error_no_speech))
            return
        }
        voiceAnalyzing = true
        viewModelScope.launch {
            try {
                val draft = runCatching { voiceTranscriptAnalyzer.analyze(raw, today) }.getOrNull()
                when {
                    draft == null -> _events.tryEmit(BillsEvent.Message(R.string.voice_error_engine))
                    draft.ready -> _events.tryEmit(BillsEvent.VoiceReady(raw))
                    else -> _events.tryEmit(BillsEvent.Message(voiceHomeIssueMessageRes(draft.amountIssue)))
                }
            } finally {
                voiceAnalyzing = false
            }
        }
    }

    override fun onCleared() {
        voiceCapture.release()
        super.onCleared()
    }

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
}
