package com.iwip.qingci.feature.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.semanticColors
import com.iwip.qingci.domain.model.LedgerRules
import kotlinx.coroutines.launch

/** 新建 / 编辑账本弹层的图标候选（均为 QingciIcons 内置线性图标）。 */
private val LEDGER_ICON_CHOICES = listOf(
    "book", "home", "plane", "gift", "briefcase", "wallet", "bank", "card",
    "tag", "envelope", "target", "trending", "globe", "calendar", "box", "award",
)

/** 账本列表行高固定，拖拽时按整行高度计算换位。 */
private val LEDGER_ROW_HEIGHT = 64.dp

private const val SHEET_CLOSED = -1L
private const val SHEET_NEW = 0L

/**
 * 账本管理页（方案 5.5 / 6.6）：
 * - 未归档账本列表（固定行高，按住右侧手柄拖拽排序）：当前账本带「当前」标，点行切换当前账本；
 * - 右上角 ＋ 新建；行尾编辑按钮打开编辑弹层（名称 ≤10 字、重名提示、图标），编辑弹层内可归档；
 * - 归档：最后一个未归档账本禁止归档；归档当前账本自动切到下一个未归档账本；
 * - 已归档账本分组：点行打开弹层可恢复或彻底删除；彻底删除需输入账本名确认。
 */
