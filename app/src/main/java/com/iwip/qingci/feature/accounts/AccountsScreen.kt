package com.iwip.qingci.feature.accounts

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalResources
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
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.AccountVisuals
import kotlinx.coroutines.launch

/** 新建账户弹层的图标候选（均为 QingciIcons 内置线性图标）。 */
private val ACCOUNT_ICON_CHOICES = listOf(
    "cash", "wallet", "card", "credit", "bank", "receipt",
    "trending", "briefcase", "gift", "book", "home", "target",
    "arrow-dl", "arrow-ur", "file", "envelope",
)

/** 账户色板：分类色板 + 投资默认色（AccountVisuals.INVEST）。 */
private val ACCOUNT_COLOR_CHOICES = (listOf("#4A9D8A") + SeedData.CATEGORY_PALETTE).distinct()

private const val SHEET_CLOSED = -1L
private const val SHEET_NEW = 0L

/**
 * 账户管理页（方案 6.4）：
 * - 顶部净资产卡（= 资产组 + 负债组，仅未归档且计入净资产的账户）；
 * - 资产组 / 负债组 / 已归档分组卡片列表，行内展示实时余额（信用卡显示当前欠款）；
 * - 右上角 ＋ 新建；点行打开编辑弹层（名称 / 类型 / 期初余额 / 计入净资产 / 图标 / 颜色）；
 * - 归档：有启用周期规则时二次确认并提示自动停用；最后一个未归档账户禁止归档；
 * - 已归档账户可恢复或彻底删除；有流水 / 规则引用时仅可归档 / 恢复。
 */
