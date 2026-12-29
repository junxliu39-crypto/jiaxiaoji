package com.iwip.qingci.feature.budget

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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.iwip.qingci.domain.model.BudgetCategoryOption
import com.iwip.qingci.domain.model.BudgetItem
import com.iwip.qingci.domain.model.BudgetLevel
import com.iwip.qingci.domain.model.BudgetProgress
import com.iwip.qingci.domain.model.BudgetSummary
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

private const val SHEET_CLOSED = 0
private const val SHEET_TOTAL = 1
private const val SHEET_CATEGORY = 2

// 大字体 / 长金额时按可用宽度自动缩小，避免 200% 字体下截断
private val TopTitleAutoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp, stepSize = 2.sp)
private val TopMonthAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 1.sp)
private val TotalAmountAutoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 24.sp, stepSize = 2.sp)
private val TotalSuffixAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 1.sp)
private val PercentAutoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 17.sp, stepSize = 1.sp)
private val MetricValueAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 1.sp)
private val CategoryNameAutoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val CategoryAmountAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 0.5.sp)
private val CategoryPercentAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 11.5.sp, stepSize = 0.5.sp)
private val AddButtonAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.5.sp, stepSize = 0.5.sp)
private val ChipTextAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 0.5.sp)

/**
 * 预算页（方案 6.8）：单账本、当月。
 * - 总预算卡：已用 / 额度、已用百分比（<80% 主题色、80%~100% 橙色、>100% 红色）、进度条、
 *   剩余可用 / 已超支 / 净退款 + 日均可用（含今日），底部口径说明；未设置时引导设置；
 * - 分类预算卡：各启用中的支出分类预算行（图标、名称、已用 / 额度、进度条、百分比或「超 N%」），
 *   点击行修改 / 删除；末尾「＋ 添加分类预算」虚线按钮（无可添加分类时置灰提示）；
 * - 底部弹层：总预算或分类预算额度输入（Decimal 键盘、金额校验），添加分类时选择支出分类芯片；
 * - 进度条颜色随皮肤主色与语义警告 / 危险色变化，超支只做应用内提醒（系统通知为 v1.1）。
 */
