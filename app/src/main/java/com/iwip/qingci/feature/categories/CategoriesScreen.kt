package com.iwip.qingci.feature.categories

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.domain.model.BudgetMergePolicy
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.usecase.CategoryMergeError
import com.iwip.qingci.domain.usecase.CreateCategoryUseCase
import com.iwip.qingci.domain.usecase.MergeCategoryPreviewResult
import kotlinx.coroutines.launch

/** 新建 / 编辑分类弹层的图标候选（内置线性图标，排除界面功能类图标）。 */
private val CATEGORY_ICON_CHOICES = listOf(
    "tag", "food", "bus", "cart", "basket", "home", "droplet", "phone",
    "gamepad", "pill", "bookopen", "gift", "plane", "paw", "box", "award",
    "briefcase", "trending", "envelope", "receipt", "cash", "card", "credit", "wallet",
    "bank", "book", "target", "pie", "chart", "swap", "repeat", "calendar", "file",
)

/** 分类列表行高固定，拖拽时按整行高度计算换位。 */
private val CATEGORY_ROW_HEIGHT = 60.dp

private const val SHEET_CLOSED = -1L
private const val SHEET_NEW = 0L

private data class PendingClean(val ids: List<Long>)

/**
 * 分类管理页（方案 6.5）：
 * - 支出 / 收入两组标签；组内展示未归档分类（固定行高，拖动右侧手柄排序）与已归档分类；
 * - 顶部空分类提示条：存在没有任何引用的分类时可进入「空分类清理」勾选批量删除；
 * - 右上角 ＋ 新建；点分类打开编辑弹层（名称 / 图标 / 颜色）；
 * - 归档：有启用预算时二次确认并提示一并停用，成功后 Snackbar 可撤销；
 * - 已归档分类可恢复或彻底删除；有流水 / 预算 / 规则 / 别名引用时仅可归档 / 恢复；
 * - 合并分类（方案 6.5）：从分类编辑 / 已归档弹层进入，选择同类型未归档目标后预览受影响范围，
 *   预算冲突时选择「保留目标额度 / 额度相加」，确认后单事务迁移并删除源分类。
 */