@Composable
fun AccountsScreen(
    onBack: () -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // 弹层目标：-1 关闭、0 新建、>0 账户 id（账户行由 state 派生，数据变化自动刷新）
    var sheetTargetId by rememberSaveable { mutableStateOf(SHEET_CLOSED) }
    var saveErrorRes by remember { mutableStateOf<Int?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var pendingArchiveId by rememberSaveable { mutableStateOf(-1L) }
    var pendingDeleteId by rememberSaveable { mutableStateOf(-1L) }
    var blockedLastActive by rememberSaveable { mutableStateOf(false) }

    val editingRow = if (sheetTargetId > 0) state.rows.firstOrNull { it.account.id == sheetTargetId } else null
    val pendingArchiveRow = state.rows.firstOrNull { it.account.id == pendingArchiveId }
    val pendingDeleteRow = state.rows.firstOrNull { it.account.id == pendingDeleteId }

    // 编辑中的账户被删除 / 账本切换导致不存在 → 关闭弹层
    LaunchedEffect(sheetTargetId, state.loading, state.rows) {
        if (!state.loading && sheetTargetId > 0 && state.rows.none { it.account.id == sheetTargetId }) {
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
                AccountsEvent.Saved -> {
                    submitting = false
                    saveErrorRes = null
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.account_snack_saved))
                }
                is AccountsEvent.SaveFailed -> {
                    submitting = false
                    saveErrorRes = event.messageRes
                }
                is AccountsEvent.Archived -> {
                    submitting = false
                    pendingArchiveId = -1L
                    sheetTargetId = SHEET_CLOSED
                    val message = if (event.disabledRules > 0) {
                        resources.getString(R.string.account_snack_archived_rules, event.name, event.disabledRules)
                    } else {
                        resources.getString(R.string.account_snack_archived, event.name)
                    }
                    showMessage(message)
                }
                is AccountsEvent.ArchiveFailed -> {
                    submitting = false
                    pendingArchiveId = -1L
                    showMessage(resources.getString(event.messageRes))
                }
                is AccountsEvent.Restored -> {
                    submitting = false
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.account_snack_restored, event.name))
                }
                is AccountsEvent.Deleted -> {
                    submitting = false
                    pendingDeleteId = -1L
                    sheetTargetId = SHEET_CLOSED
                    showMessage(resources.getString(R.string.account_snack_deleted, event.name))
                }
                is AccountsEvent.DeleteFailed -> {
                    submitting = false
                    pendingDeleteId = -1L
                    showMessage(resources.getString(event.messageRes))
                }
                is AccountsEvent.Error -> {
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
            SubPageTopBar(
                title = stringResource(R.string.accounts_title),
                onBack = onBack,
                onAdd = {
                    saveErrorRes = null
                    sheetTargetId = SHEET_NEW
                },
                addDesc = stringResource(R.string.accounts_add_desc),
            )
            if (state.loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                AccountsList(
                    state = state,
                    onRowClick = { row ->
                        saveErrorRes = null
                        sheetTargetId = row.account.id
                    },
                )
            }
        }
    }

    // ---- 新建 / 编辑账户弹层 ----
    if (sheetTargetId != SHEET_CLOSED) {
        val archived = editingRow?.account?.archived == true
        key(sheetTargetId) {
            AccountSheetHost(
                editingRow = editingRow,
                archived = archived,
                errorRes = saveErrorRes,
                submitting = submitting,
                onDismiss = { if (!submitting) sheetTargetId = SHEET_CLOSED },
                onSave = { name, type, cents, include, icon, color ->
                    submitting = true
                    saveErrorRes = null
                    viewModel.saveAccount(editingRow?.account?.id, name, type, cents, include, icon, color)
                },
                onArchiveRequest = { row ->
                    if (state.activeCount <= 1) {
                        blockedLastActive = true
                    } else {
                        pendingArchiveId = row.account.id
                    }
                },
                onDeleteRequest = { row -> pendingDeleteId = row.account.id },
                onRestore = { row ->
                    submitting = true
                    viewModel.restoreAccount(row)
                },
            )
        }
    }

    // ---- 最后一个未归档账户：禁止归档 ----
    if (blockedLastActive) {
        AlertDialog(
            onDismissRequest = { blockedLastActive = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.account_last_active_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.account_last_active_reason),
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
            title = { Text(stringResource(R.string.account_archive_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = if (row.enabledRuleCount > 0) {
                        stringResource(R.string.account_archive_confirm_rules, row.enabledRuleCount, row.account.name)
                    } else {
                        stringResource(R.string.account_archive_confirm_plain, row.account.name)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.archiveAccount(row)
                    },
                    enabled = !submitting,
                ) {
                    Text(stringResource(R.string.account_action_archive))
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
            title = { Text(stringResource(R.string.account_delete_confirm_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.account_delete_confirm_message, row.account.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        submitting = true
                        viewModel.deleteAccount(row)
                    },
                    enabled = !submitting,
                ) {
                    Text(stringResource(R.string.account_action_delete), color = MaterialTheme.semanticColors.danger)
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

// ---------------- 列表 ----------------

@Composable
private fun AccountsList(
    state: AccountsUiState,
    onRowClick: (AccountRow) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            NetAssetsCard(
                state = state,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 4.dp),
            )
        }
        if (state.activeRows.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.accounts_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                )
            }
        }
        if (state.assetRows.isNotEmpty()) {
            item { AccountGroupHeader(stringResource(R.string.accounts_group_assets)) }
            item {
                AccountGroupCard(rows = state.assetRows, onRowClick = onRowClick)
            }
        }
        if (state.liabilityRows.isNotEmpty()) {
            item { AccountGroupHeader(stringResource(R.string.accounts_group_liabilities)) }
            item {
                AccountGroupCard(rows = state.liabilityRows, onRowClick = onRowClick)
            }
        }
        if (state.archivedRows.isNotEmpty()) {
            item { AccountGroupHeader(stringResource(R.string.accounts_group_archived, state.archivedRows.size)) }
            item {
                AccountGroupCard(rows = state.archivedRows, onRowClick = onRowClick)
            }
        }
        item {
            Text(
                text = stringResource(R.string.accounts_formula),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp),
            )
        }
    }
}

@Composable
private fun AccountGroupHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun AccountGroupCard(
    rows: List<AccountRow>,
    onRowClick: (AccountRow) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 58.dp, end = 14.dp),
                )
            }
            AccountRowItem(row = row, onClick = { onRowClick(row) })
        }
    }
}

@Composable
private fun NetAssetsCard(
    state: AccountsUiState,
    modifier: Modifier = Modifier,
) {
    val semantic = MaterialTheme.semanticColors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(semantic.heroStart, semantic.heroEnd)))
            .padding(horizontal = 18.dp, vertical = 17.dp),
    ) {
        Text(
            text = stringResource(R.string.accounts_net_label, state.ledgerName),
            style = MaterialTheme.typography.bodySmall,
            color = semantic.onHero.copy(alpha = 0.82f),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = Money.format(state.netAssets),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = semantic.onHero,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                R.string.accounts_net_sub,
                Money.format(state.assetsIncluded),
                Money.format(state.liabilitiesIncluded),
            ),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = semantic.onHero.copy(alpha = 0.82f),
        )
    }
}

