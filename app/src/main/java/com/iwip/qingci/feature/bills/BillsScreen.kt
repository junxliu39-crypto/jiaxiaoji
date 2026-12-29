package com.iwip.qingci.feature.bills

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.LocalQingciPalette
import com.iwip.qingci.core.designsystem.theme.QingciTheme
import com.iwip.qingci.core.designsystem.theme.adaptiveCustomColor
import com.iwip.qingci.core.designsystem.theme.parseHexColor
import com.iwip.qingci.core.designsystem.theme.semanticColors
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.domain.model.BillDayGroup
import com.iwip.qingci.domain.model.BillGrouper
import com.iwip.qingci.domain.model.BillItem
import com.iwip.qingci.domain.model.BillSearchSummary
import com.iwip.qingci.domain.model.BillsFilter
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.model.compatibleCategoryType
import com.iwip.qingci.feature.voice.VoiceListeningOverlay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** 记一笔 / 编辑保存后回传首页的一次性结果。 */
private data class PendingSaved(
    val txnId: Long,
    val amountCents: Long,
    val isEdit: Boolean,
    val viaVoice: Boolean,
)

// 200% 字体缩放下，关键数字在可用宽度内逐级缩小而不是被裁切（与统计页口径一致）
private val HeroAmountAutoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 28.sp, stepSize = 1.sp)
private val MiniStatAutoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val LedgerNameAutoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp, stepSize = 1.sp)
private val RowAmountAutoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val MonthLabelAutoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val DaySummaryAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 11.sp, stepSize = 1.sp)
private val FilterButtonAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 1.sp)
private val SearchPlaceholderAutoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 1.sp)
private val MonthCellAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val VoiceFabTextAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 1.sp)

/**
 * 明细首页（方案 6.2）：
 * - 顶部账本名 + 月份切换（左右箭头，上限本月；点月份弹年月选择器，可一键回到本月）；
 * - 月度汇总卡（支出已扣退款、收入、结余）；
 * - 按月整体加载流水，LazyColumn 按日分组：日期组头（今天/昨天/M月d日 周x）+ 当日支出·收入小计 + 卡片行；
 * - 行内展示分类图标、分类名（退款带「退」标）、备注 · 账户（转账为 转出 → 转入）与按类型着色的金额；
 * - 左滑删除（软删除 → Snackbar「已删除｜撤销」→ 恢复），点击进入编辑（复用记一笔）；
 * - 新增保存回传后「已记一笔｜撤销」；编辑保存回传后「已更新」；
 * - 空状态：本月显示「还没有记录」+ 记一笔按钮，往月显示「YYYY年M月没有记录」。
 */
