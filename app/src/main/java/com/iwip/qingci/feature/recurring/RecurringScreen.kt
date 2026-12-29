package com.iwip.qingci.feature.recurring

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.LocalQingciPalette
import com.iwip.qingci.core.designsystem.theme.adaptiveCustomColor
import com.iwip.qingci.core.designsystem.theme.parseHexColor
import com.iwip.qingci.core.designsystem.theme.semanticColors
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.RecurringRules
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.RecurringRuleDraft
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val SHEET_CLOSED = -1L
private const val SHEET_NEW = 0L

/**
 * 周期记账页（方案 6.9）：
 * - 当前账本的周期规则列表：分类色图标、名称、金额、账户（转账为「转出 → 转入」）、频率描述、备注与下次生成日；
 *   行尾开关暂停 / 恢复，暂停或失效规则置灰并带标签；点击行打开编辑弹层；
 * - 右上角 ＋ 新建：类型（支出 / 收入 / 转账）、金额、分类 / 账户 / 转入账户、备注、频率与间隔、
 *   周几 / 每月日 / 年月、新建时可选「补记历史」设置过去开始日期并预估补记笔数；
 * - 恢复规则时若暂停期间有漏记日期，弹窗选择「从上次继续（自动补记）」或「从今天重新开始」；
 * - 编辑弹层底部可删除规则（已生成流水保留为普通流水）。
 */