@Composable
private fun AccountRowItem(
    row: AccountRow,
    onClick: () -> Unit,
) {
    val isDark = LocalQingciPalette.current.isDark
    val archived = row.account.archived
    val baseTint = adaptiveCustomColor(
        parseHexColor(row.account.color, MaterialTheme.colorScheme.primary),
        isDark,
    )
    val tint = if (archived) baseTint.copy(alpha = 0.55f) else baseTint
    val balanceColor = when {
        archived -> MaterialTheme.colorScheme.onSurfaceVariant
        row.balance < 0 -> MaterialTheme.semanticColors.danger
        else -> MaterialTheme.colorScheme.onBackground
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = if (archived) 0.08f else 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(row.account.icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.account.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (archived) {
                    Spacer(Modifier.width(6.dp))
                    ArchivedTag()
                }
            }
            Spacer(Modifier.height(1.dp))
            Text(
                text = accountSubtitle(row),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = Money.format(row.balance),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = balanceColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun ArchivedTag() {
    Text(
        text = stringResource(R.string.accounts_archived_tag),
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
private fun accountSubtitle(row: AccountRow): String {
    val includeText = stringResource(
        if (row.account.includeInNetAssets) R.string.accounts_sub_include else R.string.accounts_sub_exclude,
    )
    return if (row.isLiability) {
        val debtText = if (row.balance < 0) {
            stringResource(R.string.accounts_sub_debt, Money.format(-row.balance))
        } else {
            stringResource(R.string.accounts_sub_no_debt)
        }
        "$debtText · $includeText"
    } else {
        "${row.account.type.label} · $includeText"
    }
}

// ---------------- 弹层 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSheetHost(
    editingRow: AccountRow?,
    archived: Boolean,
    errorRes: Int?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, type: AccountType, initialBalanceCents: Long, includeInNetAssets: Boolean, icon: String, color: String) -> Unit,
    onArchiveRequest: (AccountRow) -> Unit,
    onDeleteRequest: (AccountRow) -> Unit,
    onRestore: (AccountRow) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        if (archived && editingRow != null) {
            ArchivedAccountSheetContent(
                row = editingRow,
                submitting = submitting,
                onRestore = { onRestore(editingRow) },
                onDeleteRequest = { onDeleteRequest(editingRow) },
            )
        } else {
            AccountFormSheetContent(
                initial = editingRow,
                errorRes = errorRes,
                submitting = submitting,
                onSave = onSave,
                onArchiveRequest = { editingRow?.let(onArchiveRequest) },
                onDeleteRequest = { editingRow?.let(onDeleteRequest) },
            )
        }
    }
}

@Composable
private fun ArchivedAccountSheetContent(
    row: AccountRow,
    submitting: Boolean,
    onRestore: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val isDark = LocalQingciPalette.current.isDark
    val tint = adaptiveCustomColor(
        parseHexColor(row.account.color, MaterialTheme.colorScheme.primary),
        isDark,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(R.string.account_sheet_archived),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tint.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QingciIcons.of(row.account.icon),
                    contentDescription = null,
                    tint = tint.copy(alpha = 0.7f),
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.account.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "${row.account.type.label} · ${stringResource(R.string.accounts_archived_tag)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = Money.format(row.balance),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.account_archived_hint),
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
            Text(stringResource(R.string.account_action_restore))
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
                    text = stringResource(R.string.account_action_delete),
                    color = MaterialTheme.semanticColors.danger,
                )
            }
        } else {
            Text(
                text = stringResource(R.string.account_archived_cannot_delete_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun AccountFormSheetContent(
    initial: AccountRow?,
    errorRes: Int?,
    submitting: Boolean,
    onSave: (name: String, type: AccountType, initialBalanceCents: Long, includeInNetAssets: Boolean, icon: String, color: String) -> Unit,
    onArchiveRequest: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val isDark = LocalQingciPalette.current.isDark
    val start = initial?.account
    val startType = start?.type ?: AccountType.CASH
    var name by rememberSaveable { mutableStateOf(start?.name ?: "") }
    var typeKey by rememberSaveable { mutableStateOf(startType.name) }
    val type = AccountType.entries.firstOrNull { it.name == typeKey } ?: AccountType.CASH
    var balanceText by rememberSaveable {
        mutableStateOf(
            start?.let { if (it.initialBalance == 0L) "" else Money.toPlainString(it.initialBalance) } ?: "",
        )
    }
    var includeNet by rememberSaveable { mutableStateOf(start?.includeInNetAssets ?: true) }
    var iconName by rememberSaveable {
        mutableStateOf(start?.icon?.takeIf { it.isNotBlank() } ?: AccountVisuals.of(startType).icon)
    }
    var colorHex by rememberSaveable {
        mutableStateOf(start?.color?.takeIf { it.isNotBlank() } ?: AccountVisuals.of(startType).color)
    }
    var balanceFormatInvalid by remember { mutableStateOf(false) }

    val nameError = errorRes == R.string.account_err_empty ||
        errorRes == R.string.account_err_long ||
        errorRes == R.string.account_err_dup
    val balanceError = balanceFormatInvalid || errorRes == R.string.account_err_initial
    val generalError = errorRes?.takeIf { !nameError && !balanceError }
    val selectedTint = adaptiveCustomColor(
        parseHexColor(colorHex, MaterialTheme.colorScheme.primary),
        isDark,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 26.dp),
    ) {
        Text(
            text = stringResource(if (initial == null) R.string.account_sheet_new else R.string.account_sheet_edit),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 16) name = it },
            singleLine = true,
            label = { Text(stringResource(R.string.account_name_label)) },
            placeholder = { Text(stringResource(R.string.account_name_placeholder), style = MaterialTheme.typography.bodyMedium) },
            isError = nameError,
            supportingText = if (nameError && errorRes != null) {
                { Text(stringResource(errorRes)) }
            } else null,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.account_type_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccountType.entries.forEach { entry ->
                SelectChip(
                    label = entry.label,
                    selected = entry == type,
                    onClick = {
                        val oldVisual = AccountVisuals.of(type)
                        val newVisual = AccountVisuals.of(entry)
                        if (iconName == oldVisual.icon) iconName = newVisual.icon
                        if (colorHex.equals(oldVisual.color, ignoreCase = true)) colorHex = newVisual.color
                        typeKey = entry.name
                    },
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = balanceText,
            onValueChange = { input ->
                if (input.length <= 14 && input.all { it.isDigit() || it == '.' || it == '-' }) {
                    balanceText = input
                    balanceFormatInvalid = false
                }
            },
            singleLine = true,
            label = { Text(stringResource(R.string.account_initial_label)) },
            prefix = {
                Text(
                    text = stringResource(R.string.editor_currency_symbol),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            placeholder = { Text(stringResource(R.string.account_initial_placeholder), style = MaterialTheme.typography.bodyMedium) },
            isError = balanceError,
            supportingText = {
                when {
                    balanceError -> Text(stringResource(R.string.account_err_initial))
                    type.isLiability -> Text(stringResource(R.string.account_initial_hint))
                    else -> Unit
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.account_include_label),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.account_include_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = includeNet,
                onCheckedChange = { includeNet = it },
            )
        }
        Spacer(Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.account_icon_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ACCOUNT_ICON_CHOICES.forEach { choice ->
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
            text = stringResource(R.string.account_color_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ACCOUNT_COLOR_CHOICES.forEach { hex ->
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
            onClick = {
                val parsed = if (balanceText.isBlank()) 0L else Money.parseSignedToCents(balanceText)
                if (parsed == null) {
                    balanceFormatInvalid = true
                } else {
                    balanceFormatInvalid = false
                    onSave(name, type, parsed, includeNet, iconName, colorHex)
                }
            },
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onArchiveRequest,
                    enabled = !submitting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    Text(stringResource(R.string.account_action_archive))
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
                            text = stringResource(R.string.account_action_delete),
                            color = MaterialTheme.semanticColors.danger,
                        )
                    }
                }
            }
            if (!initial.canDelete) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.account_cannot_delete_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}

// ---------------- 小组件 ----------------

@Composable
private fun SubPageTopBar(
    title: String,
    onBack: () -> Unit,
    onAdd: (() -> Unit)?,
    addDesc: String?,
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
        if (onAdd != null) {
            IconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = QingciIcons.of("plus"),
                    contentDescription = addDesc,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

@Composable
private fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .then(if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
