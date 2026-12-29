package com.iwip.qingci.feature.editor

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.iwip.qingci.R
import com.iwip.qingci.core.util.Calculator
import com.iwip.qingci.core.util.CalculatorKey
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.core.voice.VoiceAvailability
import com.iwip.qingci.core.voice.VoiceCaptureRules
import com.iwip.qingci.core.voice.VoiceEngine
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.AccountWithBalance
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.RecentCategoryRow
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.notify.BudgetAlertNotifier
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.receipt.CaptureTarget
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.model.VoiceCategoryTarget
import com.iwip.qingci.domain.model.VoiceDraft
import com.iwip.qingci.feature.voice.VoiceCaptureSession
import com.iwip.qingci.feature.voice.VoiceTranscriptAnalyzer
import com.iwip.qingci.feature.voice.VoiceUiState
import com.iwip.qingci.feature.voice.voiceAmountIssueMessageRes
import com.iwip.qingci.feature.voice.voiceFailureMessageRes
import com.iwip.qingci.domain.usecase.AddTxnUseCase
import com.iwip.qingci.domain.usecase.CreateAccountResult
import com.iwip.qingci.domain.usecase.CreateAccountUseCase
import com.iwip.qingci.domain.usecase.CreateCategoryResult
import com.iwip.qingci.domain.usecase.CreateCategoryUseCase
import com.iwip.qingci.domain.usecase.RecordVoiceAliasUseCase
import com.iwip.qingci.domain.usecase.TxnDraft
import com.iwip.qingci.domain.usecase.TxnDraftValidator
import com.iwip.qingci.domain.usecase.TxnValidationError
import com.iwip.qingci.domain.usecase.UpdateTxnUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 记一笔账户选择目标：普通账户 / 转账转出 / 转账转入。 */
enum class AccountTarget { ACCOUNT, FROM, TO }

/** 金额回显下方提示行。 */
sealed interface AmountHint {
    /** 表达式为空：显示操作引导 */
    data object Empty : AmountHint

    /** 表达式未以运算符结尾，实时预览求值结果 */
    data class Preview(val expression: String, val result: String) : AmountHint

    /** 表达式以运算符结尾或无法求值 */
    data class Incomplete(val expression: String) : AmountHint

    /** 求值结果 ≤ 0 或超出单笔上限 */
    data object InvalidRange : AmountHint

    /** 单独数字输入中（合法或前导 0 阶段）：不显示提示 */
    data object None : AmountHint
}

/** 退款关联的原支出展示信息（记退款 / 编辑退款顶部横幅与可退上限）。 */
data class RefundOriginalUi(
    val id: Long,
    val occurredOn: Long,
    val categoryName: String?,
    val amount: Long,
    val note: String,
    /** 扣除其他未删除退款后的剩余可退金额（编辑已有退款时排除自身），不低于 0 */
    val refundableAmount: Long,
    /** 原支出已被软删除（在回收站） */
    val deleted: Boolean,
)

/** 记一笔 UI 状态（由表单 + 数据库 Flow 组合派生）。 */
data class EditorUiState(
    /** true：编辑已有记录（路由带 txnId）；false：新增 */
    val isEdit: Boolean = false,
    /** 编辑目标流水 id（新增 / 记退款为 null） */
    val editingTxnId: Long? = null,
    /** 退款关联的原支出信息（非退款为空） */
    val refundOriginal: RefundOriginalUi? = null,
    /** 退款关联的原支出不存在 / 不可用 */
    val refundOriginalInvalid: Boolean = false,
    val loading: Boolean = true,
    val type: TxnType = TxnType.EXPENSE,
    val expression: String = "",
    /** 主金额回显（已按千分位与两位小数格式化，负数为 "-x.xx"） */
    val displayAmount: String = "0.00",
    /** 当前表达式是否可直接保存（求值结果在 0.01 ~ 99,999,999.99） */
    val amountValid: Boolean = false,
    val amountHint: AmountHint = AmountHint.Empty,
    /** 全部分类（含两类，已过滤归档），按 type / sort_order 排序 */
    val allCategories: List<CategoryEntity> = emptyList(),
    /** 当前类型对应的可选分类 */
    val categories: List<CategoryEntity> = emptyList(),
    /** 当前类型下「最近常用」分类（近 90 天加权，最多 4 个） */
    val recentCategories: List<CategoryEntity> = emptyList(),
    val selectedCategoryId: Long? = null,
    val accounts: List<AccountWithBalance> = emptyList(),
    val selectedAccountId: Long? = null,
    val selectedToAccountId: Long? = null,
    val dateEpochDay: Long = 0L,
    val today: Long = 0L,
    /** 当天第几分钟（0..1439），可空（历史数据未设置） */
    val occurredTime: Int? = null,
    val note: String = "",
    /** 最近备注词条（按频次，最多 [EditorViewModel.RECENT_NOTES_LIMIT] 个） */
    val recentNotes: List<String> = emptyList(),
    /** 收据相对路径（receipts/yyyy-MM/xxx.webp），可空 */
    val receiptPath: String? = null,
    /** 收据图片正在重编码导入 */
    val receiptImporting: Boolean = false,
    /** 原账户已归档（编辑旧流水时）：提示重新选择，不直接用旧账户保存 */
    val accountArchivedName: String? = null,
    val toAccountArchivedName: String? = null,
    /** 原分类已归档（编辑旧流水时）：提示重新选择分类 */
    val categoryArchivedName: String? = null,
    /** 任一字段被修改：返回时需二次确认放弃 */
    /** 语音草稿解析出的「待新建分类」名（保存时创建；为 null 表示无待新建分类） */
    val pendingCategoryName: String? = null,
    /** 语音待新建分类名、语音来源标记等仍保留在表单快照中 */
    /** 是否展示顶栏麦克风入口：新增模式且非忙碌（语音不可用时仍展示，点击后提示原因） */
    val voiceEntryVisible: Boolean = false,
    /** 离线语音引擎是否可用（初始化检测完成后有效） */
    val voiceAvailable: Boolean = false,
    /** 离线语音引擎可用性是否已完成检测 */
    val voiceAvailabilityChecked: Boolean = false,
    val dirty: Boolean = false,
    val canSave: Boolean = false,
    val saving: Boolean = false,
) {
    val selectedAccountName: String?
        get() = accounts.firstOrNull { it.account.id == selectedAccountId }?.account?.name

    val selectedToAccountName: String?
        get() = accounts.firstOrNull { it.account.id == selectedToAccountId }?.account?.name

    val isRefund: Boolean get() = type == TxnType.REFUND

    /** 编辑已有支出时提供「发起退款」入口 */
    val canStartRefund: Boolean get() = isEdit && type == TxnType.EXPENSE && editingTxnId != null
}

