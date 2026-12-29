package com.iwip.qingci.feature.recycle

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.iwip.qingci.domain.model.RecycleBinPolicy
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.launch

private const val NO_ID = -1L

/**
 * 回收站（方案 6.10）：
 * - 按删除时间倒序列出当前账本软删除的流水：原日期、分类、金额、备注与剩余保留天数；
 * - 每行可「恢复」（周期流水同日冲突时提示「当天已有同一周期流水」）或「彻底删除」（二次确认）；
 * - 顶栏「清空」彻底删除当前账本回收站全部流水（二次确认）；
 * - 30 天到期由启动维护 / 每日任务自动物理删除并清除收据文件。
 */
@Composable
fun RecycleBinScreen(
    onBack: () -> Unit,
    viewModel: RecycleBinViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingDeleteId by remember { mutableLongStateOf(NO_ID) }
    var pendingEmpty by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
    }

    LaunchedEffect(viewModel, resources) {
        viewModel.events.collect { event ->
            when (event) {
                RecycleBinEvent.Restored -> {
                    busy = false
                    showMessage(resources.getString(R.string.recycle_snack_restored))
                }
                RecycleBinEvent.RestoreConflict -> {
                    busy = false
                    showMessage(resources.getString(R.string.recycle_snack_restore_conflict))
                }
                RecycleBinEvent.RestoreFailed -> {
                    busy = false
                    showMessage(resources.getString(R.string.recycle_snack_restore_failed))
                }
                is RecycleBinEvent.Purged -> {
                    busy = false
                    pendingDeleteId = NO_ID
                    pendingEmpty = false
                    if (event.count > 0) {
                        showMessage(resources.getString(R.string.recycle_snack_purged, event.count))
                    }
                }
                RecycleBinEvent.PurgeFailed -> {
                    busy = false
                    pendingDeleteId = NO_ID
                    pendingEmpty = false
                    showMessage(resources.getString(R.string.recycle_snack_purge_failed))
                }
            }
        }
    }

    // 目标行已不在列表中（例如被其他入口恢复 / 清理）时关闭确认框
    LaunchedEffect(pendingDeleteId, state.rows, busy) {
        if (pendingDeleteId != NO_ID && !busy && state.rows.none { it.id == pendingDeleteId }) {
            pendingDeleteId = NO_ID
        }
    }

    val pendingDeleteRow = state.rows.firstOrNull { it.id == pendingDeleteId }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            RecycleTopBar(
                title = stringResource(R.string.recycle_title),
                onBack = onBack,
                onEmpty = { pendingEmpty = true },
                emptyEnabled = state.rows.isNotEmpty() && !busy,
            )
            when {
                state.loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
                state.rows.isEmpty() -> RecycleEmpty()
                else -> RecycleList(
                    state = state,
                    busy = busy,
                    onRestore = { row ->
                        busy = true
                        viewModel.restore(row)
                    },
                    onDelete = { row -> pendingDeleteId = row.id },
                )
            }
        }
    }

    // ---- 彻底删除单条确认 ----
    if (pendingDeleteRow != null) {
        val row = pendingDeleteRow
        AlertDialog(
            onDismissRequest = { if (!busy) pendingDeleteId = NO_ID },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.recycle_delete_confirm_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.recycle_delete_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        busy = true
                        viewModel.purge(row)
                    },
                    enabled = !busy,
                ) {
                    Text(
                        text = stringResource(R.string.recycle_delete_confirm_action),
                        color = MaterialTheme.semanticColors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = NO_ID }, enabled = !busy) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    // ---- 清空回收站确认 ----
    if (pendingEmpty) {
        AlertDialog(
            onDismissRequest = { if (!busy) pendingEmpty = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.recycle_empty_confirm_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.recycle_empty_confirm_message, state.rows.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        busy = true
                        viewModel.emptyAll()
                    },
                    enabled = !busy,
                ) {
                    Text(
                        text = stringResource(R.string.recycle_empty_confirm_action),
                        color = MaterialTheme.semanticColors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingEmpty = false }, enabled = !busy) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun RecycleTopBar(
    title: String,
    onBack: () -> Unit,
    onEmpty: () -> Unit,
    emptyEnabled: Boolean,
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
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (emptyEnabled) {
                TextButton(
                    onClick = onEmpty,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = stringResource(R.string.recycle_action_empty),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.semanticColors.danger,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecycleEmpty() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(74.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of("trash"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.recycle_empty_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.recycle_empty_subtitle),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RecycleList(
    state: RecycleBinUiState,
    busy: Boolean,
    onRestore: (RecycleBinRow) -> Unit,
    onDelete: (RecycleBinRow) -> Unit,
) {
    val now = System.currentTimeMillis()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "recycle_hint") {
            RecycleHintCard()
        }
        items(items = state.rows, key = { it.id }) { row ->
            RecycleRowItem(
                row = row,
                today = state.today,
                now = now,
                enabled = !busy,
                onRestore = { onRestore(row) },
                onDelete = { onDelete(row) },
            )
        }
    }
}

@Composable
private fun RecycleHintCard() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = QingciIcons.of("info"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(15.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.recycle_hint),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecycleRowItem(
    row: RecycleBinRow,
    today: Long,
    now: Long,
    enabled: Boolean,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val semantic = MaterialTheme.semanticColors
    val isDark = LocalQingciPalette.current.isDark
    val isTransfer = row.type == TxnType.TRANSFER

    val title = if (isTransfer) {
        stringResource(R.string.bills_transfer_title)
    } else {
        row.categoryName ?: stringResource(R.string.bills_category_unknown)
    }
    val iconName = if (isTransfer) "swap" else row.categoryIcon
    val tint = if (isTransfer) {
        semantic.transfer
    } else {
        adaptiveCustomColor(parseHexColor(row.categoryColor, primary), isDark)
    }
    val detail = buildList {
        add(stringResource(R.string.recycle_original_date, DateUtil.formatDateLabel(row.occurredOn, today)))
        row.note.takeIf { it.isNotBlank() }?.let(::add)
        if (isTransfer) {
            add("${row.accountName.orEmpty()} → ${row.toAccountName.orEmpty()}")
        } else {
            row.accountName?.takeIf { it.isNotBlank() }?.let(::add)
        }
    }.joinToString(" · ")

    val amountText: String
    val amountColor: Color
    when (row.type) {
        TxnType.EXPENSE -> {
            amountText = "-" + Money.format(row.amount)
            amountColor = semantic.expense
        }
        TxnType.INCOME -> {
            amountText = "+" + Money.format(row.amount)
            amountColor = semantic.income
        }
        TxnType.REFUND -> {
            amountText = "+" + Money.format(row.amount)
            amountColor = semantic.refund
        }
        TxnType.TRANSFER -> {
            amountText = Money.format(row.amount)
            amountColor = semantic.transfer
        }
    }

    val remaining = RecycleBinPolicy.remainingDays(row.deletedAt, now)
    val remainingText = if (remaining <= 0) {
        stringResource(R.string.recycle_due_soon)
    } else {
        stringResource(R.string.recycle_remaining, remaining)
    }
    val meta = stringResource(
        R.string.recycle_meta,
        DateUtil.formatDateLabel(row.deletedOn, today),
        remainingText,
    )
    val disabledColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(end = 6.dp),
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
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (row.type == TxnType.REFUND) {
                        Spacer(Modifier.width(5.dp))
                        RefundTag()
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = amountText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = amountColor,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = LocalQingciPalette.current.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 47.dp),
            )
            TextButton(
                onClick = onRestore,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 34.dp),
            ) {
                Text(
                    text = stringResource(R.string.recycle_action_restore),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (enabled) primary else disabledColor,
                )
            }
            TextButton(
                onClick = onDelete,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 34.dp),
            ) {
                Text(
                    text = stringResource(R.string.recycle_action_delete),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (enabled) semantic.danger else disabledColor,
                )
            }
        }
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