@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var sheetTargetId by rememberSaveable { mutableStateOf(SHEET_CLOSED) }
    var saveErrorRes by remember { mutableStateOf<Int?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var showCleanup by rememberSaveable { mutableStateOf(false) }
    var pendingArchiveId by rememberSaveable { mutableStateOf(-1L) }
    var pendingDeleteId by rememberSaveable { mutableStateOf(-1L) }
    var pendingClean by remember { mutableStateOf<PendingClean?>(null) }
    var mergeSourceId by rememberSaveable { mutableStateOf(-1L) }

    val editingRow = if (sheetTargetId > 0) state.allRows.firstOrNull { it.category.id == sheetTargetId } else null
    val pendingArchiveRow = state.allRows.firstOrNull { it.category.id == pendingArchiveId }
    val pendingDeleteRow = state.allRows.firstOrNull { it.category.id == pendingDeleteId }
    val mergeSourceRow = state.allRows.firstOrNull { it.category.id == mergeSourceId }

    LaunchedEffect(sheetTargetId, state.loading, state.allRows) {
        if (!state.loading && sheetTargetId > 0 && state.allRows.none { it.category.id == sheetTargetId }) {
            sheetTargetId = SHEET_CLOSED
        }
    }

    LaunchedEffect(mergeSourceId, state.loading, state.allRows, submitting) {
        // 合并成功后由事件关闭；若源分类因其他操作消失，也收起弹层
        if (!submitting && !state.loading && mergeSourceId > 0 && state.allRows.none { it.category.id == mergeSourceId }) {
            mergeSourceId = -1L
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
                CategoriesEvent.Saved -> {
                    submitting = false
                    saveErrorRes = null
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.category_snack_saved))
                }
                is CategoriesEvent.SaveFailed -> {
                    submitting = false
                    saveErrorRes = event.messageRes
                }
                is CategoriesEvent.Archived -> {
                    submitting = false
                    pendingArchiveId = -1L
                    sheetTargetId = SHEET_CLOSED
                    val message = if (event.disabledBudgets > 0) {
                        resources.getString(R.string.category_snack_archived_budget, event.name, event.disabledBudgets)
                    } else {
                        resources.getString(R.string.category_snack_archived, event.name)
                    }
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result = snackbarHostState.showSnackbar(
                            message = message,
                            actionLabel = resources.getString(R.string.common_undo),
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.restoreCategory(event.id, event.name)
                        }
                    }
                }
                is CategoriesEvent.Restored -> {
                    submitting = false
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.category_snack_restored, event.name))
                }
                is CategoriesEvent.Deleted -> {
                    submitting = false
                    pendingDeleteId = -1L
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.category_snack_deleted, event.name))
                }
                is CategoriesEvent.DeleteFailed -> {
                    submitting = false
                    pendingDeleteId = -1L
                    showMessage(resources.getString(event.messageRes))
                }
                is CategoriesEvent.Cleaned -> {
                    submitting = false
                    pendingClean = null
                    showCleanup = false
                    val message = if (event.skipped > 0) {
                        resources.getString(R.string.category_cleanup_done_skipped, event.deleted, event.skipped)
                    } else {
                        resources.getString(R.string.category_cleanup_done, event.deleted)
                    }
                    showMessage(message)
                }
                is CategoriesEvent.Merged -> {
                    submitting = false
                    mergeSourceId = -1L
                    showMessage(
                        resources.getString(
                            R.string.category_merge_done,
                            event.sourceName,
                            event.targetName,
                            event.movedTxns,
                        ),
                    )
                }
                is CategoriesEvent.MergeFailed -> {
                    submitting = false
                    showMessage(resources.getString(event.messageRes))
                }
                is CategoriesEvent.Error -> {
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
            CategoryTopBar(
                title = stringResource(R.string.categories_title),
                onBack = onBack,
                onAdd = {
                    saveErrorRes = null
                    sheetTargetId = SHEET_NEW
                },
            )
            CategoryTypeTabs(
                selected = state.type,
                onSelect = viewModel::selectType,
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .padding(top = 2.dp, bottom = 4.dp),
            )
            if (state.loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                CategoryBody(
                    state = state,
                    onRowClick = { row ->
                        saveErrorRes = null
                        sheetTargetId = row.category.id
                    },
                    onCleanupClick = { showCleanup = true },
                    onReorder = { ids -> viewModel.reorderCategories(state.type, ids) },
                )
            }
        }
    }

    // ---- 新建 / 编辑分类弹层 ----
    if (sheetTargetId != SHEET_CLOSED) {
        val type = state.type
        val defaultColor = SeedData.CATEGORY_PALETTE[
            state.allRows.count { it.category.type == type } % SeedData.CATEGORY_PALETTE.size
        ]
        key(sheetTargetId, type) {
            CategorySheetHost(
                editingRow = editingRow,
                newType = type,
                defaultColor = defaultColor,
                errorRes = saveErrorRes,
                submitting = submitting,
                onDismiss = { if (!submitting) sheetTargetId = SHEET_CLOSED },
                onSave = { name, icon, color ->
                    submitting = true
                    saveErrorRes = null
                    viewModel.saveCategory(
                        categoryId = editingRow?.category?.id,
                        type = editingRow?.category?.type ?: type,
                        rawName = name,
                        icon = icon,
                        color = color,
                    )
                },
                onArchiveRequest = { row -> pendingArchiveId = row.category.id },
                onDeleteRequest = { row -> pendingDeleteId = row.category.id },
                onRestore = { row ->
                    submitting = true
                    viewModel.restoreCategory(row.category.id, row.category.name)
                },
                onMergeRequest = { row ->
                    saveErrorRes = null
                    sheetTargetId = SHEET_CLOSED
                    mergeSourceId = row.category.id
                },
            )
        }
    }

    // ---- 合并分类弹层 ----
    if (mergeSourceRow != null) {
        val row = mergeSourceRow
        val mergeTargets = state.allRows.filter {
            it.category.id != row.category.id &&
                it.category.type == row.category.type &&
                !it.category.archived
        }
        CategoryMergeSheet(
            source = row,
            targets = mergeTargets,
            submitting = submitting,
            onDismiss = { if (!submitting) mergeSourceId = -1L },
            errorRes = { viewModel.mergeErrorRes(it) },
            onPreview = viewModel::previewMerge,
            onConfirm = { sourceId, targetId, policy ->
                submitting = true
                viewModel.mergeCategory(sourceId, targetId, policy)
            },
        )
    }

    // ---- 空分类清理弹层 ----
    if (showCleanup) {
        CategoryCleanupSheet(
            empties = state.emptyRows,
            submitting = submitting,
            type = state.type,
            onDismiss = { if (!submitting) showCleanup = false },
            onConfirm = { ids -> pendingClean = PendingClean(ids) },
        )
    }

    // ---- 归档确认 ----
    if (pendingArchiveRow != null) {
        val row = pendingArchiveRow
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingArchiveId = -1L },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.category_archive_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = if (row.enabledBudgetCount > 0) {
                        stringResource(R.string.category_archive_confirm_budget, row.enabledBudgetCount, row.category.name)
                    } else {
                        stringResource(R.string.category_archive_confirm_plain, row.category.name)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.archiveCategory(row) },
                    enabled = !submitting,
                ) {
                    Text(stringResource(R.string.category_action_archive))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingArchiveId = -1L }, enabled = !submitting) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    // ---- 彻底删除确认 ----
    if (pendingDeleteRow != null) {
        val row = pendingDeleteRow
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingDeleteId = -1L },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.category_delete_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.category_delete_confirm_message, row.category.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.deleteCategory(row)
                    },
                    enabled = !submitting,
                ) {
                    Text(stringResource(R.string.category_action_delete), color = MaterialTheme.semanticColors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = -1L }, enabled = !submitting) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    // ---- 空分类清理确认 ----
    pendingClean?.let { clean ->
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingClean = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.category_cleanup_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.category_cleanup_confirm_message, clean.ids.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.cleanEmptyCategories(clean.ids)
                    },
                    enabled = !submitting,
                ) {
                    Text(stringResource(R.string.category_action_delete), color = MaterialTheme.semanticColors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClean = null }, enabled = !submitting) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