@Composable
fun RecurringScreen(
    onBack: () -> Unit,
    viewModel: RecurringViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var sheetTargetId by rememberSaveable { mutableStateOf(SHEET_CLOSED) }
    var saveErrorRes by remember { mutableStateOf<Int?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf(-1L) }
    var resumeTargetId by rememberSaveable { mutableStateOf(-1L) }
    var resumeFromToday by rememberSaveable { mutableStateOf(false) }

    val editingRow = if (sheetTargetId > 0) state.rows.firstOrNull { it.rule.id == sheetTargetId } else null
    val pendingDeleteRow = state.rows.firstOrNull { it.rule.id == pendingDeleteId }
    val resumeRow = state.rows.firstOrNull { it.rule.id == resumeTargetId }

    // 正在编辑的规则被删除 / 切换账本后列表变化 → 关闭弹层
    LaunchedEffect(sheetTargetId, state.loading, state.rows) {
        if (!state.loading && sheetTargetId > 0 && state.rows.none { it.rule.id == sheetTargetId }) {
            sheetTargetId = SHEET_CLOSED
            submitting = false
        }
    }

    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is RecurringEvent.Saved -> {
                    submitting = false
                    saveErrorRes = null
                    sheetTargetId = SHEET_CLOSED
                    showMessage(
                        if (event.generated > 0) {
                            resources.getString(R.string.recurring_snack_saved_generated, event.generated)
                        } else {
                            resources.getString(R.string.recurring_snack_saved)
                        },
                    )
                }
                is RecurringEvent.SaveFailed -> {
                    submitting = false
                    saveErrorRes = event.messageRes
                }
                is RecurringEvent.Toggled -> {
                    submitting = false
                    val message = if (event.enabled) {
                        if (event.generated > 0) {
                            resources.getString(R.string.recurring_snack_enabled_generated, event.generated)
                        } else {
                            resources.getString(R.string.recurring_snack_enabled)
                        }
                    } else {
                        resources.getString(R.string.recurring_snack_disabled)
                    }
                    showMessage(message)
                }
                is RecurringEvent.ToggleFailed -> {
                    submitting = false
                    showMessage(resources.getString(event.messageRes))
                }
                is RecurringEvent.Deleted -> {
                    submitting = false
                    pendingDeleteId = -1L
                    sheetTargetId = SHEET_CLOSED
                    showMessage(
                        if (event.keptTxnCount > 0) {
                            resources.getString(R.string.recurring_snack_deleted_kept, event.keptTxnCount)
                        } else {
                            resources.getString(R.string.recurring_snack_deleted)
                        },
                    )
                }
                is RecurringEvent.DeleteFailed -> {
                    submitting = false
                    pendingDeleteId = -1L
                    showMessage(resources.getString(event.messageRes))
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            RecurringTopBar(
                title = stringResource(R.string.recurring_title),
                onBack = onBack,
                onAdd = {
                    saveErrorRes = null
                    sheetTargetId = SHEET_NEW
                },
            )
            if (state.loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                RecurringBody(
                    state = state,
                    onRowClick = { row ->
                        saveErrorRes = null
                        sheetTargetId = row.rule.id
                    },
                    onToggle = { row, checked ->
                        if (!checked) {
                            viewModel.setEnabled(row, enabled = false)
                        } else if (row.rule.nextRunOn < state.today) {
                            resumeFromToday = false
                            resumeTargetId = row.rule.id
                        } else {
                            viewModel.setEnabled(row, enabled = true)
                        }
                    },
                )
            }
        }
    }

    // ---- 新建 / 编辑周期规则弹层 ----
    if (sheetTargetId != SHEET_CLOSED) {
        key(sheetTargetId) {
            RecurringSheetHost(
                initial = editingRow,
                state = state,
                errorRes = saveErrorRes,
                submitting = submitting,
                onDismiss = { if (!submitting) sheetTargetId = SHEET_CLOSED },
                onSave = { draft ->
                    submitting = true
                    saveErrorRes = null
                    viewModel.saveRule(editingRow?.rule?.id, draft)
                },
                onDeleteRequest = { editingRow?.let { pendingDeleteId = it.rule.id } },
            )
        }
    }

    // ---- 删除规则确认 ----
    if (pendingDeleteRow != null) {
        val row = pendingDeleteRow
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingDeleteId = -1L },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.recurring_delete_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.recurring_delete_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.deleteRule(row)
                    },
                    enabled = !submitting,
                ) {
                    Text(
                        text = stringResource(R.string.recurring_delete_confirm_action),
                        color = MaterialTheme.semanticColors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = -1L }, enabled = !submitting) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    // ---- 恢复规则：从上次继续（补暂停期间）或从今天重新开始 ----
    if (resumeRow != null) {
        val rule = resumeRow.rule
        val missed = RecurringRules.countOccurrences(
            RecurringRules.scheduleOf(rule),
            rule.nextRunOn,
            state.today,
        )
        if (missed <= 0) {
            LaunchedEffect(rule.id) {
                resumeTargetId = -1L
                viewModel.setEnabled(resumeRow, enabled = true, restartFromToday = true)
            }
        } else {
            AlertDialog(
                onDismissRequest = { if (!submitting) resumeTargetId = -1L },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text(stringResource(R.string.recurring_resume_title), style = MaterialTheme.typography.titleMedium) },
                text = {
                    Column {
                        Text(
                            text = stringResource(R.string.recurring_resume_message, missed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        ResumeOption(
                            title = stringResource(R.string.recurring_resume_continue),
                            description = stringResource(R.string.recurring_resume_continue_desc, missed),
                            selected = !resumeFromToday,
                            onClick = { resumeFromToday = false },
                        )
                        Spacer(Modifier.height(6.dp))
                        ResumeOption(
                            title = stringResource(R.string.recurring_resume_restart),
                            description = stringResource(R.string.recurring_resume_restart_desc),
                            selected = resumeFromToday,
                            onClick = { resumeFromToday = true },
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            submitting = true
                            val fromToday = resumeFromToday
                            resumeTargetId = -1L
                            viewModel.setEnabled(resumeRow, enabled = true, restartFromToday = fromToday)
                        },
                        enabled = !submitting,
                    ) {
                        Text(stringResource(R.string.recurring_resume_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { resumeTargetId = -1L }, enabled = !submitting) {
                        Text(stringResource(R.string.common_cancel))
                    }
                },
            )
        }
    }
}

// ---------------- 列表主体 ----------------

@Composable
private fun RecurringBody(
    state: RecurringUiState,
    onRowClick: (RecurringRuleRow) -> Unit,
    onToggle: (RecurringRuleRow, Boolean) -> Unit,
) {
    if (state.rows.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 36.dp),
            ) {
                Text(
                    text = stringResource(R.string.recurring_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.recurring_empty_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
        ) {
            item(key = "hint") {
                Text(
                    text = stringResource(R.string.recurring_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 6.dp),
                )
            }
            items(state.rows, key = { it.rule.id }) { row ->
                RecurringRowItem(
                    row = row,
                    today = state.today,
                    onClick = { onRowClick(row) },
                    onToggle = { checked -> onToggle(row, checked) },
                )
            }
        }
    }
}

@Composable
private fun RecurringRowItem(
    row: RecurringRuleRow,
    today: Long,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val rule = row.rule
    val isTransfer = rule.type == TxnType.TRANSFER
    val isDark = LocalQingciPalette.current.isDark
    val baseTint = if (isTransfer) {
        MaterialTheme.colorScheme.primary
    } else {
        adaptiveCustomColor(parseHexColor(row.categoryColor, MaterialTheme.colorScheme.primary), isDark)
    }
    val iconBg = if (isTransfer) MaterialTheme.colorScheme.primaryContainer else baseTint.copy(alpha = 0.12f)
    val inactive = !rule.enabled
    val contentAlpha = if (inactive) 0.55f else 1f

    val title = if (isTransfer) {
        stringResource(R.string.recurring_transfer_title)
    } else {
        row.categoryName ?: stringResource(R.string.bills_category_unknown)
    }
    val missing = stringResource(R.string.recurring_account_missing)
    val accountPart = if (isTransfer) {
        "${row.accountName ?: missing} → ${row.toAccountName ?: missing}"
    } else {
        row.accountName ?: missing
    }
    val freqText = frequencyDescription(
        freq = rule.freq,
        intervalN = rule.intervalN,
        weekday = rule.weekday,
        dayOfMonth = rule.dayOfMonth,
        monthOfYear = rule.monthOfYear,
    )
    val noteText = rule.note.trim()
    val subtitle = if (noteText.isEmpty()) {
        "$accountPart · $freqText"
    } else {
        "$accountPart · $freqText · $noteText"
    }
    val statusText = when {
        row.ended -> stringResource(
            R.string.recurring_next_ended,
            DateUtil.formatShortDate(rule.endOn ?: rule.nextRunOn, today),
        )
        !rule.enabled -> stringResource(
            R.string.recurring_next_paused,
            DateUtil.formatShortDate(rule.nextRunOn, today),
        )
        rule.nextRunOn <= today -> stringResource(
            R.string.recurring_next_due,
            DateUtil.formatShortDate(rule.nextRunOn, today),
        )
        else -> stringResource(R.string.recurring_next_on, DateUtil.formatShortDate(rule.nextRunOn, today))
    }
    val amountText = when (rule.type) {
        TxnType.EXPENSE -> "-" + Money.format(rule.amount)
        TxnType.INCOME -> "+" + Money.format(rule.amount)
        else -> Money.format(rule.amount)
    }
    val amountColor = if (rule.type == TxnType.INCOME) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onBackground
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(if (isTransfer) "swap" else row.categoryIcon ?: "tag"),
                contentDescription = null,
                tint = baseTint.copy(alpha = contentAlpha),
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = contentAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = amountText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = amountColor.copy(alpha = contentAlpha),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (rule.enabled && row.refBroken) {
                    RuleTag(text = stringResource(R.string.recurring_tag_broken), danger = true)
                    Spacer(Modifier.width(5.dp))
                }
                if (!rule.enabled) {
                    RuleTag(text = stringResource(R.string.recurring_tag_paused), emphasis = false)
                    Spacer(Modifier.width(5.dp))
                }
                if (row.ended) {
                    RuleTag(text = stringResource(R.string.recurring_tag_ended), emphasis = false)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (inactive) 0.7f else 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = rule.enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun RuleTag(text: String, emphasis: Boolean = false, danger: Boolean = false) {
    val bg = when {
        danger -> MaterialTheme.semanticColors.danger.copy(alpha = 0.12f)
        emphasis -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        danger -> MaterialTheme.semanticColors.danger
        emphasis -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        fontSize = 10.sp,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
private fun frequencyDescription(
    freq: RecurrenceFreq,
    intervalN: Int,
    weekday: Int?,
    dayOfMonth: Int?,
    monthOfYear: Int?,
): String {
    val n = intervalN.coerceAtLeast(1)
    val weekdays = stringArrayResource(R.array.recurring_weekdays)
    return when (freq) {
        RecurrenceFreq.DAILY -> if (n == 1) {
            stringResource(R.string.recurring_freq_daily)
        } else {
            stringResource(R.string.recurring_freq_daily_n, n)
        }
        RecurrenceFreq.WEEKLY -> {
            val index = ((weekday ?: 1) - 1).coerceIn(0, weekdays.lastIndex)
            val label = weekdays[index]
            if (n == 1) {
                stringResource(R.string.recurring_freq_weekly, label)
            } else {
                stringResource(R.string.recurring_freq_weekly_n, n, label)
            }
        }
        RecurrenceFreq.MONTHLY -> {
            val day = dayOfMonth ?: 1
            if (n == 1) {
                stringResource(R.string.recurring_freq_monthly, day)
            } else {
                stringResource(R.string.recurring_freq_monthly_n, n, day)
            }
        }
        RecurrenceFreq.YEARLY -> {
            val month = monthOfYear ?: 1
            val day = dayOfMonth ?: 1
            if (n == 1) {
                stringResource(R.string.recurring_freq_yearly, month, day)
            } else {
                stringResource(R.string.recurring_freq_yearly_n, n, month, day)
            }
        }
    }
}

// ---------------- 弹层 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecurringSheetHost(
    initial: RecurringRuleRow?,
    state: RecurringUiState,
    errorRes: Int?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (RecurringRuleDraft) -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        RecurringFormSheetContent(
            initial = initial,
            state = state,
            errorRes = errorRes,
            submitting = submitting,
            onSave = onSave,
            onDeleteRequest = onDeleteRequest,
        )
    }
}

@Composable
private fun RecurringFormSheetContent(
    initial: RecurringRuleRow?,
    state: RecurringUiState,
    errorRes: Int?,
    submitting: Boolean,
    onSave: (RecurringRuleDraft) -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val start = initial?.rule
    val today = state.today
    val todayDate = remember(today) { LocalDate.ofEpochDay(today) }
    val isDark = LocalQingciPalette.current.isDark

    var type by rememberSaveable { mutableStateOf(start?.type ?: TxnType.EXPENSE) }
    var amountText by rememberSaveable {
        mutableStateOf(start?.amount?.let { Money.toPlainString(it) } ?: "")
    }
    var categoryId by rememberSaveable {
        mutableStateOf(
            start?.categoryId
                ?: state.categories.firstOrNull { it.type == CategoryType.EXPENSE }?.id,
        )
    }
    var accountId by rememberSaveable { mutableStateOf(start?.accountId ?: state.accounts.firstOrNull()?.id) }
    var toAccountId by rememberSaveable {
        mutableStateOf(
            start?.toAccountId
                ?: state.accounts.firstOrNull { it.id != (start?.accountId ?: state.accounts.firstOrNull()?.id) }?.id,
        )
    }
    var note by rememberSaveable { mutableStateOf(start?.note ?: "") }
    var freq by rememberSaveable { mutableStateOf(start?.freq ?: RecurrenceFreq.MONTHLY) }
    var intervalText by rememberSaveable { mutableStateOf((start?.intervalN ?: 1).toString()) }
    var weekday by rememberSaveable { mutableStateOf(start?.weekday ?: todayDate.dayOfWeek.value) }
    var dayOfMonthText by rememberSaveable {
        mutableStateOf((start?.dayOfMonth ?: todayDate.dayOfMonth).toString())
    }
    var monthText by rememberSaveable { mutableStateOf((start?.monthOfYear ?: todayDate.monthValue).toString()) }
    var backfill by rememberSaveable { mutableStateOf(false) }
    var startOn by rememberSaveable { mutableStateOf(today) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    val expectedCategoryType = if (type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
    val parsedAmount = Money.parseToCents(amountText)?.takeIf { Money.isValidAmount(it) }
    val parsedInterval = intervalText.toIntOrNull()?.takeIf { it in RecurringRules.MIN_INTERVAL..RecurringRules.MAX_INTERVAL }
    val parsedDay = dayOfMonthText.toIntOrNull()?.takeIf { it in 1..31 }
    val parsedMonth = monthText.toIntOrNull()?.takeIf { it in 1..12 }
    val chosenCategory = state.categories.firstOrNull { it.id == categoryId }
    val chosenAccount = state.accounts.firstOrNull { it.id == accountId }
    val chosenToAccount = state.accounts.firstOrNull { it.id == toAccountId }
    val weekdays = stringArrayResource(R.array.recurring_weekdays)

    val draft: RecurringRuleDraft? = run {
        if (parsedAmount == null || chosenAccount == null || parsedInterval == null) return@run null
        if (note.length > RecurringRules.MAX_NOTE_LENGTH) return@run null
        if (freq == RecurrenceFreq.MONTHLY && parsedDay == null) return@run null
        if (freq == RecurrenceFreq.YEARLY && (parsedMonth == null || parsedDay == null)) return@run null
        when (type) {
            TxnType.TRANSFER -> {
                if (chosenToAccount == null || chosenToAccount.id == chosenAccount.id) return@run null
            }
            else -> {
                if (chosenCategory == null || chosenCategory.type != expectedCategoryType) return@run null
            }
        }
        val effectiveStart = if (start == null) (if (backfill) startOn else today) else start.startOn
        RecurringRuleDraft(
            type = type,
            amountCents = parsedAmount,
            categoryId = if (type == TxnType.TRANSFER) null else chosenCategory?.id,
            categoryType = if (type == TxnType.TRANSFER) null else chosenCategory?.type,
            accountId = chosenAccount.id,
            toAccountId = if (type == TxnType.TRANSFER) chosenToAccount?.id else null,
            note = note,
            freq = freq,
            intervalN = parsedInterval,
            weekday = if (freq == RecurrenceFreq.WEEKLY) weekday else null,
            dayOfMonth = if (freq == RecurrenceFreq.MONTHLY || freq == RecurrenceFreq.YEARLY) parsedDay else null,
            monthOfYear = if (freq == RecurrenceFreq.YEARLY) parsedMonth else null,
            startOn = effectiveStart,
            endOn = null,
        )
    }

    // 新建 + 补记历史：预估保存后立即补记的笔数
    val estimateCount: Int? = if (start == null && backfill && draft != null && draft.startOn < today) {
        val schedule = RecurringRules.scheduleOf(
            freq = draft.freq,
            intervalN = draft.intervalN,
            weekday = draft.weekday,
            dayOfMonth = draft.dayOfMonth,
            monthOfYear = draft.monthOfYear,
            startOn = draft.startOn,
        )
        val first = RecurringRules.firstOnOrAfter(schedule, draft.startOn)
        if (first <= today) RecurringRules.countOccurrences(schedule, first, today) else 0
    } else {
        null
    }

    val amountInvalid = amountText.isNotBlank() && parsedAmount == null
    val intervalInvalid = intervalText.isNotBlank() && parsedInterval == null
    val dayInvalid = (freq == RecurrenceFreq.MONTHLY || freq == RecurrenceFreq.YEARLY) &&
        dayOfMonthText.isNotBlank() && parsedDay == null
    val monthInvalid = freq == RecurrenceFreq.YEARLY && monthText.isNotBlank() && parsedMonth == null
    val intervalUnitRes = when (freq) {
        RecurrenceFreq.DAILY -> R.string.recurring_interval_unit_daily
        RecurrenceFreq.WEEKLY -> R.string.recurring_interval_unit_weekly
        RecurrenceFreq.MONTHLY -> R.string.recurring_interval_unit_monthly
        RecurrenceFreq.YEARLY -> R.string.recurring_interval_unit_yearly
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(if (start == null) R.string.recurring_sheet_new else R.string.recurring_sheet_edit),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(12.dp))

        // 类型
        TypeSegmented(
            selected = type,
            onSelect = { newType ->
                type = newType
                if (newType == TxnType.TRANSFER) {
                    val currentAccount = chosenAccount?.id ?: state.accounts.firstOrNull()?.id
                    if (toAccountId == null || toAccountId == currentAccount) {
                        toAccountId = state.accounts.firstOrNull { it.id != currentAccount }?.id
                    }
                } else {
                    val expected = if (newType == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                    val current = state.categories.firstOrNull { it.id == categoryId }
                    if (current == null || current.type != expected) {
                        categoryId = state.categories.firstOrNull { it.type == expected }?.id
                    }
                }
            },
        )
        Spacer(Modifier.height(14.dp))

        // 金额
        OutlinedTextField(
            value = amountText,
            onValueChange = { input ->
                if (input.length <= 12 && input.all { it.isDigit() || it == '.' }) amountText = input
            },
            singleLine = true,
            label = { Text(stringResource(R.string.recurring_amount_label)) },
            prefix = {
                Text(
                    text = stringResource(R.string.editor_currency_symbol),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            placeholder = { Text(stringResource(R.string.recurring_amount_placeholder), style = MaterialTheme.typography.bodyMedium) },
            isError = amountInvalid,
            supportingText = if (amountInvalid) {
                { Text(stringResource(R.string.recurring_err_amount)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))

        if (state.accounts.isEmpty()) {
            Text(
                text = stringResource(R.string.recurring_no_account),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.semanticColors.danger,
            )
            Spacer(Modifier.height(10.dp))
        }

        // 分类（非转账）
        if (type != TxnType.TRANSFER) {
            FormLabel(stringResource(R.string.recurring_category_label))
            Spacer(Modifier.height(8.dp))
            val options = state.categories.filter { it.type == expectedCategoryType }
            if (options.isEmpty()) {
                Text(
                    text = stringResource(R.string.recurring_err_category_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { option ->
                        val tint = adaptiveCustomColor(parseHexColor(option.color, MaterialTheme.colorScheme.primary), isDark)
                        ChoiceChip(
                            label = option.name,
                            icon = option.icon,
                            tint = tint,
                            selected = option.id == categoryId,
                            onClick = { categoryId = option.id },
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // 账户
        FormLabel(stringResource(R.string.recurring_account_label))
        Spacer(Modifier.height(8.dp))
        if (state.accounts.isEmpty()) {
            Text(
                text = stringResource(R.string.recurring_err_account_invalid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.accounts.forEach { account ->
                    val tint = adaptiveCustomColor(parseHexColor(account.color, MaterialTheme.colorScheme.primary), isDark)
                    ChoiceChip(
                        label = account.name,
                        icon = account.icon,
                        tint = tint,
                        selected = account.id == accountId,
                        onClick = {
                            accountId = account.id
                            if (toAccountId == account.id) {
                                toAccountId = state.accounts.firstOrNull { it.id != account.id }?.id
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // 转账：转入账户
        if (type == TxnType.TRANSFER) {
            FormLabel(stringResource(R.string.recurring_to_account_label))
            Spacer(Modifier.height(8.dp))
            val targets = state.accounts.filter { it.id != accountId }
            if (targets.isEmpty()) {
                Text(
                    text = stringResource(R.string.recurring_err_to_account),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    targets.forEach { account ->
                        val tint = adaptiveCustomColor(parseHexColor(account.color, MaterialTheme.colorScheme.primary), isDark)
                        ChoiceChip(
                            label = account.name,
                            icon = account.icon,
                            tint = tint,
                            selected = account.id == toAccountId,
                            onClick = { toAccountId = account.id },
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // 备注
        OutlinedTextField(
            value = note,
            onValueChange = { if (it.length <= RecurringRules.MAX_NOTE_LENGTH) note = it },
            singleLine = true,
            label = { Text(stringResource(R.string.recurring_note_label)) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))

        // 频率
        FormLabel(stringResource(R.string.recurring_freq_label))
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecurrenceFreq.entries.forEach { option ->
                ChoiceChip(
                    label = option.label,
                    selected = option == freq,
                    onClick = { freq = option },
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = intervalText,
            onValueChange = { input ->
                if (input.length <= 3 && input.all { it.isDigit() }) intervalText = input
            },
            singleLine = true,
            label = { Text(stringResource(R.string.recurring_interval_label)) },
            suffix = { Text(stringResource(intervalUnitRes), style = MaterialTheme.typography.bodyMedium) },
            isError = intervalInvalid,
            supportingText = if (intervalInvalid) {
                { Text(stringResource(R.string.recurring_err_frequency)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        if (freq == RecurrenceFreq.WEEKLY) {
            Spacer(Modifier.height(10.dp))
            FormLabel(stringResource(R.string.recurring_weekday_label))
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                weekdays.forEachIndexed { index, label ->
                    val value = index + 1
                    ChoiceChip(
                        label = label,
                        selected = weekday == value,
                        onClick = { weekday = value },
                    )
                }
            }
        }

        if (freq == RecurrenceFreq.MONTHLY) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = dayOfMonthText,
                onValueChange = { input ->
                    if (input.length <= 2 && input.all { it.isDigit() }) dayOfMonthText = input
                },
                singleLine = true,
                label = { Text(stringResource(R.string.recurring_day_label)) },
                isError = dayInvalid,
                supportingText = if (dayInvalid) {
                    { Text(stringResource(R.string.recurring_err_frequency)) }
                } else {
                    null
                },
                placeholder = { Text(stringResource(R.string.recurring_day_hint), style = MaterialTheme.typography.bodySmall) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.recurring_day_hint),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
            )
        }

        if (freq == RecurrenceFreq.YEARLY) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = monthText,
                    onValueChange = { input ->
                        if (input.length <= 2 && input.all { it.isDigit() }) monthText = input
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.recurring_year_month_label)) },
                    isError = monthInvalid,
                    supportingText = if (monthInvalid) {
                        { Text(stringResource(R.string.recurring_err_frequency)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = dayOfMonthText,
                    onValueChange = { input ->
                        if (input.length <= 2 && input.all { it.isDigit() }) dayOfMonthText = input
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.recurring_year_day_label)) },
                    isError = dayInvalid,
                    supportingText = if (dayInvalid) {
                        { Text(stringResource(R.string.recurring_err_frequency)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.recurring_day_hint),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
            )
        }
        Spacer(Modifier.height(14.dp))

        // 新建：补记历史（可设过去开始日期）；编辑：仅提示不影响已生成流水
        if (start == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = backfill,
                    onCheckedChange = { checked ->
                        backfill = checked
                        if (!checked) startOn = today
                    },
                )
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.recurring_backfill),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.recurring_backfill_hint),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (backfill) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .clickable { showDatePicker = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.recurring_start_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = DateUtil.formatEpochDay(startOn),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = QingciIcons.of("chev-right"),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (estimateCount != null && estimateCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.recurring_estimate, estimateCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        } else {
            Text(
                text = stringResource(R.string.recurring_edit_note),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(18.dp))

        if (errorRes != null) {
            Text(
                text = stringResource(errorRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
            )
        }
        Button(
            onClick = { draft?.let(onSave) },
            enabled = draft != null && !submitting,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(
                text = stringResource(if (submitting) R.string.common_saving else R.string.common_save),
                style = MaterialTheme.typography.titleSmall,
            )
        }

        if (start != null) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onDeleteRequest,
                enabled = !submitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Text(
                    text = stringResource(R.string.recurring_action_delete),
                    color = MaterialTheme.semanticColors.danger,
                )
            }
        }
    }

    // ---- 开始日期选择（1970-01-01 ~ 今天） ----
    if (showDatePicker) {
        val todayYear = todayDate.year
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = DateUtil.epochDayToUtcMillis(startOn),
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
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        startOn = DateUtil.utcMillisToEpochDay(millis)
                    }
                    showDatePicker = false
                }) {
                    Text(stringResource(R.string.recurring_pick_date_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState, showModeToggle = false)
        }
    }
}

// ---------------- 表单小组件 ----------------

@Composable
private fun FormLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun TypeSegmented(
    selected: TxnType,
    onSelect: (TxnType) -> Unit,
) {
    val options = listOf(
        TxnType.EXPENSE to stringResource(R.string.editor_type_expense),
        TxnType.INCOME to stringResource(R.string.editor_type_income),
        TxnType.TRANSFER to stringResource(R.string.editor_type_transfer),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: String? = null,
    tint: Color? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    val iconColor = tint ?: if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                },
            )
            .then(if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = QingciIcons.of(icon),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun ResumeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecurringTopBar(
    title: String,
    onBack: () -> Unit,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = QingciIcons.of("chev-left"),
                contentDescription = stringResource(R.string.common_back),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = QingciIcons.of("plus"),
                contentDescription = stringResource(R.string.recurring_add_desc),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