@Composable
fun LedgerScreen(
    onBack: () -> Unit,
    viewModel: LedgerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var sheetTargetId by rememberSaveable { mutableStateOf(SHEET_CLOSED) }
    var saveErrorRes by remember { mutableStateOf<Int?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var pendingArchiveId by rememberSaveable { mutableStateOf(-1L) }
    var pendingDeleteId by rememberSaveable { mutableStateOf(-1L) }
    var deleteInput by rememberSaveable { mutableStateOf("") }
    var blockedLastActive by rememberSaveable { mutableStateOf(false) }

    val editingRow = if (sheetTargetId > 0) state.rows.firstOrNull { it.ledger.id == sheetTargetId } else null
    val pendingArchiveRow = state.rows.firstOrNull { it.ledger.id == pendingArchiveId }
    val pendingDeleteRow = state.rows.firstOrNull { it.ledger.id == pendingDeleteId }

    LaunchedEffect(sheetTargetId, state.loading, state.rows) {
        if (!state.loading && sheetTargetId > 0 && state.rows.none { it.ledger.id == sheetTargetId }) {
            sheetTargetId = SHEET_CLOSED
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
                is LedgerEvent.Saved -> {
                    submitting = false
                    saveErrorRes = null
                    sheetTargetId = SHEET_CLOSED
                    val message = when {
                        event.created && event.switched ->
                            resources.getString(R.string.ledger_snack_created_switched, event.name)
                        event.created -> resources.getString(R.string.ledger_snack_created, event.name)
                        else -> resources.getString(R.string.ledger_snack_renamed)
                    }
                    showMessage(message)
                }
                is LedgerEvent.SaveFailed -> {
                    submitting = false
                    saveErrorRes = event.messageRes
                }
                is LedgerEvent.Switched -> {
                    showMessage(resources.getString(R.string.ledger_snack_switched, event.name))
                }
                is LedgerEvent.Archived -> {
                    submitting = false
                    pendingArchiveId = -1L
                    sheetTargetId = SHEET_CLOSED
                    val message = if (event.switchedTo != null) {
                        resources.getString(R.string.ledger_snack_archived_switched, event.name, event.switchedTo)
                    } else {
                        resources.getString(R.string.ledger_snack_archived, event.name)
                    }
                    showMessage(message)
                }
                is LedgerEvent.ArchiveFailed -> {
                    submitting = false
                    pendingArchiveId = -1L
                    showMessage(resources.getString(event.messageRes))
                }
                is LedgerEvent.Restored -> {
                    submitting = false
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.ledger_snack_restored, event.name))
                }
                is LedgerEvent.Deleted -> {
                    submitting = false
                    pendingDeleteId = -1L
                    deleteInput = ""
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.ledger_snack_deleted, event.name))
                }
                is LedgerEvent.DeleteFailed -> {
                    submitting = false
                    pendingDeleteId = -1L
                    deleteInput = ""
                    showMessage(resources.getString(event.messageRes))
                }
                is LedgerEvent.Error -> {
                    submitting = false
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
            LedgerTopBar(
                title = stringResource(R.string.ledgers_title),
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
                LedgerBody(
                    state = state,
                    onRowClick = { row ->
                        if (row.ledger.archived) {
                            saveErrorRes = null
                            sheetTargetId = row.ledger.id
                        } else {
                            viewModel.selectLedger(row)
                        }
                    },
                    onEditClick = { row ->
                        saveErrorRes = null
                        sheetTargetId = row.ledger.id
                    },
                    onReorder = { ids -> viewModel.reorderLedgers(ids) },
                )
            }
        }
    }

    // ---- 新建 / 编辑账本弹层 ----
    if (sheetTargetId != SHEET_CLOSED) {
        key(sheetTargetId) {
            LedgerSheetHost(
                editingRow = editingRow,
                errorRes = saveErrorRes,
                submitting = submitting,
                onDismiss = { if (!submitting) sheetTargetId = SHEET_CLOSED },
                onSave = { name, icon ->
                    submitting = true
                    saveErrorRes = null
                    viewModel.saveLedger(editingRow?.ledger?.id, name, icon)
                },
                onArchiveRequest = { row ->
                    if (state.activeCount <= 1) {
                        blockedLastActive = true
                    } else {
                        pendingArchiveId = row.ledger.id
                    }
                },
                onRestore = { row ->
                    submitting = true
                    viewModel.restoreLedger(row)
                },
                onDeleteRequest = { row ->
                    deleteInput = ""
                    pendingDeleteId = row.ledger.id
                },
            )
        }
    }

    // ---- 最后一个未归档账本：禁止归档 ----
    if (blockedLastActive) {
        AlertDialog(
            onDismissRequest = { blockedLastActive = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.ledger_last_active_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.ledger_last_active_reason),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = { blockedLastActive = false }) {
                    Text(stringResource(R.string.common_got_it))
                }
            },
        )
    }

    // ---- 归档确认 ----
    if (pendingArchiveRow != null) {
        val row = pendingArchiveRow
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingArchiveId = -1L },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.ledger_archive_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.ledger_archive_confirm_message, row.ledger.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.archiveLedger(row)
                    },
                    enabled = !submitting,
                ) {
                    Text(stringResource(R.string.ledger_action_archive))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingArchiveId = -1L }, enabled = !submitting) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    // ---- 彻底删除确认（需输入账本名） ----
    if (pendingDeleteRow != null) {
        val row = pendingDeleteRow
        val confirmed = deleteInput.trim() == row.ledger.name
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingDeleteId = -1L },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.ledger_delete_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text(
                        text = stringResource(
                            R.string.ledger_delete_confirm_message,
                            row.ledger.name,
                            row.txnCount,
                            row.accountCount,
                            row.budgetCount,
                            row.ruleCount,
                            row.receiptCount,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = deleteInput,
                        onValueChange = { deleteInput = it },
                        enabled = !submitting,
                        singleLine = true,
                        label = { Text(stringResource(R.string.ledger_delete_input_label, row.ledger.name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.deleteLedger(row)
                    },
                    enabled = confirmed && !submitting,
                ) {
                    Text(
                        text = stringResource(R.string.ledger_delete_confirm_action),
                        color = if (confirmed && !submitting) {
                            MaterialTheme.semanticColors.danger
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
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
}

// ---------------- 列表主体（拖拽排序） ----------------

@Composable
private fun LedgerBody(
    state: LedgerUiState,
    onRowClick: (LedgerRow) -> Unit,
    onEditClick: (LedgerRow) -> Unit,
    onReorder: (List<Long>) -> Unit,
) {
    val activeRows = state.activeRows
    val archivedRows = state.archivedRows
    val rowHeightPx = with(LocalDensity.current) { LEDGER_ROW_HEIGHT.toPx() }

    // 本地顺序：仅用于拖拽过程中的即时换位，库中顺序变化时重置
    var ordered by remember { mutableStateOf(activeRows) }
    var draggingId by remember { mutableStateOf(-1L) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeRows) {
        if (draggingId == -1L) ordered = activeRows
    }

    if (activeRows.isEmpty() && archivedRows.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.ledgers_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
        ) {
            if (activeRows.size > 1) {
                item(key = "hint") {
                    Text(
                        text = stringResource(R.string.ledgers_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                        modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 4.dp),
                    )
                }
            }
            itemsIndexed(ordered, key = { _, row -> row.ledger.id }) { _, row ->
                val isDragging = row.ledger.id == draggingId
                LedgerRowItem(
                    row = row,
                    onClick = { onRowClick(row) },
                    onEditClick = { onEditClick(row) },
                    modifier = Modifier
                        .height(LEDGER_ROW_HEIGHT)
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                        .then(
                            if (isDragging) {
                                Modifier
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                            } else {
                                Modifier
                            },
                        ),
                    dragHandle = {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .pointerInput(row.ledger.id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggingId = row.ledger.id
                                            dragOffset = 0f
                                        },
                                        onDragEnd = {
                                            val ids = ordered.map { it.ledger.id }
                                            draggingId = -1L
                                            dragOffset = 0f
                                            if (ids != activeRows.map { it.ledger.id }) onReorder(ids)
                                        },
                                        onDragCancel = {
                                            draggingId = -1L
                                            dragOffset = 0f
                                            ordered = activeRows
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffset += dragAmount.y
                                            val from = ordered.indexOfFirst { it.ledger.id == row.ledger.id }
                                            if (from >= 0) {
                                                val shift = (dragOffset / rowHeightPx).toInt()
                                                if (shift != 0) {
                                                    val target = (from + shift).coerceIn(0, ordered.lastIndex)
                                                    if (target != from) {
                                                        val mutable = ordered.toMutableList()
                                                        val moved = mutable.removeAt(from)
                                                        mutable.add(target, moved)
                                                        ordered = mutable
                                                        dragOffset -= (target - from) * rowHeightPx
                                                    } else {
                                                        // 已到列表边界：抵消多余位移，避免松手回弹
                                                        dragOffset = 0f
                                                    }
                                                }
                                            }
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = QingciIcons.of("more"),
                                contentDescription = stringResource(R.string.ledgers_drag_desc),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(90f),
                            )
                        }
                    },
                )
            }
            if (archivedRows.isNotEmpty()) {
                item(key = "archived_header") {
                    Text(
                        text = stringResource(R.string.ledgers_archived_header, archivedRows.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 4.dp),
                    )
                }
                items(archivedRows, key = { "archived_${it.ledger.id}" }) { row ->
                    LedgerRowItem(
                        row = row,
                        onClick = { onRowClick(row) },
                        onEditClick = null,
                        modifier = Modifier.height(LEDGER_ROW_HEIGHT),
                    )
                }
            }
        }
    }
}

@Composable
private fun LedgerRowItem(
    row: LedgerRow,
    onClick: () -> Unit,
    onEditClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    val archived = row.ledger.archived
    val current = row.isCurrent && !archived
    val iconBg = if (current) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    }
    val iconTint = when {
        archived -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        current -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(row.ledger.icon.ifBlank { LedgerRules.DEFAULT_ICON }),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.ledger.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (current) {
                    Spacer(Modifier.width(6.dp))
                    LedgerTag(text = stringResource(R.string.ledgers_current_tag), emphasis = true)
                }
                if (archived) {
                    Spacer(Modifier.width(6.dp))
                    LedgerTag(text = stringResource(R.string.ledgers_archived_tag), emphasis = false)
                }
            }
            Spacer(Modifier.height(1.dp))
            Text(
                text = stringResource(R.string.ledgers_sub, row.txnCount, row.accountCount),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onEditClick != null) {
            IconButton(onClick = onEditClick, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = QingciIcons.of("edit"),
                    contentDescription = stringResource(R.string.ledgers_edit_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        if (dragHandle != null) {
            dragHandle()
        } else if (archived) {
            Icon(
                imageVector = QingciIcons.of("chev-right"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier
                    .padding(start = 10.dp, end = 14.dp)
                    .size(16.dp),
            )
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun LedgerTag(text: String, emphasis: Boolean) {
    Text(
        text = text,
        fontSize = 10.sp,
        color = if (emphasis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (emphasis) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
            )
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

// ---------------- 弹层 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerSheetHost(
    editingRow: LedgerRow?,
    errorRes: Int?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String) -> Unit,
    onArchiveRequest: (LedgerRow) -> Unit,
    onRestore: (LedgerRow) -> Unit,
    onDeleteRequest: (LedgerRow) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        if (editingRow != null && editingRow.ledger.archived) {
            ArchivedLedgerSheetContent(
                row = editingRow,
                submitting = submitting,
                onRestore = { onRestore(editingRow) },
                onDeleteRequest = { onDeleteRequest(editingRow) },
            )
        } else {
            LedgerFormSheetContent(
                initial = editingRow,
                errorRes = errorRes,
                submitting = submitting,
                onSave = onSave,
                onArchiveRequest = { editingRow?.let(onArchiveRequest) },
            )
        }
    }
}

@Composable
private fun ArchivedLedgerSheetContent(
    row: LedgerRow,
    submitting: Boolean,
    onRestore: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(R.string.ledger_sheet_archived),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QingciIcons.of(row.ledger.icon.ifBlank { LedgerRules.DEFAULT_ICON }),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.ledger.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.ledger_archived_usage, row.txnCount, row.accountCount),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.ledger_archived_hint),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onRestore,
            enabled = !submitting,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(stringResource(R.string.ledger_action_restore))
        }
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
                text = stringResource(R.string.ledger_action_delete),
                color = MaterialTheme.semanticColors.danger,
            )
        }
    }
}

@Composable
private fun LedgerFormSheetContent(
    initial: LedgerRow?,
    errorRes: Int?,
    submitting: Boolean,
    onSave: (name: String, icon: String) -> Unit,
    onArchiveRequest: () -> Unit,
) {
    val start = initial?.ledger
    var name by rememberSaveable { mutableStateOf(start?.name ?: "") }
    var iconName by rememberSaveable {
        mutableStateOf(start?.icon?.takeIf { it.isNotBlank() } ?: LedgerRules.DEFAULT_ICON)
    }
    val nameError = errorRes == R.string.ledger_err_empty ||
        errorRes == R.string.ledger_err_long ||
        errorRes == R.string.ledger_err_dup
    val generalError = errorRes?.takeIf { !nameError }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(if (initial == null) R.string.ledger_sheet_new else R.string.ledger_sheet_edit),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (initial == null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.ledger_new_hint),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 20) name = it },
            singleLine = true,
            label = { Text(stringResource(R.string.ledger_name_label)) },
            placeholder = { Text(stringResource(R.string.ledger_name_placeholder), style = MaterialTheme.typography.bodyMedium) },
            isError = nameError,
            supportingText = if (nameError && errorRes != null) {
                { Text(stringResource(errorRes)) }
            } else null,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.ledger_icon_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LEDGER_ICON_CHOICES.forEach { choice ->
                val selected = choice == iconName
                val shape = RoundedCornerShape(13.dp)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(shape)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                        )
                        .then(if (selected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                        .clickable { iconName = choice },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = QingciIcons.of(choice),
                        contentDescription = null,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.ledger_form_note),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
        )
        Spacer(Modifier.height(16.dp))

        if (generalError != null) {
            Text(
                text = stringResource(generalError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
            )
        }
        Button(
            onClick = { onSave(name, iconName) },
            enabled = !submitting && name.isNotBlank(),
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

        if (initial != null) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onArchiveRequest,
                enabled = !submitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Text(stringResource(R.string.ledger_action_archive))
            }
        }
    }
}

@Composable
private fun LedgerTopBar(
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
                contentDescription = stringResource(R.string.ledgers_add_desc),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