/** 一次性事件：保存成功 / 错误提示 / 新建分类与账户结果。 */
sealed interface EditorEvent {
    data class Saved(
        val txnId: Long,
        val amountCents: Long,
        val isEdit: Boolean,
        /** 是否来自语音确认或语音预填草稿（明细页撤销走物理删除） */
        val viaVoice: Boolean = false,
    ) : EditorEvent
    data class Error(@StringRes val messageRes: Int) : EditorEvent
    /** 非错误提示（如语音已预填，请核对后保存） */
    data class Notice(@StringRes val messageRes: Int) : EditorEvent
    data class CategoryCreated(val categoryId: Long) : EditorEvent
    data class CategoryError(@StringRes val messageRes: Int) : EditorEvent
    data class AccountCreated(val target: AccountTarget, val accountId: Long) : EditorEvent
    data class AccountError(@StringRes val messageRes: Int) : EditorEvent
}

/** 记一笔表单内部状态（仅可变字段）。 */
private data class EditorForm(
    val type: TxnType = TxnType.EXPENSE,
    val expression: String = "",
    val categoryId: Long? = null,
    val accountId: Long? = null,
    val toAccountId: Long? = null,
    val dateEpochDay: Long = DateUtil.today(),
    val occurredTime: Int? = null,
    val note: String = "",
    val receiptPath: String? = null,
    val receiptImporting: Boolean = false,
    /** 仅退款：关联的原支出流水 id（编辑时保留 / 来自路由） */
    val refundOfTxnId: Long? = null,
    val refundOriginal: RefundOriginalUi? = null,
    val refundOriginalInvalid: Boolean = false,
    /** 语音预填的待新建分类名（保存成功时创建） */
    val pendingCategoryName: String? = null,
    /** 当前表单是否来自语音草稿（识别结果预填 / 解析失败预填） */
    val voiceOrigin: Boolean = false,
    /** 语音关键词（保存成功且用户改选分类后写入 voice_alias） */
    val voiceKeyword: String = "",
    /** 语音草稿原本命中的已有分类 id（原为新建 / 无分类时为 null） */
    val voiceOriginalCategoryId: Long? = null,
    val dirty: Boolean = false,
    val saving: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EditorViewModel @Inject constructor(
    private val ledgerRepository: CurrentLedgerRepository,
    private val accountDao: AccountDao,
    private val categoryDao: CategoryDao,
    private val txnDao: TxnDao,
    savedStateHandle: SavedStateHandle,
    private val settingsRepository: SettingsRepository,
    private val receiptStore: ReceiptStore,
    private val addTxnUseCase: AddTxnUseCase,
    private val updateTxnUseCase: UpdateTxnUseCase,
    private val createCategoryUseCase: CreateCategoryUseCase,
    private val createAccountUseCase: CreateAccountUseCase,
    private val budgetAlertNotifier: BudgetAlertNotifier,
    private val recordVoiceAliasUseCase: RecordVoiceAliasUseCase,
    private val voiceEngine: VoiceEngine,
    private val voiceTranscriptAnalyzer: VoiceTranscriptAnalyzer,
) : ViewModel() {

    /** 编辑目标流水 id（路由参数 txnId，类型安全路由以属性名存入 SavedStateHandle）。 */
    private val editingTxnId: Long? = savedStateHandle.get<Long>(ARG_TXN_ID)?.takeIf { it > 0 }

    /** 从原支出发起退款的来源 id（路由参数 refundOfTxnId；仅新增退款时使用）。 */
    private val refundSourceId: Long? = savedStateHandle.get<Long>(ARG_REFUND_OF)?.takeIf { it > 0 }

    /** 路由传入的语音转写文本（首页「语音记账」分析成功 / 预填跳转） */
    private val voiceText: String? = savedStateHandle.get<String>(ARG_VOICE_TEXT)?.takeIf { it.isNotBlank() }

    private val today: Long = DateUtil.today()
    private val nowMinute: Int = DateUtil.minuteOfDayNow()
    private val form = MutableStateFlow(EditorForm(dateEpochDay = today, occurredTime = nowMinute))
    private val initialized = MutableStateFlow(false)

    /** 编辑前已入库的收据路径：用于区分「本次新导入」与「原有收据」，决定何时删除文件。 */
    private var originalReceiptPath: String? = null

    /** 编辑旧流水时，原账户 / 分类已归档的展示名（仅用于提示，不参与引用校验）。 */
    private var archivedAccountNames: Map<Long, String> = emptyMap()
    private var archivedCategoryNames: Map<Long, String> = emptyMap()

    private val _events = MutableSharedFlow<EditorEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<EditorEvent> = _events.asSharedFlow()

    // ---- 语音识别会话（方案 6.14.1 / 6.14.2）：按住说话、松手结束，识别后只预填表单 ----
    private val voiceAvailability = MutableStateFlow<Boolean?>(null)
    private val voiceCapture = VoiceCaptureSession(
        scope = viewModelScope,
        engine = voiceEngine,
        onResult = { text -> submitVoiceTranscript(text) },
        onError = { failure ->
            _events.tryEmit(EditorEvent.Error(voiceFailureMessageRes(failure)))
        },
    )
    val voiceState: StateFlow<VoiceUiState> = voiceCapture.state

    private val ledgerIdFlow: Flow<Long?> = ledgerRepository.observeCurrent().map { it?.id }

    private val accountsFlow: Flow<List<AccountWithBalance>> = ledgerIdFlow.flatMapLatest { ledgerId ->
        if (ledgerId == null) flowOf(emptyList()) else accountDao.observeActiveWithBalance(ledgerId)
    }

    private val categoriesFlow: Flow<List<CategoryEntity>> = categoryDao.observeAll().map { list ->
        list.filter { !it.archived }
    }

    private val recentFlow: Flow<List<RecentCategoryRow>> = ledgerIdFlow.flatMapLatest { ledgerId ->
        if (ledgerId == null) {
            flowOf(emptyList())
        } else {
            txnDao.observeRecentCategories(
                ledgerId = ledgerId,
                fromDay = today - RECENT_WINDOW_DAYS,
                recentFromDay = today - RECENT_WEIGHT_WINDOW_DAYS,
                toDay = today,
            )
        }
    }

    private val recentNotesFlow: Flow<List<String>> = ledgerIdFlow.flatMapLatest { ledgerId ->
        if (ledgerId == null) {
            flowOf(emptyList())
        } else {
            txnDao.observeRecentNotes(ledgerId, RECENT_NOTES_LIMIT).map { rows -> rows.map { it.note } }
        }
    }

    private val recentBundleFlow: Flow<Pair<List<RecentCategoryRow>, List<String>>> =
        combine(recentFlow, recentNotesFlow) { recent, notes -> recent to notes }

    private val baseUiState: Flow<EditorUiState> = combine(
        form,
        accountsFlow,
        categoriesFlow,
        recentBundleFlow,
        initialized,
    ) { snapshot, accounts, categories, (recentRows, recentNotes), ready ->
        buildUiState(snapshot, accounts, categories, recentRows, recentNotes, ready)
    }

    val uiState: StateFlow<EditorUiState> = combine(baseUiState, voiceAvailability) { state, availability ->
        state.copy(
            voiceEntryVisible = VoiceCaptureRules.shouldShowEntry(
                isEdit = state.isEdit,
                busy = state.loading || state.saving || state.receiptImporting,
            ),
            voiceAvailable = availability == true,
            voiceAvailabilityChecked = availability != null,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, EditorUiState())

    init {
        // 离线语音是否可用（标准版：API 33+ 且已装中文离线包；voice 风味：arm64-v8a 且模型完整）
        viewModelScope.launch {
            voiceAvailability.value = runCatching { voiceEngine.availability() }
                .getOrNull() == VoiceAvailability.Available
        }
        viewModelScope.launch {
            // 先取首帧账户，再一次性设置初始表单，避免编辑 / 退款预填时账户胶囊先闪「未选择」
            val ledger = ledgerRepository.observeCurrent().filterNotNull().firstOrNull()
            val accounts = if (ledger == null) emptyList() else accountDao.observeActiveWithBalance(ledger.id).first()
            val activeAccountIds = accounts.map { it.account.id }.toSet()
            val editing = editingTxnId?.let { txnDao.getById(it) }?.takeIf { it.deletedAt == null }
            if (editing != null) {
                val archivedAccounts = mutableMapOf<Long, String>()
                listOfNotNull(editing.accountId, editing.toAccountId).distinct().forEach { id ->
                    if (id !in activeAccountIds) {
                        accountDao.getById(id)?.let { archivedAccounts[id] = it.name }
                    }
                }
                val archivedCategories = mutableMapOf<Long, String>()
                editing.categoryId?.let { id ->
                    val category = categoryDao.getById(id)
                    if (category != null && category.archived) archivedCategories[id] = category.name
                }
                archivedAccountNames = archivedAccounts
                archivedCategoryNames = archivedCategories
                originalReceiptPath = editing.receiptPath

                var refundOriginal: RefundOriginalUi? = null
                var refundInvalid = false
                if (editing.type == TxnType.REFUND && editing.refundOfTxnId != null) {
                    val info = loadRefundOriginal(editing.refundOfTxnId, ledger?.id, excludeTxnId = editing.id)
                    if (info != null) refundOriginal = info else refundInvalid = true
                }
                // 编辑模式：预填全部字段且不置 dirty（未改动时返回直接关闭，不弹放弃确认）
                form.value = EditorForm(
                    type = editing.type,
                    expression = Money.toPlainString(editing.amount),
                    categoryId = editing.categoryId,
                    accountId = editing.accountId,
                    toAccountId = editing.toAccountId,
                    dateEpochDay = editing.occurredOn,
                    occurredTime = editing.occurredTime,
                    note = editing.note,
                    receiptPath = editing.receiptPath,
                    refundOfTxnId = editing.refundOfTxnId,
                    refundOriginal = refundOriginal,
                    refundOriginalInvalid = refundInvalid,
                )
            } else if (refundSourceId != null) {
                // 从原支出发起退款：关联原支出，带出分类 / 账户，金额留空由用户填写实际退款金额
                val original = txnDao.getById(refundSourceId)
                if (original != null &&
                    original.type == TxnType.EXPENSE &&
                    original.deletedAt == null &&
                    ledger != null &&
                    original.ledgerId == ledger.id
                ) {
                    val archivedAccounts = mutableMapOf<Long, String>()
                    if (original.accountId !in activeAccountIds) {
                        accountDao.getById(original.accountId)?.let { archivedAccounts[original.accountId] = it.name }
                    }
                    val archivedCategories = mutableMapOf<Long, String>()
                    original.categoryId?.let { id ->
                        val category = categoryDao.getById(id)
                        if (category != null && category.archived) archivedCategories[id] = category.name
                    }
                    archivedAccountNames = archivedAccounts
                    archivedCategoryNames = archivedCategories
                    val info = loadRefundOriginal(original.id, ledger.id, excludeTxnId = -1L)
                    form.value = EditorForm(
                        type = TxnType.REFUND,
                        expression = "",
                        categoryId = original.categoryId,
                        accountId = original.accountId,
                        toAccountId = null,
                        dateEpochDay = today,
                        occurredTime = nowMinute,
                        note = "",
                        receiptPath = null,
                        refundOfTxnId = original.id,
                        refundOriginal = info,
                        refundOriginalInvalid = info == null,
                    )
                } else {
                    form.value = EditorForm(
                        type = TxnType.REFUND,
                        dateEpochDay = today,
                        occurredTime = nowMinute,
                        refundOfTxnId = null,
                        refundOriginal = null,
                        refundOriginalInvalid = true,
                    )
                }
            } else if (accounts.isNotEmpty()) {
                // 新增模式（或目标已不存在时回退为新增）：上次使用的账户 → 失效则回退到排序最前的未归档账户（方案 6.1）
                val lastUsed = runCatching { settingsRepository.settings.first().lastAccountId }.getOrNull()
                val initial = accounts.firstOrNull { it.account.id == lastUsed }?.account?.id
                    ?: accounts.first().account.id
                val initialTo = accounts.firstOrNull { it.account.id != initial }?.account?.id
                form.update { it.copy(accountId = initial, toAccountId = initialTo) }
            }
            initialized.value = true
            if (voiceText != null && editingTxnId == null && refundSourceId == null) {
                submitVoiceTranscript(voiceText)
            }
        }
    }

    /** 加载退款关联的原支出信息；不存在 / 非同账本支出 / 自身则返回 null。 */
    private suspend fun loadRefundOriginal(linkId: Long, ledgerId: Long?, excludeTxnId: Long): RefundOriginalUi? {
        val original = txnDao.getById(linkId) ?: return null
        if (original.type != TxnType.EXPENSE || original.ledgerId != ledgerId || original.id == excludeTxnId) return null
        val categoryName = original.categoryId?.let { categoryDao.getById(it)?.name }
        val otherRefunded = txnDao.refundedAmountForOriginal(original.id, excludeTxnId)
        return RefundOriginalUi(
            id = original.id,
            occurredOn = original.occurredOn,
            categoryName = categoryName,
            amount = original.amount,
            note = original.note,
            refundableAmount = (original.amount - otherRefunded).coerceAtLeast(0L),
            deleted = original.deletedAt != null,
        )
    }

    private fun buildUiState(
        snapshot: EditorForm,
        accounts: List<AccountWithBalance>,
        allCategories: List<CategoryEntity>,
        recentRows: List<RecentCategoryRow>,
        recentNotes: List<String>,
        ready: Boolean,
    ): EditorUiState {
        val categoryType = when (snapshot.type) {
            TxnType.INCOME -> CategoryType.INCOME
            else -> CategoryType.EXPENSE
        }
        val isTransfer = snapshot.type == TxnType.TRANSFER
        val categories = if (isTransfer) emptyList() else allCategories.filter { it.type == categoryType }
        val recentCategories = if (isTransfer) emptyList() else {
            val byId = categories.associateBy { it.id }
            recentRows.asSequence()
                .mapNotNull { byId[it.categoryId] }
                .distinctBy { it.id }
                .take(RECENT_MAX)
                .toList()
        }
        val evaluated = Calculator.evaluate(snapshot.expression)
        val amountValid = evaluated != null && Money.isValidAmount(evaluated)
        val displayAmount = evaluated?.let { Money.format(it, withSymbol = false) } ?: "0.00"
        val amountHint = buildHint(snapshot.expression, evaluated, amountValid)

        val pendingCategoryName = snapshot.pendingCategoryName?.takeIf { !isTransfer && snapshot.categoryId == null }
        val selectedCategoryValid = !isTransfer &&
            (categories.any { it.id == snapshot.categoryId } || pendingCategoryName != null)
        val accountValid = accounts.any { it.account.id == snapshot.accountId }
        val toAccountValid = !isTransfer ||
            (snapshot.toAccountId != null &&
                snapshot.toAccountId != snapshot.accountId &&
                accounts.any { it.account.id == snapshot.toAccountId })
        val timeValid = snapshot.occurredTime == null ||
            (snapshot.occurredTime in 0..DateUtil.MAX_MINUTE_OF_DAY &&
                (snapshot.dateEpochDay != today || snapshot.occurredTime <= nowMinute))
        val refundValid = snapshot.type != TxnType.REFUND ||
            (!snapshot.refundOriginalInvalid && (snapshot.refundOfTxnId == null || snapshot.refundOriginal != null))
        val canSave = ready && !snapshot.saving && !snapshot.receiptImporting && amountValid &&
            selectedCategoryValid && accountValid && toAccountValid &&
            snapshot.dateEpochDay <= today && timeValid && refundValid

        // 编辑旧流水时原账户 / 分类已归档：给出明确提示（保存仍按未归档引用校验拦截）
        val accountArchivedName = snapshot.accountId
            ?.takeIf { id -> accounts.none { it.account.id == id } }
            ?.let { archivedAccountNames[it] }
        val toAccountArchivedName = snapshot.toAccountId
            ?.takeIf { id -> isTransfer && accounts.none { it.account.id == id } }
            ?.let { archivedAccountNames[it] }
        val categoryArchivedName = snapshot.categoryId
            ?.takeIf { id -> !isTransfer && categories.none { it.id == id } }
            ?.let { archivedCategoryNames[it] }

        return EditorUiState(
            isEdit = editingTxnId != null,
            editingTxnId = editingTxnId,
            refundOriginal = snapshot.refundOriginal,
            refundOriginalInvalid = snapshot.refundOriginalInvalid,
            loading = !ready,
            type = snapshot.type,
            expression = snapshot.expression,
            displayAmount = displayAmount,
            amountValid = amountValid,
            amountHint = amountHint,
            allCategories = allCategories,
            categories = categories,
            recentCategories = recentCategories,
            selectedCategoryId = snapshot.categoryId?.takeIf { selectedCategoryValid || isTransfer },
            accounts = accounts,
            selectedAccountId = snapshot.accountId,
            selectedToAccountId = snapshot.toAccountId,
            dateEpochDay = snapshot.dateEpochDay,
            today = today,
            occurredTime = snapshot.occurredTime,
            note = snapshot.note,
            recentNotes = recentNotes,
            receiptPath = snapshot.receiptPath,
            receiptImporting = snapshot.receiptImporting,
            accountArchivedName = accountArchivedName,
            toAccountArchivedName = toAccountArchivedName,
            categoryArchivedName = categoryArchivedName,
            pendingCategoryName = pendingCategoryName,
            dirty = snapshot.dirty,
            canSave = canSave,
            saving = snapshot.saving,
        )
    }

    private fun buildHint(expression: String, evaluated: Long?, amountValid: Boolean): AmountHint {
        if (expression.isEmpty()) return AmountHint.Empty
        val hasOperator = expression.any { it == '+' || it == '-' }
        if (evaluated == null) {
            // 以运算符结尾：表达式不完整
            return AmountHint.Incomplete(expression)
        }
        if (!amountValid) {
            // 前导 0 输入阶段（如 "0"、"0."、"0.0"）不提示错误，仅置灰金额
            val started = expression.any { it in '1'..'9' } || hasOperator
            return if (started) AmountHint.InvalidRange else AmountHint.None
        }
        return if (hasOperator) {
            AmountHint.Preview(expression, Money.format(evaluated, withSymbol = false))
        } else {
            AmountHint.None
        }
    }

    // ---------------- 金额键盘 ----------------

    fun onKey(key: CalculatorKey) {
        if (form.value.saving) return
        form.update { current ->
            val next = Calculator.press(current.expression, key)
            if (next == current.expression) current else current.copy(expression = next, dirty = true)
        }
    }

    /** 长按退格清空表达式。 */
    fun clearExpression() {
        if (form.value.saving) return
        form.update { if (it.expression.isEmpty()) it else it.copy(expression = "", dirty = true) }
    }

    // ---------------- 类型 / 分类 ----------------

    fun selectType(newType: TxnType) {
        if (form.value.saving) return
        // 退款通过「原支出发起退款」进入，类型固定，不允许在顶部三段间切换
        if (form.value.type == TxnType.REFUND) return
        if (newType != TxnType.EXPENSE && newType != TxnType.INCOME && newType != TxnType.TRANSFER) return
        val current = uiState.value
        form.update { snapshot ->
            if (snapshot.type == newType) return@update snapshot
            val keepCategory = if (newType == TxnType.TRANSFER) {
                snapshot.categoryId
            } else {
                val expected = if (newType == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                snapshot.categoryId?.takeIf { id ->
                    current.allCategories.any { it.id == id && it.type == expected }
                }
            }
            var nextTo = snapshot.toAccountId
            if (newType == TxnType.TRANSFER && snapshot.accountId != null) {
                val accounts = current.accounts
                val toInvalid = nextTo == null || nextTo == snapshot.accountId ||
                    accounts.none { it.account.id == nextTo }
                if (toInvalid) {
                    nextTo = accounts.firstOrNull { it.account.id != snapshot.accountId }?.account?.id
                }
            }
            snapshot.copy(
                type = newType,
                categoryId = keepCategory,
                toAccountId = nextTo,
                pendingCategoryName = null,
                dirty = true,
            )
        }
    }

    /** 点击分类：已选中则取消选中，否则选中。 */
    fun selectCategory(categoryId: Long) {
        if (form.value.saving) return
        form.update { snapshot ->
            val next = if (snapshot.categoryId == categoryId) null else categoryId
            if (next == snapshot.categoryId && snapshot.pendingCategoryName == null) {
                snapshot
            } else {
                snapshot.copy(categoryId = next, pendingCategoryName = null, dirty = true)
            }
        }
    }

    // ---------------- 账户 / 日期 / 备注 ----------------

    fun onAccountPicked(target: AccountTarget, accountId: Long) {
        if (form.value.saving) return
        form.update { snapshot ->
            when (target) {
                AccountTarget.ACCOUNT -> snapshot.copy(accountId = accountId, dirty = true)
                AccountTarget.FROM -> if (snapshot.toAccountId == accountId) {
                    // 选择与转入相同：两者互换，保证转账两端不同
                    snapshot.copy(accountId = accountId, toAccountId = snapshot.accountId, dirty = true)
                } else {
                    snapshot.copy(accountId = accountId, dirty = true)
                }
                AccountTarget.TO -> when {
                    snapshot.accountId == accountId -> if (snapshot.toAccountId != null) {
                        // 选择与转出相同：两者互换；仅有一个账户时保持原样，保存仍被拦截
                        snapshot.copy(toAccountId = accountId, accountId = snapshot.toAccountId, dirty = true)
                    } else {
                        snapshot
                    }
                    else -> snapshot.copy(toAccountId = accountId, dirty = true)
                }
            }
        }
    }

    fun setDate(epochDay: Long) {
        if (form.value.saving) return
        if (epochDay < DateUtil.MIN_SELECTABLE_EPOCH_DAY || epochDay > today) return
        form.update { snapshot ->
            // 日期切回今天且原时间晚于此刻：时间一并收敛到当前时刻
            val clampedTime = if (epochDay == today && snapshot.occurredTime != null && snapshot.occurredTime > nowMinute) {
                nowMinute
            } else {
                snapshot.occurredTime
            }
            if (snapshot.dateEpochDay == epochDay && snapshot.occurredTime == clampedTime) {
                snapshot
            } else {
                snapshot.copy(dateEpochDay = epochDay, occurredTime = clampedTime, dirty = true)
            }
        }
    }

    /** 设置时间（当天第几分钟）；今天的记录不能晚于当前时刻，超出则收敛到此刻。 */
    fun setTime(minuteOfDay: Int) {
        if (form.value.saving) return
        val normalized = minuteOfDay.coerceIn(0, DateUtil.MAX_MINUTE_OF_DAY)
        val clamped = if (form.value.dateEpochDay == today && normalized > nowMinute) nowMinute else normalized
        form.update { snapshot ->
            if (snapshot.occurredTime == clamped) snapshot else snapshot.copy(occurredTime = clamped, dirty = true)
        }
    }

    fun setNote(value: String) {
        if (form.value.saving) return
        val maxLength = TxnDraftValidator.MAX_NOTE_LENGTH
        val limited = if (value.length > maxLength) value.take(maxLength) else value
        form.update { snapshot ->
            if (snapshot.note == limited) snapshot else snapshot.copy(note = limited, dirty = true)
        }
    }

    // ---------------- 收据 ----------------

    /** 准备系统相机拍摄目标（FileProvider 授权 URI）。 */
    fun createCaptureTarget(): CaptureTarget = receiptStore.createCaptureTarget()

    /** 相机取消 / 启动失败：清理临时文件。 */
    fun discardCapture(tempPath: String) {
        receiptStore.discardCapture(tempPath)
    }

    /** 导入收据（相机拍摄结果或相册选图）：重编码为 WebP 后更新表单；失败提示重试。 */
    fun importReceipt(source: Uri) {
        if (form.value.saving || form.value.receiptImporting) return
        form.update { it.copy(receiptImporting = true) }
        viewModelScope.launch {
            val imported = receiptStore.importImage(source)
            if (imported == null) {
                form.update { it.copy(receiptImporting = false) }
                _events.emit(EditorEvent.Error(R.string.editor_receipt_failed))
                return@launch
            }
            val previous = form.value.receiptPath
            if (previous != null && previous != originalReceiptPath && previous != imported) {
                withContext(Dispatchers.IO) { receiptStore.delete(previous) }
            }
            form.update { it.copy(receiptPath = imported, receiptImporting = false, dirty = true) }
        }
    }

    /** 移除收据：本次新导入的立即删文件；原有收据等保存成功后由 [commitReceipt] 删除。 */
    fun removeReceipt() {
        if (form.value.saving || form.value.receiptImporting) return
        val current = form.value.receiptPath ?: return
        val pendingNew = current != originalReceiptPath
        form.update { it.copy(receiptPath = null, dirty = true) }
        if (pendingNew) {
            viewModelScope.launch(Dispatchers.IO) { receiptStore.delete(current) }
        }
    }

    /** 放弃本次记录（退出确认后调用）：清理本次新导入但尚未落库的收据文件，原有收据保留。 */
    fun abandon() {
        val current = form.value.receiptPath
        if (current != null && current != originalReceiptPath) {
            receiptStore.delete(current)
        }
    }

    private suspend fun commitReceipt() {
        val saved = form.value.receiptPath
        val original = originalReceiptPath
        if (original != null && original != saved) {
            withContext(Dispatchers.IO) { receiptStore.delete(original) }
        }
        originalReceiptPath = saved
    }

    // ---------------- 内联新建分类 / 账户 ----------------

    fun createCategory(rawName: String) {
        if (form.value.saving) return
        val type = when (form.value.type) {
            TxnType.INCOME -> CategoryType.INCOME
            else -> CategoryType.EXPENSE
        }
        viewModelScope.launch {
            when (val result = createCategoryUseCase(type, rawName)) {
                is CreateCategoryResult.Created -> {
                    form.update { it.copy(categoryId = result.category.id, pendingCategoryName = null, dirty = true) }
                    _events.emit(EditorEvent.CategoryCreated(result.category.id))
                }
                is CreateCategoryResult.Existing -> {
                    form.update { it.copy(categoryId = result.category.id, pendingCategoryName = null, dirty = true) }
                    _events.emit(EditorEvent.CategoryCreated(result.category.id))
                }
                is CreateCategoryResult.Invalid -> _events.emit(
                    EditorEvent.CategoryError(result.error.messageRes()),
                )
            }
        }
    }

    fun createAccount(rawName: String, accountType: AccountType, target: AccountTarget) {
        if (form.value.saving) return
        viewModelScope.launch {
            when (val result = createAccountUseCase(rawName, accountType)) {
                is CreateAccountResult.Created -> {
                    form.update { snapshot ->
                        when (target) {
                            AccountTarget.ACCOUNT -> snapshot.copy(accountId = result.account.id, dirty = true)
                            AccountTarget.FROM -> snapshot.copy(accountId = result.account.id, dirty = true)
                            AccountTarget.TO -> snapshot.copy(toAccountId = result.account.id, dirty = true)
                        }
                    }
                    _events.emit(EditorEvent.AccountCreated(target, result.account.id))
                }
                is CreateAccountResult.Invalid -> _events.emit(
                    EditorEvent.AccountError(
                        when (result.error) {
                            CreateAccountResult.Error.EMPTY_NAME -> R.string.editor_account_err_empty
                            CreateAccountResult.Error.NAME_TOO_LONG -> R.string.editor_account_err_long
                            CreateAccountResult.Error.DUPLICATE_NAME -> R.string.editor_account_err_dup
                            CreateAccountResult.Error.NO_LEDGER -> R.string.editor_account_err_failed
                        },
                    ),
                )
            }
        }
    }

    // ---------------- 语音记账（方案 6.14） ----------------

    /**
     * 按住说话开始：仅新增模式、非忙碌且离线引擎可用时启动；到 15 秒上限自动停止并等待最终结果。
     * 离线引擎不可用时只提示原因，不发起任何在线识别。
     */
    fun startVoiceListening() {
        if (voiceCapture.isActive) return
        val snapshot = form.value
        if (snapshot.saving || snapshot.receiptImporting || editingTxnId != null) return
        if (voiceAvailability.value != true) {
            _events.tryEmit(EditorEvent.Error(R.string.voice_error_unavailable))
            return
        }
        voiceCapture.start()
    }

    /** 松手：停止录音并等待引擎最终结果；超时未回调时用已有中间结果收尾（没有则提示没听清）。 */
    fun stopVoiceListening() = voiceCapture.stop()

    /** 取消本次按住说话（返回键 / 离开页面 / 点取消）：立即释放麦克风，不产生任何结果。 */
    fun cancelVoiceListening() = voiceCapture.cancel()

    /**
     * 提交语音转写文本：在本地规则引擎中解析为草稿（方案 6.14.3），随后**只预填记一笔页面**，
     * 不直接入账、也不弹直接确认卡片；用户核对（可修改任意字段）后点「保存」才真正写入流水。
     * - 解析成功（有唯一有效金额）：金额 / 类型 / 分类 / 账户 / 日期 / 备注全部预填，提示「请核对后保存」；
     * - 解析失败（无金额 / 多个金额 / 金额无效）：保留转写文字并预填其余槽位，金额留空，
     *   仅以 Snackbar 提示原因，不弹错误弹窗。
     */
    fun submitVoiceTranscript(text: String) {
        val raw = text.trim()
        if (raw.isEmpty()) return
        viewModelScope.launch {
            val draft = voiceTranscriptAnalyzer.analyze(raw, today)
            applyVoicePrefill(draft, raw, fallbackNoteToRaw = !draft.ready)
            if (draft.ready) {
                _events.emit(EditorEvent.Notice(R.string.voice_prefill_ready))
            } else {
                _events.emit(EditorEvent.Error(voiceAmountIssueMessageRes(draft.amountIssue)))
            }
        }
    }

    /** 把语音草稿除金额以外的槽位预填进表单；金额无效时表达式留空。 */
    private suspend fun applyVoicePrefill(draft: VoiceDraft, rawText: String, fallbackNoteToRaw: Boolean) {
        val type = draft.type
        val isTransfer = type == TxnType.TRANSFER
        val expectedCategoryType = if (type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        var categoryId: Long? = null
        var pendingName: String? = null
        var originalCategoryId: Long? = null
        if (!isTransfer) {
            when (val target = draft.category) {
                is VoiceCategoryTarget.Existing -> {
                    val category = categoryDao.getById(target.id)
                    if (category != null && !category.archived && category.type == expectedCategoryType) {
                        categoryId = category.id
                        originalCategoryId = category.id
                    }
                }

                is VoiceCategoryTarget.New -> {
                    pendingName = target.name
                }

                null -> Unit
            }
        }
        val base = form.value
        val accountsNow = uiState.value.accounts
        val chosenAccountId = draft.accountId
            ?.takeIf { id -> accountsNow.any { it.account.id == id } }
            ?: base.accountId
        val chosenToAccountId = if (isTransfer) {
            draft.toAccountId
                ?.takeIf { id -> id != chosenAccountId && accountsNow.any { it.account.id == id } }
                ?: base.toAccountId?.takeIf { it != chosenAccountId }
                ?: accountsNow.firstOrNull { it.account.id != chosenAccountId }?.account?.id
        } else {
            null
        }
        val note = when {
            draft.note.isNotBlank() -> draft.note
            fallbackNoteToRaw -> rawText.take(TxnDraftValidator.MAX_NOTE_LENGTH)
            else -> ""
        }
        val amountExpression = if (draft.ready && draft.amountCents != null) {
            Money.toPlainString(draft.amountCents)
        } else {
            ""
        }
        val date = draft.occurredOn.takeIf { it <= today } ?: today
        form.update {
            it.copy(
                type = type,
                expression = amountExpression,
                categoryId = if (isTransfer) null else categoryId,
                pendingCategoryName = if (isTransfer) null else pendingName,
                accountId = chosenAccountId,
                toAccountId = chosenToAccountId,
                dateEpochDay = date,
                occurredTime = if (date == today) nowMinute else null,
                note = note,
                receiptPath = null,
                receiptImporting = false,
                refundOfTxnId = null,
                refundOriginal = null,
                refundOriginalInvalid = false,
                voiceOrigin = true,
                voiceKeyword = if (isTransfer) "" else draft.keyword,
                voiceOriginalCategoryId = originalCategoryId,
                dirty = true,
                saving = false,
            )
        }
    }

    private fun CreateCategoryResult.Error.messageRes(): Int = when (this) {
        CreateCategoryResult.Error.EMPTY_NAME -> R.string.editor_category_err_empty
        CreateCategoryResult.Error.NAME_TOO_LONG -> R.string.editor_category_err_long
        CreateCategoryResult.Error.NAME_TAKEN_BY_ARCHIVED -> R.string.editor_category_err_archived
    }

    // ---------------- 保存 ----------------

    fun save() {
        val snapshot = form.value
        if (snapshot.saving) return
        // 未按 "=" 直接保存：表达式完整则自动求值一次（方案 3.3）
        val evaluated = Calculator.evaluate(snapshot.expression)
            ?: run { viewModelScope.launch { _events.emit(EditorEvent.Error(R.string.editor_error_amount)) }; return }

        val isTransfer = snapshot.type == TxnType.TRANSFER
        val categoryType = if (snapshot.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        form.update { it.copy(saving = true) }
        viewModelScope.launch {
            var finalCategoryId: Long? = if (isTransfer) null else snapshot.categoryId
            // 语音预填的「待新建分类」：保存时按内联新建规则创建（归一化重名复用）
            var usedPendingNew = false
            val pendingName = if (isTransfer) null else snapshot.pendingCategoryName
            if (!isTransfer && finalCategoryId == null && pendingName != null) {
                when (val created = createCategoryUseCase(categoryType, pendingName)) {
                    is CreateCategoryResult.Created -> {
                        finalCategoryId = created.category.id
                        usedPendingNew = true
                    }

                    is CreateCategoryResult.Existing -> {
                        finalCategoryId = created.category.id
                        usedPendingNew = true
                    }

                    is CreateCategoryResult.Invalid -> {
                        form.update { it.copy(saving = false) }
                        _events.emit(EditorEvent.Error(created.error.messageRes()))
                        return@launch
                    }
                }
            }
            val draft = TxnDraft(
                type = snapshot.type,
                amountCents = evaluated,
                categoryId = if (isTransfer) null else finalCategoryId,
                categoryType = if (isTransfer) null else categoryType,
                accountId = snapshot.accountId,
                toAccountId = if (isTransfer) snapshot.toAccountId else null,
                occurredOn = snapshot.dateEpochDay,
                note = snapshot.note,
                today = today,
                occurredTime = snapshot.occurredTime,
                receiptPath = snapshot.receiptPath,
                currentMinuteOfDay = nowMinute,
                refundOfTxnId = if (snapshot.type == TxnType.REFUND) snapshot.refundOfTxnId else null,
            )

            if (editingTxnId != null) {
                when (val result = updateTxnUseCase(editingTxnId, draft)) {
                    is UpdateTxnUseCase.Result.Success -> {
                        commitReceipt()
                        snapshot.accountId?.let { id -> runCatching { settingsRepository.setLastAccountId(id) } }
                        budgetAlertNotifier.checkAfterTxnSaved()
                        form.update {
                            it.copy(
                                saving = false,
                                categoryId = finalCategoryId ?: it.categoryId,
                                pendingCategoryName = null,
                            )
                        }
                        _events.emit(EditorEvent.Saved(result.txnId, evaluated, isEdit = true))
                    }

                    is UpdateTxnUseCase.Result.Invalid -> {
                        form.update { it.copy(saving = false) }
                        _events.emit(EditorEvent.Error(result.error.messageRes()))
                    }
                }
            } else {
                when (val result = addTxnUseCase(draft)) {
                    is AddTxnUseCase.Result.Success -> {
                        commitReceipt()
                        snapshot.accountId?.let { id -> runCatching { settingsRepository.setLastAccountId(id) } }
                        budgetAlertNotifier.checkAfterTxnSaved()
                        // 语音纠错学习：关键词非空、最终有分类且用户改选了分类（非沿用语音新建分类）时写入 voice_alias
                        if (snapshot.voiceOrigin && !isTransfer) {
                            val keyword = snapshot.voiceKeyword
                            val chosenId = finalCategoryId
                            if (keyword.isNotEmpty() && chosenId != null && !usedPendingNew &&
                                chosenId != snapshot.voiceOriginalCategoryId
                            ) {
                                runCatching { recordVoiceAliasUseCase(keyword, chosenId) }
                            }
                        }
                        form.update {
                            it.copy(
                                saving = false,
                                categoryId = finalCategoryId ?: it.categoryId,
                                pendingCategoryName = null,
                            )
                        }
                        _events.emit(
                            EditorEvent.Saved(
                                txnId = result.txnId,
                                amountCents = evaluated,
                                isEdit = false,
                                viaVoice = snapshot.voiceOrigin,
                            ),
                        )
                    }

                    is AddTxnUseCase.Result.Invalid -> {
                        form.update { it.copy(saving = false) }
                        _events.emit(EditorEvent.Error(result.error.messageRes()))
                    }
                }
            }
        }
    }

    private fun TxnValidationError.messageRes(): Int = when (this) {
        TxnValidationError.UNSUPPORTED_TYPE -> R.string.editor_error_unsupported
        TxnValidationError.AMOUNT -> R.string.editor_error_amount
        TxnValidationError.CATEGORY_REQUIRED -> R.string.editor_error_category_required
        TxnValidationError.CATEGORY_TYPE_MISMATCH -> R.string.editor_error_category_mismatch
        TxnValidationError.ACCOUNT_REQUIRED -> R.string.editor_error_account
        TxnValidationError.TRANSFER_SAME_ACCOUNT -> R.string.editor_error_same_account
        TxnValidationError.FUTURE_DATE -> R.string.editor_error_future
        TxnValidationError.NOTE_TOO_LONG -> R.string.editor_error_note
        TxnValidationError.NO_LEDGER -> R.string.editor_error_no_ledger
        TxnValidationError.TXN_NOT_FOUND -> R.string.editor_error_txn_missing
        TxnValidationError.TIME_RANGE -> R.string.editor_error_time
        TxnValidationError.FUTURE_TIME -> R.string.editor_error_future_time
        TxnValidationError.REFUND_ORIGINAL_INVALID -> R.string.editor_error_refund_original
        TxnValidationError.REFUND_EXCEEDS_ORIGINAL -> R.string.editor_error_refund_exceeds
        TxnValidationError.REFUND_DATE_BEFORE_ORIGINAL -> R.string.editor_error_refund_date
    }

    override fun onCleared() {
        voiceCapture.release()
        super.onCleared()
    }

    companion object {
        /** 与 AppRoute.Editor 的属性名保持一致（类型安全路由参数键） */
        const val ARG_TXN_ID = "txnId"

        /** 从原支出发起退款的原支出 id（与 AppRoute.Editor.refundOfTxnId 同名） */
        const val ARG_REFUND_OF = "refundOfTxnId"

        /** 路由传入的语音转写文本（与 AppRoute.Editor.voiceText 同名） */
        const val ARG_VOICE_TEXT = "voiceText"

        /** 最近常用统计窗口：近 90 天；其中近 30 天每笔记 3 分、更早每笔记 1 分。 */
        const val RECENT_WINDOW_DAYS = 89L
        const val RECENT_WEIGHT_WINDOW_DAYS = 29L
        const val RECENT_MAX = 4

        /** 最近备注词条上限（按频次） */
        const val RECENT_NOTES_LIMIT = 6
    }
}