@Composable
fun BillsScreen(
    viewModel: BillsViewModel = hiltViewModel(),
    onAddClick: () -> Unit = {},
    /** 首页按住说话识别并解析清楚后回调识别文本，由导航层跳转记一笔页预填（不直接入账）。 */
    onVoiceRecognized: (String) -> Unit = {},
    onTxnClick: (Long) -> Unit = {},
    onStatsClick: () -> Unit = {},
    onBudgetClick: () -> Unit = {},
    onMineClick: () -> Unit = {},
    onManageLedgers: () -> Unit = {},
    onBackupClick: () -> Unit = {},
    savedTxnId: Long = -1L,
    savedTxnAmount: Long = 0L,
    savedIsEdit: Boolean = false,
    savedViaVoice: Boolean = false,
    onSavedResultConsumed: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val voice by viewModel.voiceState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 首页按住说话（v2.25）：仅首次按住无权限时申请 RECORD_AUDIO；拒绝不影响手动记账
    val recordPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                resources.getString(
                    if (granted) R.string.voice_permission_granted_hint else R.string.voice_error_permission,
                ),
            )
        }
    }

    // 语音事件：解析清楚 → 跳记一笔预填；解析不清楚 / 引擎异常 → 留在首页提示原因
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is BillsEvent.VoiceReady -> onVoiceRecognized(event.text)
                is BillsEvent.Message -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(resources.getString(event.messageRes))
                }
            }
        }
    }

    // 保存结果先落入本地待处理状态并立即消费 SavedStateHandle，避免重复提示；
    // 用 remember（非 saveable）：离开首页即丢弃，回到首页不会重放旧 Snackbar。
    var pendingSaved by remember { mutableStateOf<PendingSaved?>(null) }
    var showMonthPicker by rememberSaveable { mutableStateOf(false) }
    var showLedgerSheet by rememberSaveable { mutableStateOf(false) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    // 搜索框文本本地保存并同步到 ViewModel，避免 StateFlow 往返导致输入法光标跳动
    var keywordInput by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(keywordInput) { viewModel.setKeyword(keywordInput) }

    LaunchedEffect(savedTxnId, savedTxnAmount, savedIsEdit, savedViaVoice) {
        if (savedTxnId > 0) {
            pendingSaved = PendingSaved(savedTxnId, savedTxnAmount, savedIsEdit, savedViaVoice)
            onSavedResultConsumed()
        }
    }

    LaunchedEffect(pendingSaved) {
        val saved = pendingSaved ?: return@LaunchedEffect
        if (saved.isEdit) {
            snackbarHostState.showSnackbar(
                resources.getString(R.string.bills_updated_message, Money.format(saved.amountCents)),
            )
        } else {
            val result = snackbarHostState.showSnackbar(
                message = resources.getString(R.string.bills_saved_message, Money.format(saved.amountCents)),
                actionLabel = resources.getString(R.string.bills_saved_undo),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                // 语音确认 / 语音预填保存：即时撤销为物理删除；普通新增：软删除进回收站
                val undone = if (saved.viaVoice) {
                    viewModel.undoVoiceTxn(saved.txnId)
                } else {
                    viewModel.deleteTxn(saved.txnId)
                }
                val feedback = if (undone) R.string.bills_undo_done else R.string.bills_undo_failed
                snackbarHostState.showSnackbar(resources.getString(feedback))
            }
        }
        pendingSaved = null
    }

    val deleteItem: (BillItem) -> Unit = { item ->
        scope.launch {
            if (viewModel.deleteTxn(item.id)) {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.bills_deleted_message, Money.format(item.amount)),
                    actionLabel = resources.getString(R.string.bills_saved_undo),
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    val restored = viewModel.restoreTxn(item.id)
                    val feedback = if (restored) R.string.bills_undo_done else R.string.bills_undo_failed
                    snackbarHostState.showSnackbar(resources.getString(feedback))
                }
            } else {
                snackbarHostState.showSnackbar(resources.getString(R.string.bills_undo_failed))
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            // 语音记账入口（v2.25）：长按说话（按下开始录音、说完松手），识别并解析清楚后
            // 才跳转记一笔页预填，用户核对后点「保存」才入账；不直接入账、不自动开始会话。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val voiceFabDesc = stringResource(R.string.bills_voice_fab_desc)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (voice.listening || voice.finishing) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.startVoiceListening()
                                        val released = tryAwaitRelease()
                                        if (released) {
                                            viewModel.stopVoiceListening()
                                        } else {
                                            viewModel.cancelVoiceListening()
                                        }
                                    } else {
                                        recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                            )
                        }
                        .semantics(mergeDescendants = true) {
                            contentDescription = voiceFabDesc
                            role = Role.Button
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = QingciIcons.of("mic"),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = stringResource(R.string.bills_voice_fab),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            autoSize = VoiceFabTextAutoSize,
                        )
                    }
                }
                FloatingActionButton(
                    onClick = onAddClick,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = QingciIcons.of("plus"),
                        contentDescription = stringResource(R.string.bills_fab_desc),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        },
    ) { innerPadding ->
        when (val current = state) {
            BillsUiState.Loading -> LoadingContent(Modifier.padding(innerPadding))
            is BillsUiState.Content -> BillsContent(
                state = current,
                onAddClick = onAddClick,
                onTxnClick = onTxnClick,
                onStatsClick = onStatsClick,
                onBudgetClick = onBudgetClick,
                onMineClick = onMineClick,
                onDelete = deleteItem,
                onPrevMonth = viewModel::prevMonth,
                onNextMonth = viewModel::nextMonth,
                onMonthClick = { showMonthPicker = true },
                onLedgerClick = { showLedgerSheet = true },
                modifier = Modifier.padding(innerPadding),
                onBackupBannerClick = onBackupClick,
                onBackupBannerDismiss = viewModel::dismissBackupReminder,
                keyword = keywordInput,
                onKeywordChange = { keywordInput = it },
                onOpenFilter = { showFilterSheet = true },
                onClearAll = {
                    keywordInput = ""
                    viewModel.clearAllFilters()
                },
                onClearType = viewModel::clearType,
                onClearCategory = viewModel::clearCategory,
                onClearAccount = viewModel::clearAccount,
                onClearDateRange = viewModel::clearDateRange,
                onClearAmountRange = viewModel::clearAmountRange,
                onClearKeyword = {
                    keywordInput = ""
                    viewModel.clearKeyword()
                },
            )
        }
    }
        if (voice.listening || voice.finishing) {
            VoiceListeningOverlay(
                voice = voice,
                onCancel = viewModel::cancelVoiceListening,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    val content = state as? BillsUiState.Content
    if (showMonthPicker && content != null) {
        YearMonthPickerDialog(
            initial = content.month,
            currentMonth = content.currentMonth,
            minMonth = DateUtil.MIN_MONTH,
            onDismiss = { showMonthPicker = false },
            onPick = { ym ->
                viewModel.selectMonth(ym)
                showMonthPicker = false
            },
        )
    }
    if (showLedgerSheet && content != null) {
        LedgerSwitchSheet(
            ledgers = content.ledgers,
            onSelect = { ledgerId ->
                viewModel.selectLedger(ledgerId)
                showLedgerSheet = false
            },
            onManage = {
                showLedgerSheet = false
                onManageLedgers()
            },
            onDismiss = { showLedgerSheet = false },
        )
    }
    if (showFilterSheet && content != null) {
        BillFilterSheet(
            initial = content.filter,
            categories = content.filterCategories,
            accounts = content.filterAccounts,
            today = content.today,
            onDismiss = { showFilterSheet = false },
            onApply = { applied ->
                viewModel.applyAdvancedFilter(applied)
                showFilterSheet = false
            },
        )
    }
}

@Composable
private fun LoadingContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.bills_loading),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BillsContent(
    state: BillsUiState.Content,
    onAddClick: () -> Unit,
    onTxnClick: (Long) -> Unit,
    onDelete: (BillItem) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onMonthClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLedgerClick: () -> Unit = {},
    onStatsClick: () -> Unit = {},
    onBudgetClick: () -> Unit = {},
    onMineClick: () -> Unit = {},
    onBackupBannerClick: () -> Unit = {},
    onBackupBannerDismiss: () -> Unit = {},
    keyword: String = state.filter.trimmedKeyword,
    onKeywordChange: (String) -> Unit = {},
    onOpenFilter: () -> Unit = {},
    onClearAll: () -> Unit = {},
    onClearType: () -> Unit = {},
    onClearCategory: () -> Unit = {},
    onClearAccount: () -> Unit = {},
    onClearDateRange: () -> Unit = {},
    onClearAmountRange: () -> Unit = {},
    onClearKeyword: () -> Unit = {},
) {
    Column(modifier.fillMaxSize()) {
        // 顶部：账本名 + 「统计」「预算」「我的」入口
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 6.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ledgerSwitchLabel = stringResource(R.string.bills_a11y_ledger_switch, state.ledgerName)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onLedgerClick)
                    .clearAndSetSemantics { contentDescription = ledgerSwitchLabel }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.ledgerName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    autoSize = LedgerNameAutoSize,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = QingciIcons.of("chev-down"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onStatsClick, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = QingciIcons.of("pie"),
                    contentDescription = stringResource(R.string.stats_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(onClick = onBudgetClick, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = QingciIcons.of("target"),
                    contentDescription = stringResource(R.string.budget_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(onClick = onMineClick, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = QingciIcons.of("user"),
                    contentDescription = stringResource(R.string.mine_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        SearchFilterRow(
            keyword = keyword,
            onKeywordChange = onKeywordChange,
            advancedCount = state.filter.advancedCount,
            onOpenFilter = onOpenFilter,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 4.dp),
        )

        if (state.isFiltering) {
            // 搜索 / 筛选模式：隐藏月份切换与月度汇总，改为结果汇总卡 + 条件 Chip（方案 6.11）
            val summary = state.searchSummary ?: BillSearchSummary(0, 0L, 0L)
            SearchSummaryCard(
                summary = summary,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
            )
            ActiveFilterChips(
                filter = state.filter,
                categories = state.filterCategories,
                accounts = state.filterAccounts,
                today = state.today,
                onClearKeyword = onClearKeyword,
                onClearType = onClearType,
                onClearCategory = onClearCategory,
                onClearAccount = onClearAccount,
                onClearDateRange = onClearDateRange,
                onClearAmountRange = onClearAmountRange,
                onClearAll = onClearAll,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        } else {
            MonthSwitcher(
                month = state.month,
                canGoNext = !state.isCurrentMonth,
                onPrev = onPrevMonth,
                onNext = onNextMonth,
                onPick = onMonthClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            )

            SummaryCard(
                state = state,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 12.dp),
            )

            if (state.showBackupReminder) {
                BackupReminderBanner(
                    onAction = onBackupBannerClick,
                    onDismiss = onBackupBannerDismiss,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                )
            }
        }

        if (state.groups.isEmpty()) {
            if (state.isFiltering) {
                EmptySearchResults(onClearAll = onClearAll, modifier = Modifier.weight(1f))
            } else {
                EmptyBills(state = state, onAddClick = onAddClick, modifier = Modifier.weight(1f))
            }
        } else {
            BillList(
                groups = state.groups,
                today = state.today,
                onTxnClick = onTxnClick,
                onDelete = onDelete,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
        // 给居中 FAB 留出空间
        Spacer(Modifier.height(76.dp))
    }
}

/**
 * 备份提醒条（方案 6.12）：超过 30 天未成功导出 / 备份且用户未关闭时显示在列表上方；
 * 点「去备份」进入设置页，「×」关闭后 7 天内不再出现。
 */
@Composable
private fun BackupReminderBanner(
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(start = 14.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = QingciIcons.of("bell"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.bills_backup_banner_text),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAction) {
            Text(
                text = stringResource(R.string.bills_backup_banner_action),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = QingciIcons.of("x"),
                contentDescription = stringResource(R.string.bills_backup_banner_dismiss),
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/** 月份切换器：‹ 居中月份（可点选年月） ›；已在当月时右箭头禁用。 */
@Composable
private fun MonthSwitcher(    month: YearMonth,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = QingciIcons.of("chev-left"),
                contentDescription = stringResource(R.string.bills_month_prev),
                tint = content,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        val pickLabel = stringResource(R.string.bills_a11y_month_pick, DateUtil.formatMonth(month))
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClick = onPick)
                .clearAndSetSemantics { contentDescription = pickLabel }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = DateUtil.formatMonth(month),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                autoSize = MonthLabelAutoSize,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = QingciIcons.of("chev-down"),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onNext, enabled = canGoNext, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = QingciIcons.of("chev-right"),
                contentDescription = stringResource(R.string.bills_month_next),
                tint = content.copy(alpha = if (canGoNext) 1f else 0.3f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BillList(
    groups: List<BillDayGroup>,
    today: Long,
    onTxnClick: (Long) -> Unit,
    onDelete: (BillItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 0.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(items = groups, key = { it.epochDay }) { group ->
            DaySection(
                group = group,
                today = today,
                onTxnClick = onTxnClick,
                onDelete = onDelete,
            )
        }
    }
}

@Composable
private fun DaySection(
    group: BillDayGroup,
    today: Long,
    onTxnClick: (Long) -> Unit,
    onDelete: (BillItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        DayHeader(
            group = group,
            today = today,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .padding(top = 12.dp, bottom = 6.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            group.items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 61.dp, end = 14.dp),
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                // 按流水 id 绑定组合位置：删除 / 撤销恢复后不错位复用左滑状态
                key(item.id) {
                    SwipeTxnRow(
                        item = item,
                        onClick = { onTxnClick(item.id) },
                        onDelete = { onDelete(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DayHeader(group: BillDayGroup, today: Long, modifier: Modifier = Modifier) {
    val parts = buildList {
        if (group.expenseTotal != 0L) {
            add(stringResource(R.string.bills_day_expense, Money.format(group.expenseTotal)))
        }
        if (group.incomeTotal != 0L) {
            add(stringResource(R.string.bills_day_income, Money.format(group.incomeTotal)))
        }
    }
    val heading = DateUtil.formatDayHeading(group.epochDay, today)
    val summary = parts.joinToString(" · ")
    val spoken = BillsA11y.dayLabel(heading, parts)
    val largeFont = BillsA11y.isLargeFont(LocalDensity.current.fontScale)
    val headingStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    val summaryStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
    val summaryColor = LocalQingciPalette.current.textTertiary
    val container = modifier.clearAndSetSemantics { contentDescription = spoken }
    if (largeFont && summary.isNotEmpty()) {
        // 200% 字体：日期与小计上下两行，避免同一行互相挤压
        Column(modifier = container) {
            Text(
                text = heading,
                style = headingStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = summary,
                style = summaryStyle,
                color = summaryColor,
            )
        }
    } else {
        Row(modifier = container, verticalAlignment = Alignment.Bottom) {
            Text(
                text = heading,
                style = headingStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Spacer(Modifier.weight(1f))
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    style = summaryStyle,
                    color = summaryColor,
                    maxLines = 1,
                    autoSize = DaySummaryAutoSize,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeTxnRow(
    item: BillItem,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        onDismiss = { direction ->
            if (direction == SwipeToDismissBoxValue.EndToStart) onDelete()
        },
        backgroundContent = { SwipeDeleteBackground() },
    ) {
        TxnRowContent(item = item, onClick = onClick, onDelete = onDelete)
    }
}

@Composable
private fun SwipeDeleteBackground() {
    val danger = MaterialTheme.colorScheme.error
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(danger),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            modifier = Modifier.padding(end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = QingciIcons.of("trash"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.bills_swipe_delete),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onError,
            )
        }
    }
}

@Composable
private fun TxnRowContent(item: BillItem, onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    val primary = MaterialTheme.colorScheme.primary
    val semantic = MaterialTheme.semanticColors
    val isDark = LocalQingciPalette.current.isDark
    val isTransfer = item.type == TxnType.TRANSFER

    val title = if (isTransfer) {
        stringResource(R.string.bills_transfer_title)
    } else {
        item.categoryName ?: stringResource(R.string.bills_category_unknown)
    }
    val iconName = if (isTransfer) "swap" else item.categoryIcon
    val tint = if (isTransfer) {
        semantic.transfer
    } else {
        adaptiveCustomColor(parseHexColor(item.categoryColor, primary), isDark)
    }
    val subtitle = buildList {
        item.note.takeIf { it.isNotBlank() }?.let(::add)
        if (isTransfer) {
            add("${item.accountName.orEmpty()} → ${item.toAccountName.orEmpty()}")
        } else {
            item.accountName?.takeIf { it.isNotBlank() }?.let(::add)
        }
    }.joinToString(" · ")

    val amountText: String
    val amountColor: Color
    when (item.type) {
        TxnType.EXPENSE -> {
            amountText = "-" + Money.format(item.amount)
            amountColor = semantic.expense
        }
        TxnType.INCOME -> {
            amountText = "+" + Money.format(item.amount)
            amountColor = semantic.income
        }
        TxnType.REFUND -> {
            amountText = "+" + Money.format(item.amount)
            amountColor = semantic.refund
        }
        TxnType.TRANSFER -> {
            amountText = Money.format(item.amount)
            amountColor = semantic.transfer
        }
    }

    val spoken = BillsA11y.rowLabel(
        title = title,
        subtitle = subtitle,
        amount = amountText,
        refundBadge = if (item.type == TxnType.REFUND) {
            stringResource(R.string.bills_a11y_refund_badge)
        } else {
            null
        },
    )
    val editLabel = stringResource(R.string.bills_a11y_row_edit)
    val deleteLabel = stringResource(R.string.bills_a11y_delete)
    val currentOnDelete by rememberUpdatedState(onDelete)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 前景必须自带不透明底色：SwipeToDismissBox 的 backgroundContent（红色「删除」）始终铺在内容下面，
            // 若此处透明，未滑动时红色底与删除文案就会透出来，和金额 / 备注叠在一起
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClickLabel = editLabel, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                val delete = currentOnDelete
                if (delete != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(deleteLabel) {
                            delete()
                            true
                        },
                    )
                }
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(iconName),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.type == TxnType.REFUND) {
                    Spacer(Modifier.width(5.dp))
                    RefundTag()
                }
            }
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = amountText,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = amountColor,
            maxLines = 1,
            autoSize = RowAmountAutoSize,
            modifier = Modifier.widthIn(max = 128.dp),
        )
    }
}

@Composable
private fun RefundTag() {
    val color = MaterialTheme.semanticColors.refund
    Text(
        text = stringResource(R.string.bills_tag_refund),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, color, RoundedCornerShape(4.dp))
            .padding(horizontal = 3.dp),
    )
}

@Composable
private fun SummaryCard(state: BillsUiState.Content, modifier: Modifier = Modifier) {
    val semantic = MaterialTheme.semanticColors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(semantic.heroStart, semantic.heroEnd)))
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column {
            Text(
                text = stringResource(R.string.bills_expense_this_month),
                style = MaterialTheme.typography.labelMedium,
                color = semantic.onHero.copy(alpha = 0.82f),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = Money.format(state.expenseTotal),
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = semantic.onHero,
                maxLines = 1,
                autoSize = HeroAmountAutoSize,
            )
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                SummaryMiniStat(
                    label = stringResource(R.string.bills_income),
                    value = Money.format(state.incomeTotal),
                    color = semantic.onHero,
                    modifier = Modifier.weight(1f),
                )
                SummaryMiniStat(
                    label = stringResource(R.string.bills_balance),
                    value = Money.format(state.balance),
                    color = semantic.onHero,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SummaryMiniStat(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.78f),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = color,
            maxLines = 1,
            autoSize = MiniStatAutoSize,
        )
    }
}

@Composable
private fun EmptyBills(
    state: BillsUiState.Content,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CoinMark(Modifier.size(92.dp))
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (state.isCurrentMonth) {
                stringResource(R.string.bills_empty_title)
            } else {
                stringResource(R.string.bills_empty_title_past, DateUtil.formatMonth(state.month))
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (state.isCurrentMonth) R.string.bills_empty_subtitle else R.string.bills_empty_subtitle_past,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        if (state.isCurrentMonth) {
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(role = Role.Button, onClick = onAddClick)
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.bills_empty_add),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** 搜索框 + 高级筛选按钮（明细页搜索筛选入口，方案 6.11）。 */
@Composable
private fun SearchFilterRow(
    keyword: String,
    onKeywordChange: (String) -> Unit,
    advancedCount: Int,
    onOpenFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .padding(start = 12.dp, end = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = QingciIcons.of("search"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (keyword.isEmpty()) {
                    Text(
                        text = stringResource(R.string.bills_search_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        maxLines = 1,
                        autoSize = SearchPlaceholderAutoSize,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                BasicTextField(
                    value = keyword,
                    onValueChange = onKeywordChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onBackground,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (keyword.isNotEmpty()) {
                IconButton(
                    onClick = { onKeywordChange("") },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = QingciIcons.of("x"),
                        contentDescription = stringResource(R.string.bills_search_clear_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        val active = advancedCount > 0
        val shape = RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .widthIn(max = 140.dp)
                .defaultMinSize(minHeight = 48.dp)
                .clip(shape)
                .background(
                    if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                )
                .border(
                    1.dp,
                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape,
                )
                .clickable(role = Role.Button, onClick = onOpenFilter)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (active) {
                    stringResource(R.string.bills_filter_button_count, advancedCount)
                } else {
                    stringResource(R.string.bills_filter_button)
                },
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                autoSize = FilterButtonAutoSize,
            )
        }
    }
}

/** 搜索 / 筛选模式下的结果汇总卡（方案 6.11：共 N 笔，支出已扣退款，收入只算收入）。 */
@Composable
private fun SearchSummaryCard(summary: BillSearchSummary, modifier: Modifier = Modifier) {
    val semantic = MaterialTheme.semanticColors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(semantic.heroStart, semantic.heroEnd)))
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Column {
            Text(
                text = stringResource(R.string.bills_search_summary_title, summary.count),
                style = MaterialTheme.typography.labelMedium,
                color = semantic.onHero.copy(alpha = 0.82f),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.bills_search_summary_expense),
                style = MaterialTheme.typography.labelSmall,
                color = semantic.onHero.copy(alpha = 0.72f),
            )
            Text(
                text = Money.format(summary.expenseTotal),
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = semantic.onHero,
                maxLines = 1,
                autoSize = HeroAmountAutoSize,
            )
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                SummaryMiniStat(
                    label = stringResource(R.string.bills_income),
                    value = Money.format(summary.incomeTotal),
                    color = semantic.onHero,
                    modifier = Modifier.weight(1f),
                )
                SummaryMiniStat(
                    label = stringResource(R.string.bills_balance),
                    value = Money.format(summary.balance),
                    color = semantic.onHero,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 已启用筛选条件 Chip 行：点击单个 Chip 移除该条件，末尾「清空」一键清空全部。 */
@Composable
private fun ActiveFilterChips(
    filter: BillsFilter,
    categories: List<FilterCategoryOption>,
    accounts: List<FilterAccountOption>,
    today: Long,
    onClearKeyword: () -> Unit,
    onClearType: () -> Unit,
    onClearCategory: () -> Unit,
    onClearAccount: () -> Unit,
    onClearDateRange: () -> Unit,
    onClearAmountRange: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val startDay = filter.startDay
    val endDay = filter.endDay
    val minAmount = filter.minAmount
    val maxAmount = filter.maxAmount
    val dateLabel = when {
        startDay != null && endDay != null -> stringResource(
            R.string.bills_filter_chip_date_range,
            DateUtil.formatShortDate(startDay, today),
            DateUtil.formatShortDate(endDay, today),
        )
        startDay != null -> stringResource(
            R.string.bills_filter_chip_date_from,
            DateUtil.formatShortDate(startDay, today),
        )
        endDay != null -> stringResource(
            R.string.bills_filter_chip_date_to,
            DateUtil.formatShortDate(endDay, today),
        )
        else -> null
    }
    val amountLabel = when {
        minAmount != null && maxAmount != null -> stringResource(
            R.string.bills_filter_chip_amount_range,
            Money.format(minAmount),
            Money.format(maxAmount),
        )
        minAmount != null -> stringResource(R.string.bills_filter_chip_amount_min, Money.format(minAmount))
        maxAmount != null -> stringResource(R.string.bills_filter_chip_amount_max, Money.format(maxAmount))
        else -> null
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (filter.hasKeyword) {
            FilterConditionChip(
                label = stringResource(R.string.bills_filter_chip_keyword, filter.trimmedKeyword),
                onRemove = onClearKeyword,
            )
        }
        filter.type?.let { type ->
            FilterConditionChip(
                label = stringResource(R.string.bills_filter_chip_type, stringResource(type.filterLabelRes())),
                onRemove = onClearType,
            )
        }
        filter.categoryId?.let { categoryId ->
            val name = categories.firstOrNull { it.id == categoryId }?.name
                ?: stringResource(R.string.bills_category_unknown)
            FilterConditionChip(
                label = stringResource(R.string.bills_filter_chip_category, name),
                onRemove = onClearCategory,
            )
        }
        filter.accountId?.let { accountId ->
            val name = accounts.firstOrNull { it.id == accountId }?.name
                ?: stringResource(R.string.bills_category_unknown)
            FilterConditionChip(
                label = stringResource(R.string.bills_filter_chip_account, name),
                onRemove = onClearAccount,
            )
        }
        if (dateLabel != null) {
            FilterConditionChip(
                label = stringResource(R.string.bills_filter_chip_date, dateLabel),
                onRemove = onClearDateRange,
            )
        }
        if (amountLabel != null) {
            FilterConditionChip(label = amountLabel, onRemove = onClearAmountRange)
        }
        val chipShape = RoundedCornerShape(24.dp)
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(chipShape)
                .border(1.dp, MaterialTheme.colorScheme.primary, chipShape)
                .clickable(role = Role.Button, onClick = onClearAll)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.bills_filter_clear_all),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FilterConditionChip(label: String, onRemove: () -> Unit) {
    val removeLabel = stringResource(R.string.bills_filter_clear_condition_desc)
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            .clickable(onClickLabel = removeLabel, role = Role.Button, onClick = onRemove)
            .padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = QingciIcons.of("x"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
            modifier = Modifier.size(12.dp),
        )
    }
}

/** 筛选无结果空状态：提供「清空筛选」快捷按钮回到按月明细。 */
@Composable
private fun EmptySearchResults(onClearAll: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CoinMark(Modifier.size(92.dp))
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.bills_filter_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.bills_filter_empty_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primary)
                .clickable(role = Role.Button, onClick = onClearAll)
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 22.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.bills_filter_empty_clear),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private enum class DateTarget { START, END }

/** 金额输入过滤：仅保留数字与一个小数点，整数最多 9 位、小数最多 2 位（与记一笔金额上限一致）。 */
private fun sanitizeAmountInput(input: String): String {
    val filtered = input.filter { it.isDigit() || it == '.' }
    val dot = filtered.indexOf('.')
    return if (dot < 0) {
        filtered.take(9)
    } else {
        val intPart = filtered.substring(0, dot).take(9).ifEmpty { "0" }
        val fracPart = filtered.substring(dot + 1).take(2)
        "$intPart.$fracPart"
    }
}

private fun TxnType.filterLabelRes(): Int = when (this) {
    TxnType.EXPENSE -> R.string.editor_type_expense
    TxnType.INCOME -> R.string.editor_type_income
    TxnType.TRANSFER -> R.string.editor_type_transfer
    TxnType.REFUND -> R.string.editor_type_refund
}

/**
 * 高级筛选底部弹层（方案 6.11）：类型 / 分类 / 账户 / 日期区间 / 金额区间，组合条件在弹层内编辑为草稿，
 * 点「查看结果」应用到明细页；「重置」只清空高级条件（保留搜索框关键词）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BillFilterSheet(
    initial: BillsFilter,
    categories: List<FilterCategoryOption>,
    accounts: List<FilterAccountOption>,
    today: Long,
    onDismiss: () -> Unit,
    onApply: (BillsFilter) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember { mutableStateOf(initial) }
    var minText by remember { mutableStateOf(initial.minAmount?.let { Money.toPlainString(it) } ?: "") }
    var maxText by remember { mutableStateOf(initial.maxAmount?.let { Money.toPlainString(it) } ?: "") }
    var dateTarget by remember { mutableStateOf<DateTarget?>(null) }

    val selectedCategoryType = categories.firstOrNull { it.id == draft.categoryId }?.type
    val visibleCategories = when (val type = draft.type) {
        TxnType.TRANSFER -> emptyList()
        null -> categories
        else -> categories.filter { it.type == type.compatibleCategoryType() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.bills_filter_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(14.dp))

            FilterSection(title = stringResource(R.string.bills_filter_section_type)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterOptionChip(
                        label = stringResource(R.string.bills_filter_type_all),
                        selected = draft.type == null,
                        onClick = { draft = draft.withType(null, selectedCategoryType) },
                    )
                    listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER, TxnType.REFUND).forEach { type ->
                        FilterOptionChip(
                            label = stringResource(type.filterLabelRes()),
                            selected = draft.type == type,
                            onClick = {
                                val next = if (draft.type == type) null else type
                                draft = draft.withType(next, selectedCategoryType)
                            },
                        )
                    }
                }
            }

            FilterSection(title = stringResource(R.string.bills_filter_section_category)) {
                when {
                    draft.type == TxnType.TRANSFER -> Text(
                        text = stringResource(R.string.bills_filter_transfer_no_category),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    visibleCategories.isEmpty() -> Text(
                        text = stringResource(R.string.bills_filter_no_categories),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        visibleCategories.forEach { category ->
                            FilterCategoryChip(
                                category = category,
                                selected = draft.categoryId == category.id,
                                onClick = {
                                    draft = draft.copy(
                                        categoryId = if (draft.categoryId == category.id) null else category.id,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            FilterSection(title = stringResource(R.string.bills_filter_section_account)) {
                if (accounts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.bills_filter_no_accounts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        accounts.forEach { account ->
                            FilterAccountChip(
                                account = account,
                                selected = draft.accountId == account.id,
                                onClick = {
                                    draft = draft.copy(
                                        accountId = if (draft.accountId == account.id) null else account.id,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            FilterSection(title = stringResource(R.string.bills_filter_section_date)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilterDateField(
                        label = stringResource(R.string.bills_filter_date_start),
                        day = draft.startDay,
                        today = today,
                        onClick = { dateTarget = DateTarget.START },
                        modifier = Modifier.weight(1f),
                    )
                    FilterDateField(
                        label = stringResource(R.string.bills_filter_date_end),
                        day = draft.endDay,
                        today = today,
                        onClick = { dateTarget = DateTarget.END },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (draft.startDay != null || draft.endDay != null) {
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { draft = draft.copy(startDay = null, endDay = null) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.bills_filter_date_clear),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            FilterSection(title = stringResource(R.string.bills_filter_section_amount)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilterAmountField(
                        label = stringResource(R.string.bills_filter_amount_min),
                        value = minText,
                        onValueChange = { minText = sanitizeAmountInput(it) },
                        modifier = Modifier.weight(1f),
                    )
                    FilterAmountField(
                        label = stringResource(R.string.bills_filter_amount_max),
                        value = maxText,
                        onValueChange = { maxText = sanitizeAmountInput(it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        draft = draft.copy(
                            type = null,
                            categoryId = null,
                            accountId = null,
                            startDay = null,
                            endDay = null,
                            minAmount = null,
                            maxAmount = null,
                        )
                        minText = ""
                        maxText = ""
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.bills_filter_reset))
                }
                Button(
                    onClick = {
                        onApply(
                            draft.copy(
                                minAmount = Money.parseToCents(minText),
                                maxAmount = Money.parseToCents(maxText),
                            ).normalized(),
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.bills_filter_apply))
                }
            }
        }
    }

    val target = dateTarget
    if (target != null) {
        val initialDay = when (target) {
            DateTarget.START -> draft.startDay
            DateTarget.END -> draft.endDay
        } ?: today
        val todayYear = LocalDate.ofEpochDay(today).year
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = DateUtil.epochDayToUtcMillis(initialDay),
            yearRange = 1970..todayYear,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val day = DateUtil.utcMillisToEpochDay(utcTimeMillis)
                    return day in DateUtil.MIN_SELECTABLE_EPOCH_DAY..today
                }

                override fun isSelectableYear(year: Int): Boolean = year in 1970..todayYear
            },
        )
        DatePickerDialog(
            onDismissRequest = { dateTarget = null },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val day = DateUtil.utcMillisToEpochDay(millis)
                        draft = when (target) {
                            DateTarget.START -> draft.withStartDay(day)
                            DateTarget.END -> draft.withEndDay(day)
                        }
                    }
                    dateTarget = null
                }) {
                    Text(stringResource(R.string.editor_date_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { dateTarget = null }) {
                    Text(stringResource(R.string.editor_date_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState, showModeToggle = false)
        }
    }
}

@Composable
private fun FilterSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun FilterOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterCategoryChip(
    category: FilterCategoryOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tint = adaptiveCustomColor(
        parseHexColor(category.color, MaterialTheme.colorScheme.primary),
        LocalQingciPalette.current.isDark,
    )
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = QingciIcons.of(category.icon),
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else tint,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = category.name,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterAccountChip(
    account: FilterAccountOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = QingciIcons.of(account.icon),
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = account.name,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterDateField(
    label: String,
    day: Long?,
    today: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = day?.let { DateUtil.formatShortDate(it, today) }
                    ?: stringResource(R.string.bills_filter_date_unset),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = if (day != null) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                },
                maxLines = 1,
                autoSize = MonthLabelAutoSize,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = QingciIcons.of("calendar"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun FilterAmountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = label, style = MaterialTheme.typography.bodySmall) },
        suffix = {
            Text(
                text = stringResource(R.string.bills_filter_amount_suffix),
                style = MaterialTheme.typography.bodySmall,
            )
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    )
}

/** 空状态图形：简洁线描方孔圆钱，随皮肤主色变化。 */
@Composable
private fun CoinMark(modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.primary
    val background = MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(19.dp),
        ) {
            val stroke = 2.4.dp.toPx()
            drawCircle(
                color = ring,
                radius = size.minDimension / 2f - stroke,
                style = Stroke(width = stroke),
            )
            val side = size.minDimension * 0.34f
            drawRoundRect(
                color = ring,
                topLeft = Offset((size.width - side) / 2f, (size.height - side) / 2f),
                size = Size(side, side),
                cornerRadius = CornerRadius(side * 0.22f),
                style = Stroke(width = stroke),
            )
        }
    }
}

/** 年月选择器：年份左右切换（1970..今年）+ 12 个月网格；未来月份禁用；「回到本月」快捷返回。 */
@Composable
private fun YearMonthPickerDialog(
    initial: YearMonth,
    currentMonth: YearMonth,
    minMonth: YearMonth,
    onDismiss: () -> Unit,
    onPick: (YearMonth) -> Unit,
) {
    var year by rememberSaveable(initial) { mutableStateOf(initial.year) }
    val primary = MaterialTheme.colorScheme.primary
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.month_picker_title),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (year > minMonth.year) year -= 1 },
                        enabled = year > minMonth.year,
                    ) {
                        Icon(
                            imageVector = QingciIcons.of("chev-left"),
                            contentDescription = stringResource(R.string.month_picker_prev_year),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.month_picker_year, year),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { if (year < currentMonth.year) year += 1 },
                        enabled = year < currentMonth.year,
                    ) {
                        Icon(
                            imageVector = QingciIcons.of("chev-right"),
                            contentDescription = stringResource(R.string.month_picker_next_year),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (year < currentMonth.year) 1f else 0.3f,
                            ),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (row in 0 until 3) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (col in 0 until 4) {
                                val monthValue = row * 4 + col + 1
                                val ym = YearMonth.of(year, monthValue)
                                val enabled = ym >= minMonth && ym <= currentMonth
                                val selected = ym == initial
                                val isCurrent = ym == currentMonth
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            when {
                                                selected -> primary
                                                isCurrent -> MaterialTheme.colorScheme.primaryContainer
                                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                            },
                                        )
                                        .clickable(enabled = enabled, role = Role.Button) { onPick(ym) }
                                        .semantics { this.selected = selected },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.month_picker_month, monthValue),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (selected || isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = when {
                                            selected -> MaterialTheme.colorScheme.onPrimary
                                            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            isCurrent -> primary
                                            else -> MaterialTheme.colorScheme.onBackground
                                        },
                                        maxLines = 1,
                                        autoSize = MonthCellAutoSize,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(currentMonth) }, enabled = initial != currentMonth) {
                Text(stringResource(R.string.month_picker_this_month))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.month_picker_cancel))
            }
        },
    )
}

// ---------------- 预览 ----------------

private fun previewBillItem(
    id: Long,
    type: TxnType,
    amount: Long,
    categoryName: String?,
    categoryIcon: String?,
    categoryColor: String?,
    accountName: String,
    toAccountName: String?,
    day: Long,
    time: Int? = null,
    note: String = "",
) = BillItem(
    id = id,
    type = type,
    amount = amount,
    categoryName = categoryName,
    categoryIcon = categoryIcon,
    categoryColor = categoryColor,
    accountName = accountName,
    toAccountName = toAccountName,
    occurredOn = day,
    occurredTime = time,
    note = note,
)

@Preview(name = "明细首页 · 有流水", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BillsListPreview() {
    val today = LocalDate.of(2026, 12, 25).toEpochDay()
    val items = listOf(
        previewBillItem(1, TxnType.EXPENSE, 3250, "餐饮", "food", "#2E7D6B", "支付宝", null, today, 725, "午饭"),
        previewBillItem(2, TxnType.EXPENSE, 800, "交通", "bus", "#3B82C4", "微信钱包", null, today),
        previewBillItem(3, TxnType.INCOME, 800000, "工资", "cash", "#2E9E73", "储蓄卡", null, today - 1),
        previewBillItem(4, TxnType.TRANSFER, 50000, null, null, null, "储蓄卡", "支付宝", today - 2, note = "还信用卡"),
        previewBillItem(5, TxnType.REFUND, 1200, "购物", "cart", "#D98C4A", "支付宝", null, today - 2),
    )
    QingciTheme {
        BillsContent(
            state = BillsUiState.Content(
                ledgerName = "日常账本",
                month = YearMonth.of(2026, 12),
                currentMonth = YearMonth.of(2026, 12),
                today = today,
                expenseTotal = 4050,
                incomeTotal = 800000,
                balance = 795950,
                txnCount = items.size,
                groups = BillGrouper.group(items),
            ),
            onAddClick = {}, onTxnClick = {}, onDelete = {},
            onPrevMonth = {}, onNextMonth = {}, onMonthClick = {},
        )
    }
}

@Preview(name = "明细首页 · 空", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BillsEmptyPreview() {
    QingciTheme {
        BillsContent(
            state = BillsUiState.Content(
                ledgerName = "日常账本",
                month = YearMonth.of(2026, 12),
                currentMonth = YearMonth.of(2026, 12),
                today = LocalDate.of(2026, 12, 25).toEpochDay(),
                expenseTotal = 0,
                incomeTotal = 0,
                balance = 0,
                txnCount = 0,
                groups = emptyList(),
            ),
            onAddClick = {}, onTxnClick = {}, onDelete = {},
            onPrevMonth = {}, onNextMonth = {}, onMonthClick = {},
        )
    }
}

@Preview(name = "明细首页 · 筛选模式", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BillsFilteredPreview() {
    val today = LocalDate.of(2026, 12, 25).toEpochDay()
    val items = listOf(
        previewBillItem(1, TxnType.EXPENSE, 3250, "餐饮", "food", "#2E7D6B", "支付宝", null, today, 725, "午饭"),
        previewBillItem(5, TxnType.REFUND, 1200, "购物", "cart", "#D98C4A", "支付宝", null, today - 2, note = "退货款"),
    )
    QingciTheme {
        BillsContent(
            state = BillsUiState.Content(
                ledgerName = "日常账本",
                month = YearMonth.of(2026, 12),
                currentMonth = YearMonth.of(2026, 12),
                today = today,
                expenseTotal = 4050,
                incomeTotal = 800000,
                balance = 795950,
                txnCount = 5,
                groups = BillGrouper.group(items),
                filter = BillsFilter(minAmount = 1000, maxAmount = 5000).normalized(),
                searchSummary = BillSearchSummary(2, 2050, 0),
                filterAccounts = listOf(FilterAccountOption(1, "支付宝", "wallet")),
                filterCategories = listOf(FilterCategoryOption(1, "餐饮", CategoryType.EXPENSE, "food", "#2E7D6B")),
            ),
            onAddClick = {}, onTxnClick = {}, onDelete = {},
            onPrevMonth = {}, onNextMonth = {}, onMonthClick = {},
        )
    }
}

/**
 * 首页账本切换弹层（M3 账本管理）：列出全部未归档账本，当前账本高亮打勾；
 * 点选切换当前账本并关闭弹层，底部「管理账本」进入账本管理页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerSwitchSheet(
    ledgers: List<LedgerChoice>,
    onSelect: (Long) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(
                text = stringResource(R.string.bills_ledger_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(10.dp))
            ledgers.forEach { choice ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (choice.isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable(role = Role.Button) { onSelect(choice.id) }
                        .semantics { selected = choice.isCurrent }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                if (choice.isCurrent) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = QingciIcons.of(choice.icon),
                            contentDescription = null,
                            tint = if (choice.isCurrent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(11.dp))
                Text(
                    text = choice.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (choice.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (choice.isCurrent) {
                    Icon(
                        imageVector = QingciIcons.of("check"),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onManage)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = QingciIcons.of("book"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(11.dp))
                Text(
                    text = stringResource(R.string.bills_manage_ledgers),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = QingciIcons.of("chev-right"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