@Composable
fun BudgetScreen(
    onBack: () -> Unit,
    viewModel: BudgetViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // 弹层状态：sheetBudgetId = -1 表示新建，>0 表示修改该预算；sheetCategoryId 仅新建分类预算时用于预选
    var sheetMode by rememberSaveable { mutableStateOf(SHEET_CLOSED) }
    var sheetBudgetId by rememberSaveable { mutableStateOf(-1L) }
    var sheetCategoryId by rememberSaveable { mutableStateOf(-1L) }
    var saveErrorRes by remember { mutableStateOf<Int?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var pendingDelete by rememberSaveable { mutableStateOf(false) }

    val editingTotal = if (sheetMode == SHEET_TOTAL && sheetBudgetId > 0) {
        state.summary.total?.takeIf { it.budgetId == sheetBudgetId }
    } else {
        null
    }
    val editingCategory = if (sheetMode == SHEET_CATEGORY && sheetBudgetId > 0) {
        state.summary.categories.firstOrNull { it.budgetId == sheetBudgetId }
    } else {
        null
    }

    // 正在修改的预算被删除（例如分类归档停用后另一处操作）→ 关闭弹层
    LaunchedEffect(sheetMode, sheetBudgetId, state.loading, state.summary) {
        if (!state.loading && sheetMode != SHEET_CLOSED && sheetBudgetId > 0) {
            val exists = if (sheetMode == SHEET_TOTAL) {
                state.summary.total?.budgetId == sheetBudgetId
            } else {
                state.summary.categories.any { it.budgetId == sheetBudgetId }
            }
            if (!exists) {
                sheetMode = SHEET_CLOSED
                pendingDelete = false
                submitting = false
            }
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
                BudgetEvent.Saved -> {
                    submitting = false
                    saveErrorRes = null
                    pendingDelete = false
                    sheetMode = SHEET_CLOSED
                    showMessage(resources.getString(R.string.budget_snack_saved))
                }
                is BudgetEvent.SaveFailed -> {
                    submitting = false
                    saveErrorRes = event.messageRes
                }
                BudgetEvent.Deleted -> {
                    submitting = false
                    pendingDelete = false
                    sheetMode = SHEET_CLOSED
                    showMessage(resources.getString(R.string.budget_snack_deleted))
                }
                is BudgetEvent.DeleteFailed -> {
                    submitting = false
                    pendingDelete = false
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
            BudgetTopBar(month = state.month, onBack = onBack)
            if (state.loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                BudgetBody(
                    state = state,
                    onEditTotal = {
                        saveErrorRes = null
                        sheetMode = SHEET_TOTAL
                        sheetBudgetId = state.summary.total?.budgetId ?: -1L
                        sheetCategoryId = -1L
                    },
                    onAddCategory = {
                        saveErrorRes = null
                        sheetMode = SHEET_CATEGORY
                        sheetBudgetId = -1L
                        sheetCategoryId = -1L
                    },
                    onEditCategory = { item ->
                        saveErrorRes = null
                        sheetMode = SHEET_CATEGORY
                        sheetBudgetId = item.budgetId
                        sheetCategoryId = item.categoryId ?: -1L
                    },
                )
            }
        }
    }

    if (sheetMode != SHEET_CLOSED) {
        key(sheetMode, sheetBudgetId) {
            BudgetSheetHost(
                mode = sheetMode,
                editingTotal = editingTotal,
                editingCategory = editingCategory,
                initialCategoryId = sheetCategoryId.takeIf { it > 0 },
                addable = state.summary.addableCategories,
                usedNow = when {
                    sheetMode == SHEET_TOTAL -> editingTotal?.progress?.used ?: state.summary.totalUsed
                    editingCategory != null -> editingCategory.progress.used
                    else -> null
                },
                month = state.month,
                errorRes = saveErrorRes,
                submitting = submitting,
                onDismiss = {
                    if (!submitting) {
                        sheetMode = SHEET_CLOSED
                        pendingDelete = false
                    }
                },
                onSave = { budgetId, categoryId, cents ->
                    submitting = true
                    saveErrorRes = null
                    viewModel.saveBudget(budgetId, categoryId, cents)
                },
                onDeleteRequest = { pendingDelete = true },
            )
        }
    }

    if (pendingDelete && sheetBudgetId > 0) {
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingDelete = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.budget_delete_confirm_title)) },
            text = { Text(stringResource(R.string.budget_delete_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.deleteBudget(sheetBudgetId)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.budget_delete_confirm_action),
                        color = MaterialTheme.semanticColors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDelete = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun BudgetTopBar(month: YearMonth, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 18.dp, top = 8.dp, bottom = 2.dp),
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
            text = stringResource(R.string.budget_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            autoSize = TopTitleAutoSize,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = DateUtil.formatMonth(month),
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            autoSize = TopMonthAutoSize,
        )
    }
}

@Composable
private fun BudgetBody(
    state: BudgetUiState,
    onEditTotal: () -> Unit,
    onAddCategory: () -> Unit,
    onEditCategory: (BudgetItem) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "total") {
            val total = state.summary.total
            if (total == null) {
                TotalBudgetEmptyCard(
                    month = state.month,
                    totalUsed = state.summary.totalUsed,
                    onSet = onEditTotal,
                )
            } else {
                TotalBudgetCard(
                    item = total,
                    daysLeft = state.daysLeft,
                    month = state.month,
                    onEdit = onEditTotal,
                )
            }
        }
        item(key = "categories") {
            CategoryBudgetCard(
                items = state.summary.categories,
                canAdd = state.summary.addableCategories.isNotEmpty(),
                onAdd = onAddCategory,
                onEdit = onEditCategory,
            )
        }
        item(key = "footnote") {
            Text(
                text = stringResource(R.string.budget_footnote),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun levelColor(level: BudgetLevel): Color {
    val semantic = MaterialTheme.semanticColors
    return when (level) {
        BudgetLevel.OK -> MaterialTheme.colorScheme.primary
        BudgetLevel.WARN -> semantic.warning
        BudgetLevel.OVER -> semantic.danger
    }
}

/** 百分比文案：超支「超 N%」；99.5%~100% 保留一位小数；其余整数百分比（净退款为 0%）。 */
@Composable
private fun percentLabel(progress: BudgetProgress): String {
    val tenths = progress.percentTenths
    return when {
        progress.isOverspent -> stringResource(R.string.budget_percent_over, tenths / 10)
        progress.showsDecimal -> {
            val value = (tenths / 10).toFloat() + (tenths % 10) / 10f
            stringResource(R.string.budget_percent_decimal, value)
        }
        else -> stringResource(R.string.budget_percent_int, tenths / 10)
    }
}

// ---------------- 总预算 ----------------

@Composable
private fun TotalBudgetEmptyCard(
    month: YearMonth,
    totalUsed: Long,
    onSet: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.budget_month_label, month.monthValue),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.budget_total_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.budget_total_empty_hint),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (totalUsed > 0) {
            Spacer(Modifier.height(10.dp))
            BudgetFootnoteItem(
                label = stringResource(R.string.budget_month_used_label),
                value = Money.format(totalUsed),
                valueColor = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onSet,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(
                text = stringResource(R.string.budget_total_set),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TotalBudgetCard(
    item: BudgetItem,
    daysLeft: Int,
    month: YearMonth,
    onEdit: () -> Unit,
) {
    val progress = item.progress
    val accent = levelColor(progress.level)
    val largeFont = BudgetA11y.isLargeFont(LocalDensity.current.fontScale)
    val monthTitle = stringResource(R.string.budget_month_label, month.monthValue)
    val usedText = Money.format(progress.usedDisplay)
    val budgetText = Money.format(progress.budget)
    val percentText = percentLabel(progress)
    val metricLabelRes: Int
    val metricValue: String
    val metricColor: Color
    when {
        progress.isNetRefund -> {
            metricLabelRes = R.string.budget_net_refund_label
            metricValue = Money.format(-progress.used)
            metricColor = MaterialTheme.colorScheme.onBackground
        }
        progress.isOverspent -> {
            metricLabelRes = R.string.budget_overspent_label
            metricValue = Money.format(-progress.remaining)
            metricColor = MaterialTheme.semanticColors.danger
        }
        else -> {
            metricLabelRes = R.string.budget_remaining_label
            metricValue = Money.format(progress.remaining)
            metricColor = MaterialTheme.colorScheme.onBackground
        }
    }
    val metricLabel = stringResource(metricLabelRes)
    val dailyLabel = stringResource(R.string.budget_daily_available_label)
    val dailyValue = Money.format(progress.dailyAvailable(daysLeft))
    val spoken = BudgetA11y.cardLabel(
        title = monthTitle,
        parts = listOf(
            stringResource(R.string.budget_a11y_used_of, usedText, budgetText),
            percentText,
            BudgetA11y.metricLabel(metricLabel, metricValue),
            BudgetA11y.metricLabel(dailyLabel, dailyValue),
        ),
    )
    val editAction = stringResource(R.string.budget_a11y_edit_total)
    val titleLine: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = monthTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.budget_edit),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    val amountRow: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = usedText,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                autoSize = TotalAmountAutoSize,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = stringResource(R.string.budget_budget_suffix, budgetText),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                autoSize = TotalSuffixAutoSize,
                modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
            )
        }
    }
    val percentTextBlock: @Composable (androidx.compose.ui.text.TextStyle) -> Unit = { style ->
        Text(
            text = percentText,
            style = style,
            color = accent,
            maxLines = 1,
            autoSize = PercentAutoSize,
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onEdit)
            .clearAndSetSemantics {
                contentDescription = spoken
                onClick(label = editAction) {
                    onEdit()
                    true
                }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        if (largeFont) {
            // 200% 字体：主数字与进度百分比各占一行，避免与右侧「已用」列互相挤压
            Column {
                titleLine()
                Spacer(Modifier.height(4.dp))
                amountRow()
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.budget_used_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    percentTextBlock(
                        MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }
        } else {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    titleLine()
                    Spacer(Modifier.height(4.dp))
                    amountRow()
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.budget_used_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    percentTextBlock(
                        MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        BudgetBar(fraction = progress.barFraction, color = accent, height = 9.dp)
        Spacer(Modifier.height(8.dp))
        if (largeFont) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BudgetFootnoteItem(label = metricLabel, value = metricValue, valueColor = metricColor)
                BudgetFootnoteItem(label = dailyLabel, value = dailyValue, valueColor = MaterialTheme.colorScheme.onBackground)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BudgetFootnoteItem(label = metricLabel, value = metricValue, valueColor = metricColor)
                BudgetFootnoteItem(label = dailyLabel, value = dailyValue, valueColor = MaterialTheme.colorScheme.onBackground)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.budget_total_footnote),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BudgetFootnoteItem(label: String, value: String, valueColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            maxLines = 1,
            autoSize = MetricValueAutoSize,
        )
    }
}

@Composable
private fun BudgetBar(fraction: Float, color: Color, height: Dp) {
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(shape)
                    .background(color),
            )
        }
    }
}

// ---------------- 分类预算 ----------------

@Composable
private fun CategoryBudgetCard(
    items: List<BudgetItem>,
    canAdd: Boolean,
    onAdd: () -> Unit,
    onEdit: (BudgetItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = stringResource(R.string.budget_category_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.budget_category_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 1.dp),
            )
        }
        if (items.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.budget_category_empty),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Spacer(Modifier.height(2.dp))
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    )
                }
                CategoryBudgetRow(item = item, onClick = { onEdit(item) })
            }
        }
        Spacer(Modifier.height(12.dp))
        if (canAdd) {
            AddCategoryBudgetButton(onClick = onAdd)
        } else {
            Text(
                text = stringResource(R.string.budget_category_add_disabled),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun CategoryBudgetRow(item: BudgetItem, onClick: () -> Unit) {
    val isDark = LocalQingciPalette.current.isDark
    val tint = adaptiveCustomColor(
        parseHexColor(item.color, MaterialTheme.colorScheme.primary),
        isDark,
    )
    val progress = item.progress
    val accent = levelColor(progress.level)
    val largeFont = BudgetA11y.isLargeFont(LocalDensity.current.fontScale)
    val usedText = Money.format(progress.usedDisplay)
    val budgetText = Money.format(progress.budget)
    val percentText = percentLabel(progress)
    val spoken = BudgetA11y.categoryLabel(
        name = item.name,
        amount = stringResource(R.string.budget_a11y_used_of, usedText, budgetText),
        percent = percentText,
    )
    val editAction = stringResource(R.string.budget_a11y_edit_category, item.name)
    val rowClick = onClick
    val percentBlock: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            text = percentText,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = accent,
            textAlign = TextAlign.End,
            maxLines = 1,
            autoSize = CategoryPercentAutoSize,
            modifier = modifier,
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                onClick(label = editAction) {
                    rowClick()
                    true
                }
            }
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(item.icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        if (largeFont) {
            // 200% 字体：名称与百分比一行、已用 / 额度单独一行，避免挤压分类名
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = CategoryNameAutoSize,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    percentBlock(Modifier.widthIn(min = 52.dp))
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = usedText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        autoSize = CategoryAmountAutoSize,
                    )
                    Text(
                        text = stringResource(R.string.budget_budget_suffix, budgetText),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        autoSize = CategoryAmountAutoSize,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
                Spacer(Modifier.height(7.dp))
                BudgetBar(fraction = progress.barFraction, color = accent, height = 6.dp)
            }
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = CategoryNameAutoSize,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = usedText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            autoSize = CategoryAmountAutoSize,
                        )
                        Text(
                            text = stringResource(R.string.budget_budget_suffix, budgetText),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            autoSize = CategoryAmountAutoSize,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                BudgetBar(fraction = progress.barFraction, color = accent, height = 6.dp)
            }
            Spacer(Modifier.width(10.dp))
            percentBlock(Modifier.widthIn(min = 52.dp))
        }
    }
}