// ---------------- 列表主体（拖拽排序） ----------------

@Composable
private fun CategoryBody(
    state: CategoriesUiState,
    onRowClick: (CategoryRow) -> Unit,
    onCleanupClick: () -> Unit,
    onReorder: (List<Long>) -> Unit,
) {
    val activeRows = state.activeRows
    val archivedRows = state.archivedRows
    val empties = state.emptyRows
    val rowHeightPx = with(LocalDensity.current) { CATEGORY_ROW_HEIGHT.toPx() }

    // 本地顺序：仅用于拖拽过程中的即时换位，库中顺序变化（或切换分组）时重置
    var ordered by remember { mutableStateOf(activeRows) }
    var draggingId by remember { mutableStateOf(-1L) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeRows, state.type) {
        if (draggingId == -1L) ordered = activeRows
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (empties.isNotEmpty()) {
            CleanupTipCard(
                count = empties.size,
                onClick = onCleanupClick,
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .padding(top = 8.dp),
            )
        }
        if (activeRows.isEmpty() && archivedRows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.categories_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
            ) {
                if (activeRows.size > 1) {
                    item(key = "hint") {
                        Text(
                            text = stringResource(R.string.categories_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 4.dp),
                        )
                    }
                }
                itemsIndexed(ordered, key = { _, row -> row.category.id }) { _, row ->
                    val isDragging = row.category.id == draggingId
                    CategoryRowItem(
                        row = row,
                        onClick = { onRowClick(row) },
                        modifier = Modifier
                            .height(CATEGORY_ROW_HEIGHT)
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
                                    .size(46.dp)
                                    .pointerInput(row.category.id) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingId = row.category.id
                                                dragOffset = 0f
                                            },
                                            onDragEnd = {
                                                val ids = ordered.map { it.category.id }
                                                draggingId = -1L
                                                dragOffset = 0f
                                                if (ids != activeRows.map { it.category.id }) onReorder(ids)
                                            },
                                            onDragCancel = {
                                                draggingId = -1L
                                                dragOffset = 0f
                                                ordered = activeRows
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffset += dragAmount.y
                                                val from = ordered.indexOfFirst { it.category.id == row.category.id }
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
                                    contentDescription = stringResource(R.string.categories_drag_desc),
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
                            text = stringResource(R.string.categories_archived_header, archivedRows.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 4.dp),
                        )
                    }
                    items(archivedRows, key = { "archived_${it.category.id}" }) { row ->
                        CategoryRowItem(
                            row = row,
                            onClick = { onRowClick(row) },
                            modifier = Modifier.height(CATEGORY_ROW_HEIGHT),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRowItem(
    row: CategoryRow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    val isDark = LocalQingciPalette.current.isDark
    val archived = row.category.archived
    val baseTint = adaptiveCustomColor(
        parseHexColor(row.category.color, MaterialTheme.colorScheme.primary),
        isDark,
    )
    val tint = if (archived) baseTint.copy(alpha = 0.55f) else baseTint
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = if (archived) 0.08f else 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(row.category.icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.category.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (archived) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.categories_archived_tag),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (row.isUsed) {
                stringResource(R.string.categories_usage, row.activeTxnCount)
            } else {
                stringResource(R.string.categories_unused)
            },
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (dragHandle != null) {
            dragHandle()
        } else {
            Spacer(Modifier.width(42.dp))
        }
    }
}

@Composable
private fun CleanupTipCard(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = QingciIcons.of("trash"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.categories_empty_tip, count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
        )
        TextButton(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.categories_empty_action),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
private fun CategoryTypeTabs(
    selected: CategoryType,
    onSelect: (CategoryType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
    ) {
        CategoryType.entries.forEach { type ->
            val isSelected = type == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(type) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (type == CategoryType.EXPENSE) R.string.categories_tab_expense else R.string.categories_tab_income,
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------- 弹层 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategorySheetHost(
    editingRow: CategoryRow?,
    newType: CategoryType,
    defaultColor: String,
    errorRes: Int?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String, color: String) -> Unit,
    onArchiveRequest: (CategoryRow) -> Unit,
    onDeleteRequest: (CategoryRow) -> Unit,
    onRestore: (CategoryRow) -> Unit,
    onMergeRequest: (CategoryRow) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        if (editingRow != null && editingRow.category.archived) {
            ArchivedCategorySheetContent(
                row = editingRow,
                submitting = submitting,
                onRestore = { onRestore(editingRow) },
                onDeleteRequest = { onDeleteRequest(editingRow) },
                onMergeRequest = { onMergeRequest(editingRow) },
            )
        } else {
            CategoryFormSheetContent(
                initial = editingRow,
                type = editingRow?.category?.type ?: newType,
                defaultColor = defaultColor,
                errorRes = errorRes,
                submitting = submitting,
                onSave = onSave,
                onArchiveRequest = { editingRow?.let(onArchiveRequest) },
                onDeleteRequest = { editingRow?.let(onDeleteRequest) },
                onMergeRequest = { editingRow?.let(onMergeRequest) },
            )
        }
    }
}

@Composable
private fun ArchivedCategorySheetContent(
    row: CategoryRow,
    submitting: Boolean,
    onRestore: () -> Unit,
    onDeleteRequest: () -> Unit,
    onMergeRequest: () -> Unit,
) {
    val isDark = LocalQingciPalette.current.isDark
    val tint = adaptiveCustomColor(
        parseHexColor(row.category.color, MaterialTheme.colorScheme.primary),
        isDark,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(R.string.category_sheet_archived),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QingciIcons.of(row.category.icon),
                    contentDescription = null,
                    tint = tint.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.category.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "${row.category.type.label} · ${stringResource(R.string.categories_archived_tag)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.category_archived_hint),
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
            Text(stringResource(R.string.category_action_restore))
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onMergeRequest,
            enabled = !submitting,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
        ) {
            Icon(
                imageVector = QingciIcons.of("swap"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.category_action_merge))
        }
        Spacer(Modifier.height(10.dp))
        if (row.canDelete) {
            OutlinedButton(
                onClick = onDeleteRequest,
                enabled = !submitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Text(
                    text = stringResource(R.string.category_action_delete),
                    color = MaterialTheme.semanticColors.danger,
                )
            }
        } else {
            Text(
                text = stringResource(R.string.category_archived_cannot_delete_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun CategoryFormSheetContent(
    initial: CategoryRow?,
    type: CategoryType,
    defaultColor: String,
    errorRes: Int?,
    submitting: Boolean,
    onSave: (name: String, icon: String, color: String) -> Unit,
    onArchiveRequest: () -> Unit,
    onDeleteRequest: () -> Unit,
    onMergeRequest: () -> Unit,
) {
    val isDark = LocalQingciPalette.current.isDark
    val start = initial?.category
    var name by rememberSaveable { mutableStateOf(start?.name ?: "") }
    var iconName by rememberSaveable {
        mutableStateOf(start?.icon?.takeIf { it.isNotBlank() } ?: CreateCategoryUseCase.DEFAULT_ICON)
    }
    var colorHex by rememberSaveable {
        mutableStateOf(start?.color?.takeIf { it.isNotBlank() } ?: defaultColor)
    }
    val nameError = errorRes == R.string.category_err_empty ||
        errorRes == R.string.category_err_long ||
        errorRes == R.string.category_err_dup ||
        errorRes == R.string.category_err_archived
    val generalError = errorRes?.takeIf { !nameError }
    val selectedTint = adaptiveCustomColor(
        parseHexColor(colorHex, MaterialTheme.colorScheme.primary),
        isDark,
    )
    val colorChoices = (listOf(defaultColor) + SeedData.CATEGORY_PALETTE).distinct()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(if (initial == null) R.string.category_sheet_new else R.string.category_sheet_edit),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (initial == null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.category_new_type_hint,
                    stringResource(if (type == CategoryType.EXPENSE) R.string.categories_tab_expense else R.string.categories_tab_income),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 16) name = it },
            singleLine = true,
            label = { Text(stringResource(R.string.category_name_label)) },
            placeholder = { Text(stringResource(R.string.category_name_placeholder), style = MaterialTheme.typography.bodyMedium) },
            isError = nameError,
            supportingText = if (nameError && errorRes != null) {
                { Text(stringResource(errorRes)) }
            } else null,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.category_icon_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CATEGORY_ICON_CHOICES.forEach { choice ->
                val selected = choice == iconName
                val shape = RoundedCornerShape(13.dp)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(shape)
                        .background(if (selected) selectedTint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .then(if (selected) Modifier.border(1.5.dp, selectedTint, shape) else Modifier)
                        .clickable { iconName = choice },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = QingciIcons.of(choice),
                        contentDescription = null,
                        tint = if (selected) selectedTint else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.category_color_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            colorChoices.forEach { hex ->
                val circleColor = parseHexColor(hex, MaterialTheme.colorScheme.primary)
                val selected = hex.equals(colorHex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier)
                        .clickable { colorHex = hex }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(circleColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = QingciIcons.of("check"),
                                contentDescription = null,
                                tint = if (circleColor.luminance() > 0.55f) Color(0xFF16211D) else Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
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
            onClick = { onSave(name, iconName, colorHex) },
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
                onClick = onMergeRequest,
                enabled = !submitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Icon(
                    imageVector = QingciIcons.of("swap"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.category_action_merge))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onArchiveRequest,
                    enabled = !submitting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    Text(stringResource(R.string.category_action_archive))
                }
                if (initial.canDelete) {
                    OutlinedButton(
                        onClick = onDeleteRequest,
                        enabled = !submitting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.category_action_delete),
                            color = MaterialTheme.semanticColors.danger,
                        )
                    }
                }
            }
            if (!initial.canDelete) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.category_cannot_delete_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryCleanupSheet(
    empties: List<CategoryRow>,
    submitting: Boolean,
    type: CategoryType,
    onDismiss: () -> Unit,
    onConfirm: (List<Long>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val allIds = empties.map { it.category.id }
    var selected by remember { mutableStateOf(allIds.toSet()) }
    LaunchedEffect(allIds) {
        // 列表变化（如别处删除）后仅保留仍存在的选中项
        selected = selected.intersect(allIds.toSet())
        if (selected.isEmpty() && allIds.isNotEmpty()) selected = allIds.toSet()
    }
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
                text = stringResource(R.string.category_cleanup_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.category_cleanup_sub),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            if (empties.isEmpty()) {
                Text(
                    text = stringResource(R.string.category_cleanup_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
            } else {
                val allSelected = selected.size == allIds.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selected = if (allSelected) emptySet() else allIds.toSet() }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = allSelected,
                        onCheckedChange = { selected = if (it) allIds.toSet() else emptySet() },
                    )
                    Text(
                        text = stringResource(R.string.category_cleanup_select_all),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.categories_tab_label, type.label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    empties.forEach { row ->
                        val checked = row.category.id in selected
                        val toggle = {
                            selected = if (checked) selected - row.category.id else selected + row.category.id
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { toggle() }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { toggle() })
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        adaptiveCustomColor(
                                            parseHexColor(row.category.color, MaterialTheme.colorScheme.primary),
                                            LocalQingciPalette.current.isDark,
                                        ).copy(alpha = 0.14f),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = QingciIcons.of(row.category.icon),
                                    contentDescription = null,
                                    tint = adaptiveCustomColor(
                                        parseHexColor(row.category.color, MaterialTheme.colorScheme.primary),
                                        LocalQingciPalette.current.isDark,
                                    ),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = row.category.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.categories_unused),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onConfirm(selected.toList()) },
                    enabled = selected.isNotEmpty() && !submitting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.category_cleanup_button, selected.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryMergeSheet(
    source: CategoryRow,
    targets: List<CategoryRow>,
    submitting: Boolean,
    onDismiss: () -> Unit,
    errorRes: (CategoryMergeError) -> Int,
    onPreview: suspend (Long, Long) -> MergeCategoryPreviewResult,
    onConfirm: (sourceId: Long, targetId: Long, policy: BudgetMergePolicy?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var targetId by rememberSaveable { mutableStateOf(-1L) }
    var loadingPreview by remember { mutableStateOf(false) }
    var previewResult by remember { mutableStateOf<MergeCategoryPreviewResult?>(null) }
    var policy by remember { mutableStateOf<BudgetMergePolicy?>(null) }

    LaunchedEffect(targetId) {
        policy = null
        previewResult = null
        loadingPreview = false
        if (targetId > 0) {
            loadingPreview = true
            previewResult = onPreview(source.category.id, targetId)
            loadingPreview = false
        }
    }

    val preview = (previewResult as? MergeCategoryPreviewResult.Preview)?.preview
    val previewError = (previewResult as? MergeCategoryPreviewResult.Invalid)?.error
    val needsPolicy = preview?.requiresBudgetPolicy == true
    val canConfirm = !submitting && targetId > 0 && !loadingPreview && preview != null &&
        (!needsPolicy || policy != null)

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
                .padding(bottom = 26.dp),
        ) {
            Text(
                text = stringResource(R.string.category_merge_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.category_merge_subtitle, source.category.name),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.category_merge_target_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            if (targets.isEmpty()) {
                Text(
                    text = stringResource(R.string.category_merge_no_target),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 14.dp),
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    targets.forEach { target ->
                        MergeTargetChip(
                            name = target.category.name,
                            icon = target.category.icon,
                            color = target.category.color,
                            selected = target.category.id == targetId,
                            enabled = !submitting,
                            onClick = { targetId = target.category.id },
                        )
                    }
                }
            }

            when {
                loadingPreview -> {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.category_merge_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                previewError != null -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(errorRes(previewError)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                preview != null -> {
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .padding(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.category_merge_preview_title, preview.targetName),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(8.dp))
                        MergeStatRow(
                            text = stringResource(R.string.category_merge_txn_count, preview.txnCount),
                        )
                        if (preview.trashedTxnCount > 0) {
                            MergeStatRow(
                                text = stringResource(R.string.category_merge_txn_trash, preview.trashedTxnCount),
                                subdued = true,
                            )
                        }
                        MergeStatRow(
                            text = stringResource(R.string.category_merge_rule_count, preview.ruleCount),
                        )
                        MergeStatRow(
                            text = stringResource(R.string.category_merge_alias_count, preview.aliasCount),
                        )
                        Spacer(Modifier.height(4.dp))
                        val budgetText = when {
                            preview.requiresBudgetPolicy -> stringResource(
                                R.string.category_merge_budget_conflict,
                                preview.budgetConflictCount,
                            )
                            preview.sourceBudgetCount > 0 -> stringResource(
                                R.string.category_merge_budget_migrate,
                                preview.sourceBudgetCount,
                            )
                            else -> stringResource(R.string.category_merge_budget_none)
                        }
                        Text(
                            text = budgetText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (preview.requiresBudgetPolicy) {
                                MaterialTheme.semanticColors.warning
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (preview.requiresBudgetPolicy) {
                        Spacer(Modifier.height(12.dp))
                        MergePolicyOption(
                            title = stringResource(R.string.category_merge_policy_keep),
                            description = stringResource(R.string.category_merge_policy_keep_desc),
                            selected = policy == BudgetMergePolicy.KEEP_TARGET,
                            enabled = !submitting,
                            onClick = { policy = BudgetMergePolicy.KEEP_TARGET },
                        )
                        MergePolicyOption(
                            title = stringResource(R.string.category_merge_policy_sum),
                            description = stringResource(R.string.category_merge_policy_sum_desc),
                            selected = policy == BudgetMergePolicy.SUM,
                            enabled = !submitting,
                            onClick = { policy = BudgetMergePolicy.SUM },
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = {
                    if (targetId > 0) {
                        onConfirm(source.category.id, targetId, if (needsPolicy) policy else null)
                    }
                },
                enabled = canConfirm,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = stringResource(if (submitting) R.string.common_saving else R.string.category_merge_confirm),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}

@Composable
private fun MergeTargetChip(
    name: String,
    icon: String,
    color: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint = adaptiveCustomColor(
        parseHexColor(color, MaterialTheme.colorScheme.primary),
        LocalQingciPalette.current.isDark,
    )
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = QingciIcons.of(icon),
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else tint,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun MergeStatRow(
    text: String,
    subdued: Boolean = false,
) {
    Row(
        modifier = Modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(
                    if (subdued) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                    },
                ),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = if (subdued) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            } else {
                MaterialTheme.colorScheme.onBackground
            },
        )
    }
}

@Composable
private fun MergePolicyOption(
    title: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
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
private fun CategoryTopBar(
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
                contentDescription = stringResource(R.string.categories_add_desc),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