@Composable
private fun AddCategoryBudgetButton(onClick: () -> Unit) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val shape = RoundedCornerShape(12.dp)
    val addLabel = stringResource(R.string.budget_a11y_add_category)
    val addClick = onClick
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .drawBehind {
                val stroke = 1.dp.toPx()
                val inset = stroke / 2f
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = inset,
                            top = inset,
                            right = size.width - inset,
                            bottom = size.height - inset,
                            cornerRadius = CornerRadius(12.dp.toPx() - inset),
                        ),
                    )
                }
                drawPath(
                    path = path,
                    color = borderColor,
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(6.dp.toPx(), 4.dp.toPx()),
                        ),
                    ),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = addLabel
                onClick {
                    addClick()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.budget_category_add),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            autoSize = AddButtonAutoSize,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

// ---------------- 弹层 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetSheetHost(
    mode: Int,
    editingTotal: BudgetItem?,
    editingCategory: BudgetItem?,
    initialCategoryId: Long?,
    addable: List<BudgetCategoryOption>,
    usedNow: Long?,
    month: YearMonth,
    errorRes: Int?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (budgetId: Long?, categoryId: Long?, amountCents: Long) -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        BudgetFormSheetContent(
            isTotal = mode == SHEET_TOTAL,
            editing = if (mode == SHEET_TOTAL) editingTotal else editingCategory,
            initialCategoryId = initialCategoryId,
            addable = addable,
            usedNow = usedNow,
            month = month,
            errorRes = errorRes,
            submitting = submitting,
            onSave = onSave,
            onDeleteRequest = onDeleteRequest,
        )
    }
}

@Composable
private fun BudgetFormSheetContent(
    isTotal: Boolean,
    editing: BudgetItem?,
    initialCategoryId: Long?,
    addable: List<BudgetCategoryOption>,
    usedNow: Long?,
    month: YearMonth,
    errorRes: Int?,
    submitting: Boolean,
    onSave: (budgetId: Long?, categoryId: Long?, amountCents: Long) -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val isEdit = editing != null
    var selectedCategoryId by rememberSaveable { mutableStateOf(initialCategoryId) }
    var amountText by rememberSaveable {
        mutableStateOf(editing?.progress?.budget?.let { Money.toPlainString(it) } ?: "")
    }
    var formatInvalid by remember { mutableStateOf(false) }

    val amountError = formatInvalid || errorRes == R.string.budget_err_amount
    val generalError = errorRes?.takeIf { it != R.string.budget_err_amount }
    val titleRes = when {
        isTotal && isEdit -> R.string.budget_sheet_total_edit
        isTotal -> R.string.budget_sheet_total_new
        isEdit -> R.string.budget_sheet_category_edit
        else -> R.string.budget_sheet_category_new
    }
    val selectedOption = addable.firstOrNull { it.id == selectedCategoryId }
    val categoryChosen = isTotal || isEdit || selectedOption != null
    val canSave = !submitting && amountText.isNotBlank() && categoryChosen

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        if (isEdit) {
            Text(
                text = stringResource(R.string.budget_month_label, month.monthValue),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))

        if (!isTotal) {
            if (editing != null) {
                BudgetCategoryBadge(item = editing)
                Spacer(Modifier.height(14.dp))
            } else {
                Text(
                    text = stringResource(R.string.budget_sheet_category_pick),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                if (addable.isEmpty()) {
                    Text(
                        text = stringResource(R.string.budget_sheet_category_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        addable.forEach { option ->
                            CategorySelectChip(
                                option = option,
                                selected = option.id == selectedCategoryId,
                                onClick = { selectedCategoryId = option.id },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        if (usedNow != null) {
            Text(
                text = stringResource(R.string.budget_sheet_used_now, Money.format(usedNow)),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }

        OutlinedTextField(
            value = amountText,
            onValueChange = { input ->
                if (input.length <= 12 && input.all { it.isDigit() || it == '.' }) {
                    amountText = input
                    formatInvalid = false
                }
            },
            singleLine = true,
            label = { Text(stringResource(R.string.budget_sheet_amount_label)) },
            prefix = {
                Text(
                    text = stringResource(R.string.editor_currency_symbol),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.budget_sheet_amount_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            isError = amountError,
            supportingText = if (amountError) {
                { Text(stringResource(R.string.budget_err_amount)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(
                if (isTotal) R.string.budget_sheet_total_hint else R.string.budget_sheet_category_hint,
            ),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))

        if (generalError != null) {
            Text(
                text = stringResource(generalError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
            )
        }
        Button(
            onClick = {
                val parsed = Money.parseToCents(amountText)
                if (parsed == null || !Money.isValidAmount(parsed)) {
                    formatInvalid = true
                } else {
                    formatInvalid = false
                    val budgetId = editing?.budgetId
                    val categoryId = when {
                        isTotal -> null
                        editing != null -> editing.categoryId
                        else -> selectedCategoryId
                    }
                    onSave(budgetId, categoryId, parsed)
                }
            },
            enabled = canSave,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(
                text = stringResource(if (submitting) R.string.common_saving else R.string.common_save),
                style = MaterialTheme.typography.titleSmall,
            )
        }

        if (isEdit) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onDeleteRequest,
                enabled = !submitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.budget_action_delete),
                    color = MaterialTheme.semanticColors.danger,
                )
            }
        }
    }
}

@Composable
private fun BudgetCategoryBadge(item: BudgetItem) {
    val isDark = LocalQingciPalette.current.isDark
    val tint = adaptiveCustomColor(
        parseHexColor(item.color, MaterialTheme.colorScheme.primary),
        isDark,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(item.icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.budget_category_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CategorySelectChip(
    option: BudgetCategoryOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val isDark = LocalQingciPalette.current.isDark
    val tint = adaptiveCustomColor(
        parseHexColor(option.color, MaterialTheme.colorScheme.primary),
        isDark,
    )
    val shape = RoundedCornerShape(18.dp)
    // 外层保留 ≥48dp 点击热区，内层仍为 34dp 视觉胶囊
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(shape)
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    },
                )
                .then(if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                .padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = QingciIcons.of(option.icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = option.name,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                autoSize = ChipTextAutoSize,
            )
        }
    }
}

// ---------------- 预览 ----------------

private fun previewBudgetState(): BudgetUiState {
    val summary = BudgetSummary(
        total = BudgetItem(
            budgetId = 1L,
            categoryId = null,
            name = "",
            icon = "",
            color = null,
            progress = BudgetProgress(budget = 400_000L, used = 326_000L),
        ),
        categories = listOf(
            BudgetItem(2L, 1L, "餐饮", "food", "#4A9D8A", BudgetProgress(budget = 60_000L, used = 56_200L)),
            BudgetItem(3L, 2L, "交通", "bus", "#5B7FD6", BudgetProgress(budget = 20_000L, used = 21_500L)),
            BudgetItem(4L, 3L, "购物", "bag", "#7B5EA7", BudgetProgress(budget = 30_000L, used = 9_000L)),
        ),
        totalUsed = 326_000L,
        addableCategories = listOf(BudgetCategoryOption(5L, "娱乐", "gamepad", "#C2603F")),
    )
    return BudgetUiState(
        loading = false,
        month = YearMonth.of(2026, 12),
        today = LocalDate.of(2026, 12, 25).toEpochDay(),
        daysLeft = 7,
        summary = summary,
    )
}

@Preview(name = "预算", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BudgetPreview() {
    QingciTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            BudgetBody(
                state = previewBudgetState(),
                onEditTotal = {},
                onAddCategory = {},
                onEditCategory = {},
            )
        }
    }
}
