package com.iwip.qingci.feature.editor

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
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
import com.iwip.qingci.core.util.CalculatorKey
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.core.voice.VoiceCaptureRules
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.data.db.dao.AccountWithBalance
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.data.receipt.CaptureTarget
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.AccountVisuals
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.feature.voice.VoiceListeningOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sin

// ---- 无障碍与 200% 字体：关键文字在可用宽度内自动缩小，避免截断 ----
private val TitleAutoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val TypeTabAutoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val AmountAutoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 38.sp, stepSize = 2.sp)
private val CategoryLabelAutoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 11.5.sp, stepSize = 0.5.sp)
private val PillValueAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.5.sp, stepSize = 0.5.sp)
private val NotePlaceholderAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val NoteChipAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 1.sp)
private val ChipTextAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.5.sp, stepSize = 0.5.sp)
private val KeyTextAutoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp, stepSize = 1.sp)
private val SaveKeyAutoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val VoiceLabelAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 1.sp)

/**
 * 记一笔（方案 6.1）：全屏页面。
 * - 顶部：关闭 / 标题 / 保存勾；
 * - 三段类型：支出 / 收入 / 转账（转账隐藏分类，改为转出→转入账户）；
 * - 金额：计算器键盘（从左到右求值、不可连续运算符、长按退格清空），未按 = 保存时自动求值；
 * - 分类：最近常用（近 90 天加权）+ 全部分类九宫格 + 内联新建分类；
 * - 账户：胶囊选择器唤起底部弹层，末尾可内联新建账户；转账禁止两端相同（选到相同则自动互换）；
 * - 日期：默认今天，日期选择器限制 1970-01-01 ~ 今天（禁未来）；时间默认当前时刻，今天的记录不能晚于此刻；
 * - 备注最多 100 字，下方展示最近备注词条（按频次），点选填入；
 * - 收据：拍照（系统相机 Intent + FileProvider）或相册（Photo Picker），导入后重编码为 WebP 并移除 EXIF，可预览 / 移除；
 * - 编辑旧流水时若原账户 / 分类已归档：对应胶囊高亮并显示「已归档」提示，需重新选择后才能保存；
 * - 退出保护：任一字段被修改后返回 / 关闭需二次确认；放弃时清理本次新导入但未保存的收据；
 * - 编辑复用：路由带 txnId 时预填全部字段（标题变「编辑记录」），保存走更新并保留创建时间等字段。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    onClose: () -> Unit,
    onSaved: (txnId: Long, amountCents: Long, isEdit: Boolean, viaVoice: Boolean) -> Unit,
    onStartRefund: (Long) -> Unit = {},
    viewModel: EditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    val voice by viewModel.voiceState.collectAsStateWithLifecycle()

    var showDiscard by rememberSaveable { mutableStateOf(false) }
    var showRefundDiscard by rememberSaveable { mutableStateOf(false) }
    var showCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var categoryErrorRes by remember { mutableStateOf<Int?>(null) }
    var categorySubmitting by remember { mutableStateOf(false) }
    var showAccountSheet by rememberSaveable { mutableStateOf(false) }
    var accountTarget by rememberSaveable { mutableStateOf(AccountTarget.ACCOUNT) }
    var showAccountDialog by rememberSaveable { mutableStateOf(false) }
    var accountErrorRes by remember { mutableStateOf<Int?>(null) }
    var accountSubmitting by remember { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var previewReceiptPath by remember { mutableStateOf<String?>(null) }
    var pendingCapture by remember { mutableStateOf<CaptureTarget?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val target = pendingCapture
        pendingCapture = null
        if (target != null) {
            if (success) viewModel.importReceipt(target.uri) else viewModel.discardCapture(target.tempPath)
        }
    }
    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importReceipt(uri)
    }

    fun showSnackbar(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    // 语音记账：仅在按住麦克风时申请录音权限；拒绝不影响手动记账
    val recordPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        showSnackbar(
            resources.getString(
                if (granted) R.string.voice_permission_granted_hint else R.string.voice_error_permission,
            ),
        )
    }

    val launchCamera: () -> Unit = {
        val target = runCatching { viewModel.createCaptureTarget() }.getOrNull()
        if (target == null) {
            showSnackbar(resources.getString(R.string.editor_receipt_camera_unavailable))
        } else {
            pendingCapture = target
            val launched = runCatching { takePictureLauncher.launch(target.uri) }.isSuccess
            if (!launched) {
                pendingCapture = null
                viewModel.discardCapture(target.tempPath)
                showSnackbar(resources.getString(R.string.editor_receipt_camera_unavailable))
            }
        }
    }
    val launchGallery: () -> Unit = {
        val launched = runCatching {
            pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.isSuccess
        if (!launched) showSnackbar(resources.getString(R.string.editor_receipt_failed))
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.Saved -> onSaved(event.txnId, event.amountCents, event.isEdit, event.viaVoice)
                is EditorEvent.Error -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    scope.launch { snackbarHostState.showSnackbar(resources.getString(event.messageRes)) }
                }
                is EditorEvent.Notice -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    scope.launch { snackbarHostState.showSnackbar(resources.getString(event.messageRes)) }
                }
                is EditorEvent.CategoryCreated -> {
                    showCategoryDialog = false
                    categorySubmitting = false
                    categoryErrorRes = null
                }
                is EditorEvent.CategoryError -> {
                    categorySubmitting = false
                    categoryErrorRes = event.messageRes
                }
                is EditorEvent.AccountCreated -> {
                    showAccountDialog = false
                    accountSubmitting = false
                    accountErrorRes = null
                    showAccountSheet = false
                }
                is EditorEvent.AccountError -> {
                    accountSubmitting = false
                    accountErrorRes = event.messageRes
                }
            }
        }
    }

    BackHandler(enabled = !state.saving && !state.receiptImporting) {
        when {
            voice.listening || voice.finishing -> viewModel.cancelVoiceListening()
            state.dirty -> showDiscard = true
            else -> onClose()
        }
    }

    val requestClose: () -> Unit = {
        when {
            state.saving || state.receiptImporting -> Unit
            voice.listening || voice.finishing -> viewModel.cancelVoiceListening()
            state.dirty -> showDiscard = true
            else -> onClose()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        EditorContent(
            state = state,
            snackbarHostState = snackbarHostState,
            onClose = requestClose,
            onSave = viewModel::save,
            onKey = viewModel::onKey,
            onClear = viewModel::clearExpression,
            onSelectType = viewModel::selectType,
            onSelectCategory = viewModel::selectCategory,
            onNewCategory = {
                categoryErrorRes = null
                showCategoryDialog = true
            },
            onPickAccount = { target ->
                accountTarget = target
                showAccountSheet = true
            },
            onPickDate = { showDatePicker = true },
            onPickTime = { showTimePicker = true },
            onNoteChange = viewModel::setNote,
            onCamera = launchCamera,
            onGallery = launchGallery,
            onRemoveReceipt = viewModel::removeReceipt,
            onPreviewReceipt = { previewReceiptPath = it },
            onRefund = {
                val id = state.editingTxnId
                if (id != null) {
                    if (state.dirty) showRefundDiscard = true else onStartRefund(id)
                }
            },
            voiceSlot = {
                // 按住说话期间按钮必须保持在组合树中，否则松手手势会随按钮移除而丢失
                if (state.voiceEntryVisible) {
                    VoiceMicButton(
                        enabled = !state.saving && !state.receiptImporting,
                        active = voice.listening || voice.finishing,
                        onPermissionRequired = {
                            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onStart = { viewModel.startVoiceListening() },
                        onStop = viewModel::stopVoiceListening,
                        onCancel = viewModel::cancelVoiceListening,
                    )
                }
            },
        )

        if (state.loading) {
            Box(
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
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

    // ---- 放弃确认 ----
    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.editor_discard_title), style = MaterialTheme.typography.titleMedium) },
            text = { Text(stringResource(R.string.editor_discard_message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    viewModel.abandon()
                    onClose()
                }) {
                    Text(stringResource(R.string.editor_discard_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) {
                    Text(stringResource(R.string.editor_discard_continue))
                }
            },
        )
    }

    // ---- 放弃修改并发起退款 ----
    if (showRefundDiscard) {
        AlertDialog(
            onDismissRequest = { showRefundDiscard = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.editor_refund_discard_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = stringResource(R.string.editor_refund_discard_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRefundDiscard = false
                    viewModel.abandon()
                    state.editingTxnId?.let(onStartRefund)
                }) {
                    Text(
                        text = stringResource(R.string.editor_refund_discard_confirm),
                        color = MaterialTheme.semanticColors.refund,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRefundDiscard = false }) {
                    Text(stringResource(R.string.editor_discard_continue))
                }
            },
        )
    }

    // ---- 新建分类 ----
    if (showCategoryDialog) {
        var name by rememberSaveable { mutableStateOf("") }
        val errorRes = categoryErrorRes
        // 退款使用支出分类，内联新建同样归入支出分组
        val typeLabel = stringResource(
            if (state.type == TxnType.INCOME) R.string.editor_type_income else R.string.editor_type_expense,
        )
        AlertDialog(
            onDismissRequest = { if (!categorySubmitting) showCategoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.editor_category_new_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.editor_category_new_subtitle, typeLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 16) name = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.editor_category_name_placeholder), style = MaterialTheme.typography.bodyMedium) },
                        isError = errorRes != null,
                        supportingText = if (errorRes != null) {
                            { Text(stringResource(errorRes)) }
                        } else null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        categorySubmitting = true
                        categoryErrorRes = null
                        viewModel.createCategory(name)
                    },
                    enabled = name.isNotBlank() && !categorySubmitting,
                ) {
                    Text(stringResource(R.string.editor_category_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCategoryDialog = false }, enabled = !categorySubmitting) {
                    Text(stringResource(R.string.editor_category_cancel))
                }
            },
        )
    }

    // ---- 账户选择底部弹层 ----
    if (showAccountSheet) {
        val isDark = LocalQingciPalette.current.isDark
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val titleRes = when (accountTarget) {
            AccountTarget.ACCOUNT -> R.string.editor_account_sheet_title
            AccountTarget.FROM -> R.string.editor_account_sheet_from
            AccountTarget.TO -> R.string.editor_account_sheet_to
        }
        ModalBottomSheet(
            onDismissRequest = { showAccountSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 22.dp),
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                )
                state.accounts.forEach { item ->
                    val account = item.account
                    val selected = when (accountTarget) {
                        AccountTarget.ACCOUNT, AccountTarget.FROM -> state.selectedAccountId == account.id
                        AccountTarget.TO -> state.selectedToAccountId == account.id
                    }
                    val tint = adaptiveCustomColor(
                        parseHexColor(account.color, MaterialTheme.colorScheme.primary),
                        isDark,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable(role = Role.Button) {
                                viewModel.onAccountPicked(accountTarget, account.id)
                                showAccountSheet = false
                            }
                            .semantics { this.selected = selected }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(tint.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = QingciIcons.of(account.icon),
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = account.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = account.type.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = Money.format(item.balance),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = if (item.balance < 0) MaterialTheme.semanticColors.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            autoSize = VoiceLabelAutoSize,
                        )
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) {
                            accountErrorRes = null
                            showAccountSheet = false
                            showAccountDialog = true
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = QingciIcons.of("plus"),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(11.dp))
                    Text(
                        text = stringResource(R.string.editor_account_new),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    // ---- 新建账户 ----
    if (showAccountDialog) {
        var name by rememberSaveable { mutableStateOf("") }
        var typeName by rememberSaveable { mutableStateOf(AccountType.CASH.name) }
        val selectedType = AccountType.entries.firstOrNull { it.name == typeName } ?: AccountType.CASH
        val errorRes = accountErrorRes
        AlertDialog(
            onDismissRequest = { if (!accountSubmitting) showAccountDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.editor_account_new_title), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 20) name = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.editor_account_name_placeholder), style = MaterialTheme.typography.bodyMedium) },
                        isError = errorRes != null,
                        supportingText = if (errorRes != null) {
                            { Text(stringResource(errorRes)) }
                        } else null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.editor_account_type),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AccountType.entries.forEach { type ->
                            AccountTypeChip(
                                type = type,
                                selected = type == selectedType,
                                onClick = { typeName = type.name },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        accountSubmitting = true
                        accountErrorRes = null
                        viewModel.createAccount(name, selectedType, accountTarget)
                    },
                    enabled = name.isNotBlank() && !accountSubmitting,
                ) {
                    Text(stringResource(R.string.editor_account_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAccountDialog = false }, enabled = !accountSubmitting) {
                    Text(stringResource(R.string.editor_account_cancel))
                }
            },
        )
    }

    // ---- 日期选择（1970-01-01 ~ 今天） ----
    if (showDatePicker) {
        val todayYear = LocalDate.ofEpochDay(state.today).year
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = DateUtil.epochDayToUtcMillis(state.dateEpochDay),
            yearRange = 1970..todayYear,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val day = DateUtil.utcMillisToEpochDay(utcTimeMillis)
                    return day in DateUtil.MIN_SELECTABLE_EPOCH_DAY..state.today
                }

                override fun isSelectableYear(year: Int): Boolean = year in 1970..todayYear
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        viewModel.setDate(DateUtil.utcMillisToEpochDay(millis))
                    }
                    showDatePicker = false
                }) {
                    Text(stringResource(R.string.editor_date_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.editor_date_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState, showModeToggle = false)
        }
    }

    // ---- 时间选择（今天不能晚于当前时刻，ViewModel 内收敛） ----
    if (showTimePicker) {
        val initialMinute = state.occurredTime ?: DateUtil.minuteOfDayNow()
        val timePickerState = rememberTimePickerState(
            initialHour = initialMinute / 60,
            initialMinute = initialMinute % 60,
            is24Hour = true,
        )
        Dialog(onDismissRequest = { showTimePicker = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.editor_time_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    TimePicker(state = timePickerState)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { showTimePicker = false }) {
                            Text(stringResource(R.string.editor_date_cancel))
                        }
                        TextButton(onClick = {
                            viewModel.setTime(timePickerState.hour * 60 + timePickerState.minute)
                            showTimePicker = false
                        }) {
                            Text(stringResource(R.string.editor_date_confirm))
                        }
                    }
                }
            }
        }
    }

    // ---- 收据大图预览 ----
    previewReceiptPath?.let { path ->
        val file = File(context.filesDir, path)
        Dialog(onDismissRequest = { previewReceiptPath = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { previewReceiptPath = null },
            ) {
                ReceiptThumbnail(
                    file = file,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                    contentScale = ContentScale.Fit,
                    contentDescription = stringResource(R.string.editor_receipt_title),
                )
            }
        }
    }
}

// ---------------- 页面骨架（无状态，供预览复用） ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorContent(
    state: EditorUiState,
    snackbarHostState: SnackbarHostState,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onKey: (CalculatorKey) -> Unit,
    onClear: () -> Unit,
    onSelectType: (TxnType) -> Unit,
    onSelectCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
    onPickAccount: (AccountTarget) -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    onNoteChange: (String) -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onRemoveReceipt: () -> Unit,
    onPreviewReceipt: (String) -> Unit,
    onRefund: () -> Unit,
    voiceSlot: @Composable () -> Unit = {},
) {
    val palette = LocalQingciPalette.current
    val titleRes = when {
        state.type == TxnType.REFUND && state.isEdit -> R.string.editor_title_refund_edit
        state.type == TxnType.REFUND -> R.string.editor_title_refund
        state.isEdit -> R.string.editor_title_edit
        else -> R.string.editor_title
    }
    // 点备注会拉起系统输入法：此时收起自定义计算器键盘，否则两层键盘叠在一起把表单挤到不可见；
    // 等输入法展开、键盘收起后的布局稳定，再把备注输入框滚进可视区。
    val imeVisible = WindowInsets.isImeVisible
    val contentScrollState = rememberScrollState()
    val noteRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(imeVisible) {
        if (imeVisible) {
            delay(220)
            noteRequester.bringIntoView()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        EditorTopBar(
            titleRes = titleRes,
            canSave = state.canSave && !state.saving,
            saving = state.saving,
            onClose = onClose,
            onSave = onSave,
            voiceSlot = voiceSlot,
        )
        if (state.type == TxnType.REFUND) {
            RefundBanner(state)
        } else {
            TypeSegmented(selected = state.type, enabled = !state.saving, onSelect = onSelectType)
        }
        AmountDisplay(state)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(contentScrollState)
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 8.dp),
            ) {
                if (state.type != TxnType.TRANSFER) {
                    CategorySection(
                        state = state,
                        isDark = palette.isDark,
                        onSelect = onSelectCategory,
                        onAdd = onNewCategory,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                MetaRow(
                    state = state,
                    onPickAccount = onPickAccount,
                    onPickDate = onPickDate,
                    onPickTime = onPickTime,
                )
                ArchivedHint(state)
                Spacer(Modifier.height(10.dp))
                NoteSection(
                    note = state.note,
                    recentNotes = state.recentNotes,
                    enabled = !state.saving,
                    onNoteChange = onNoteChange,
                    modifier = Modifier.bringIntoViewRequester(noteRequester),
                )
                Spacer(Modifier.height(8.dp))
                ReceiptSection(
                    receiptPath = state.receiptPath,
                    importing = state.receiptImporting,
                    enabled = !state.saving,
                    onCamera = onCamera,
                    onGallery = onGallery,
                    onRemove = onRemoveReceipt,
                    onPreview = onPreviewReceipt,
                )
                if (state.canStartRefund) {
                    Spacer(Modifier.height(8.dp))
                    RefundStartCard(enabled = !state.saving, onClick = onRefund)
                }
                Spacer(Modifier.height(6.dp))
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp),
            )
        }
        // 系统输入法（打备注）显示期间让出自定义数字键盘，避免两层键盘同时占屏
        if (!imeVisible) {
            Keypad(
                canSave = state.canSave && !state.saving,
                saving = state.saving,
                onKey = onKey,
                onClear = onClear,
                onSave = onSave,
            )
        }
    }
}

@Composable
private fun EditorTopBar(
    titleRes: Int,
    canSave: Boolean,
    saving: Boolean,
    onClose: () -> Unit,
    onSave: () -> Unit,
    voiceSlot: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(48.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onClose, enabled = !saving) {
                Icon(
                    imageVector = QingciIcons.of("x"),
                    contentDescription = stringResource(R.string.editor_close),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            autoSize = TitleAutoSize,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        voiceSlot()
        Box(modifier = Modifier.width(48.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onSave, enabled = canSave) {
                Icon(
                    imageVector = QingciIcons.of("check"),
                    contentDescription = stringResource(R.string.editor_save_desc),
                    tint = if (canSave) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** 退款模式顶部横幅：说明冲减支出，并展示关联原支出、剩余可退上限与异常提示。 */
@Composable
private fun RefundBanner(state: EditorUiState) {
    val refundColor = MaterialTheme.semanticColors.refund
    val original = state.refundOriginal
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(refundColor.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = QingciIcons.of("arrow-ur"),
                contentDescription = null,
                tint = refundColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.editor_refund_banner_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = refundColor,
            )
        }
        Spacer(Modifier.height(6.dp))
        when {
            state.refundOriginalInvalid -> Text(
                text = stringResource(R.string.editor_refund_original_invalid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )

            original != null -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(
                        R.string.editor_refund_original_line,
                        DateUtil.formatShortDate(original.occurredOn, state.today),
                        original.categoryName ?: stringResource(R.string.bills_category_unknown),
                        Money.format(original.amount),
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (original.note.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.editor_refund_original_note, original.note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.editor_refund_limit, Money.format(original.refundableAmount)),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (original.deleted) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.editor_refund_original_deleted),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.semanticColors.warning,
                        )
                    }
                }
            }

            else -> Text(
                text = stringResource(R.string.editor_refund_unlinked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 编辑已有支出时的退款入口（点击后从该支出发起退款；有未保存修改时先确认）。 */
@Composable
private fun RefundStartCard(enabled: Boolean, onClick: () -> Unit) {
    val refundColor = MaterialTheme.semanticColors.refund
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(refundColor.copy(alpha = if (enabled) 0.10f else 0.05f))
            .border(1.dp, refundColor.copy(alpha = 0.35f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = QingciIcons.of("arrow-ur"),
            contentDescription = null,
            tint = refundColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.editor_refund_start),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.editor_refund_start_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = QingciIcons.of("chev-right"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun TypeSegmented(selected: TxnType, enabled: Boolean, onSelect: (TxnType) -> Unit) {
    val types = listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        types.forEach { type ->
            val isSelected = type == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(enabled = enabled, role = Role.Tab) { onSelect(type) }
                    .semantics { this.selected = isSelected }
                    .padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(type.labelRes()),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        autoSize = TypeTabAutoSize,
                    )
                }
            }
        }
    }
}

@Composable
private fun AmountDisplay(state: EditorUiState) {
    val semantic = MaterialTheme.semanticColors
    val amountColor = if (state.expression.isEmpty() || state.amountValid) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = stringResource(R.string.editor_currency_symbol),
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 3.dp).alignByBaseline(),
            )
            Text(
                text = state.displayAmount,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 38.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = amountColor,
                maxLines = 1,
                autoSize = AmountAutoSize,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (val hint = state.amountHint) {
                AmountHint.Empty -> Text(
                    text = stringResource(R.string.editor_amount_hint_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                AmountHint.None -> Unit
                is AmountHint.Preview -> Text(
                    text = stringResource(R.string.editor_amount_expr_preview, hint.expression, hint.result),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                is AmountHint.Incomplete -> Text(
                    text = stringResource(R.string.editor_amount_expr_incomplete, hint.expression),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.danger,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                AmountHint.InvalidRange -> Text(
                    text = stringResource(R.string.editor_amount_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.danger,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun CategorySection(
    state: EditorUiState,
    isDark: Boolean,
    onSelect: (Long) -> Unit,
    onAdd: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.editor_category_section),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.weight(1f))
            when {
                state.selectedCategoryId != null -> Unit
                state.pendingCategoryName != null -> Text(
                    text = stringResource(R.string.editor_category_pending_new, state.pendingCategoryName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                else -> Text(
                    text = stringResource(R.string.editor_category_required),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (state.recentCategories.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            SectionLabel(stringResource(R.string.editor_category_recent))
            CategoryGrid(
                categories = state.recentCategories,
                showAdd = false,
                selectedId = state.selectedCategoryId,
                isDark = isDark,
                onSelect = onSelect,
                onAdd = onAdd,
            )
            Spacer(Modifier.height(6.dp))
            SectionLabel(stringResource(R.string.editor_category_all))
        } else {
            Spacer(Modifier.height(4.dp))
        }
        CategoryGrid(
            categories = state.categories,
            showAdd = true,
            selectedId = state.selectedCategoryId,
            isDark = isDark,
            onSelect = onSelect,
            onAdd = onAdd,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
    )
}

@Composable
private fun CategoryGrid(
    categories: List<CategoryEntity>,
    showAdd: Boolean,
    selectedId: Long?,
    isDark: Boolean,
    onSelect: (Long) -> Unit,
    onAdd: () -> Unit,
) {
    val tileCount = categories.size + if (showAdd) 1 else 0
    val rowCount = (tileCount + GRID_COLUMNS - 1) / GRID_COLUMNS
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(rowCount) { rowIndex ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                repeat(GRID_COLUMNS) { columnIndex ->
                    val index = rowIndex * GRID_COLUMNS + columnIndex
                    Box(modifier = Modifier.weight(1f)) {
                        when {
                            index < categories.size -> {
                                val category = categories[index]
                                CategoryTile(
                                    category = category,
                                    selected = category.id == selectedId,
                                    isDark = isDark,
                                    onClick = { onSelect(category.id) },
                                )
                            }
                            index == categories.size && showAdd -> AddCategoryTile(onClick = onAdd)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    category: CategoryEntity,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tint = adaptiveCustomColor(parseHexColor(category.color, primary), isDark)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (selected) primary else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of(category.icon),
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else tint,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = category.name,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = CategoryLabelAutoSize,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun AddCategoryTile(onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    val description = stringResource(R.string.editor_a11y_add_category)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .dashedRoundedBorder(outline, 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = QingciIcons.of("plus"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = stringResource(R.string.editor_category_new),
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            autoSize = CategoryLabelAutoSize,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetaRow(
    state: EditorUiState,
    onPickAccount: (AccountTarget) -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
) {
    val unselected = stringResource(R.string.editor_account_unselected)
    val archivedName = state.accountArchivedName
    val archivedToName = state.toAccountArchivedName
    val accountName = state.selectedAccountName
        ?: archivedName?.let { stringResource(R.string.editor_account_archived_name, it) }
        ?: unselected
    val toName = state.selectedToAccountName
        ?: archivedToName?.let { stringResource(R.string.editor_account_archived_name, it) }
        ?: unselected
    val accountHighlight = state.selectedAccountName == null && archivedName != null
    val toHighlight = state.selectedToAccountName == null && archivedToName != null
    val dateText = DateUtil.formatDateLabel(state.dateEpochDay, state.today)
    val dateLabel = stringResource(R.string.editor_a11y_date)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (state.type == TxnType.TRANSFER) {
            MetaPill(
                label = stringResource(R.string.editor_account_from),
                value = accountName,
                highlight = accountHighlight,
                onClick = { onPickAccount(AccountTarget.FROM) },
            )
            MetaPill(
                label = stringResource(R.string.editor_account_to),
                value = toName,
                highlight = toHighlight,
                onClick = { onPickAccount(AccountTarget.TO) },
            )
        } else {
            MetaPill(
                label = stringResource(R.string.editor_account_label),
                value = accountName,
                highlight = accountHighlight,
                onClick = { onPickAccount(AccountTarget.ACCOUNT) },
            )
        }
        MetaPill(
            icon = "calendar",
            label = null,
            description = EditorA11y.fieldLabel(dateLabel, dateText),
            value = dateText,
            trailingChevron = false,
            onClick = onPickDate,
        )
        MetaPill(
            label = stringResource(R.string.editor_time_title),
            value = state.occurredTime?.let { DateUtil.formatTime(it) }
                ?: stringResource(R.string.editor_time_unset),
            trailingChevron = false,
            onClick = onPickTime,
        )
    }
}

@Composable
private fun ArchivedHint(state: EditorUiState) {
    val accountHint = when {
        state.accountArchivedName != null -> stringResource(R.string.editor_hint_account_archived)
        state.toAccountArchivedName != null -> stringResource(R.string.editor_hint_to_account_archived)
        else -> null
    }
    val categoryName = state.categoryArchivedName
    if (accountHint == null && categoryName == null) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.semanticColors.warning.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (accountHint != null) ArchivedHintLine(accountHint)
        if (categoryName != null) {
            ArchivedHintLine(stringResource(R.string.editor_hint_category_archived, categoryName))
        }
    }
}

@Composable
private fun ArchivedHintLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = QingciIcons.of("info"),
            contentDescription = null,
            tint = MaterialTheme.semanticColors.warning,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun MetaPill(
    value: String,
    onClick: () -> Unit,
    label: String? = null,
    icon: String? = null,
    trailingChevron: Boolean = true,
    highlight: Boolean = false,
    description: String? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    val spoken = description ?: EditorA11y.fieldLabel(label, value)
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = if (highlight) {
                        MaterialTheme.semanticColors.warning.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = shape,
                )
                .padding(horizontal = 13.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = QingciIcons.of(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            if (label != null) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = value,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (highlight) MaterialTheme.semanticColors.warning else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                autoSize = PillValueAutoSize,
            )
            if (trailingChevron) {
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = QingciIcons.of("chev-down"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteSection(
    note: String,
    recentNotes: List<String>,
    enabled: Boolean,
    onNoteChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        NoteRow(note = note, enabled = enabled, onNoteChange = onNoteChange)
        val suggestions = recentNotes.filter { it != note }.take(EditorViewModel.RECENT_NOTES_LIMIT)
        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.editor_recent_notes),
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 2.dp, bottom = 4.dp),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                suggestions.forEach { text ->
                    val shape = RoundedCornerShape(16.dp)
                    Box(
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(enabled = enabled, role = Role.Button) { onNoteChange(text) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = text,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = NoteChipAutoSize,
                            modifier = Modifier
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiptSection(
    receiptPath: String?,
    importing: Boolean,
    enabled: Boolean,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onRemove: () -> Unit,
    onPreview: (String) -> Unit,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    val previewLabel = stringResource(R.string.editor_a11y_preview_receipt)
    val removeLabel = stringResource(R.string.editor_a11y_remove_receipt)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (receiptPath != null) {
                val file = remember(receiptPath) { File(context.filesDir, receiptPath) }
                ReceiptThumbnail(
                    file = file,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClickLabel = previewLabel, role = Role.Button) { onPreview(receiptPath) },
                    contentDescription = stringResource(R.string.editor_receipt_title),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = QingciIcons.of("receipt"),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.editor_receipt_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        importing -> stringResource(R.string.editor_receipt_importing)
                        receiptPath != null -> stringResource(R.string.editor_receipt_added)
                        else -> stringResource(R.string.editor_receipt_optional)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (receiptPath != null && !importing) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = enabled, role = Role.Button) { onRemove() }
                        .clearAndSetSemantics { contentDescription = removeLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.editor_receipt_remove),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            verticalArrangement = Arrangement.Center,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReceiptActionChip(
                icon = "camera",
                text = stringResource(R.string.editor_receipt_camera),
                enabled = enabled && !importing,
                onClick = onCamera,
            )
            ReceiptActionChip(
                icon = null,
                text = stringResource(R.string.editor_receipt_gallery),
                enabled = enabled && !importing,
                onClick = onGallery,
            )
            if (importing) {
                Spacer(Modifier.width(2.dp))
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.CenterVertically).size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ReceiptActionChip(
    icon: String?,
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 32.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (enabled) 1f else 0.4f))
                .padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = QingciIcons.of(icon),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                autoSize = ChipTextAutoSize,
            )
        }
    }
}

@Composable
private fun ReceiptThumbnail(
    file: File,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = file.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 320 && bounds.outHeight / (sample * 2) >= 320) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

@Composable
private fun NoteRow(note: String, enabled: Boolean, onNoteChange: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = note,
            onValueChange = onNoteChange,
            enabled = enabled,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onBackground),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (note.isEmpty()) {
                        Text(
                            text = stringResource(R.string.editor_note_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = NotePlaceholderAutoSize,
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

// ---------------- 计算器键盘 ----------------

@Composable
private fun Keypad(
    canSave: Boolean,
    saving: Boolean,
    onKey: (CalculatorKey) -> Unit,
    onClear: () -> Unit,
    onSave: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        )
        Column(
            modifier = Modifier.padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val gap = Arrangement.spacedBy(6.dp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                DigitKey("7", Modifier.weight(1f)) { onKey(CalculatorKey.D7) }
                DigitKey("8", Modifier.weight(1f)) { onKey(CalculatorKey.D8) }
                DigitKey("9", Modifier.weight(1f)) { onKey(CalculatorKey.D9) }
                BackspaceKey(modifier = Modifier.weight(1f), onClick = { onKey(CalculatorKey.BACKSPACE) }, onLongClick = onClear)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                DigitKey("4", Modifier.weight(1f)) { onKey(CalculatorKey.D4) }
                DigitKey("5", Modifier.weight(1f)) { onKey(CalculatorKey.D5) }
                DigitKey("6", Modifier.weight(1f)) { onKey(CalculatorKey.D6) }
                OperatorKey(
                    label = stringResource(R.string.editor_key_plus),
                    description = stringResource(R.string.editor_a11y_key_plus),
                    modifier = Modifier.weight(1f),
                ) { onKey(CalculatorKey.PLUS) }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                DigitKey("1", Modifier.weight(1f)) { onKey(CalculatorKey.D1) }
                DigitKey("2", Modifier.weight(1f)) { onKey(CalculatorKey.D2) }
                DigitKey("3", Modifier.weight(1f)) { onKey(CalculatorKey.D3) }
                OperatorKey(
                    label = stringResource(R.string.editor_key_minus),
                    description = stringResource(R.string.editor_a11y_key_minus),
                    modifier = Modifier.weight(1f),
                ) { onKey(CalculatorKey.MINUS) }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                DigitKey(
                    label = ".",
                    modifier = Modifier.weight(1f),
                    description = stringResource(R.string.editor_a11y_key_dot),
                ) { onKey(CalculatorKey.DOT) }
                DigitKey("0", Modifier.weight(1f)) { onKey(CalculatorKey.D0) }
                OperatorKey(
                    label = stringResource(R.string.editor_key_equals),
                    description = stringResource(R.string.editor_a11y_key_equals),
                    modifier = Modifier.weight(1f),
                ) { onKey(CalculatorKey.EQUALS) }
                SaveKey(enabled = canSave, saving = saving, modifier = Modifier.weight(1f), onClick = onSave)
            }
        }
    }
}

@Composable
private fun RowScope.DigitKey(
    label: String,
    modifier: Modifier,
    description: String? = null,
    onClick: () -> Unit,
) {
    KeySurface(modifier = modifier, description = description, onClick = onClick) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            autoSize = KeyTextAutoSize,
        )
    }
}

@Composable
private fun RowScope.OperatorKey(
    label: String,
    modifier: Modifier,
    description: String? = null,
    onClick: () -> Unit,
) {
    KeySurface(modifier = modifier, description = description, onClick = onClick) {
        Text(
            text = label,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            autoSize = KeyTextAutoSize,
        )
    }
}

@Composable
private fun KeySurface(
    modifier: Modifier,
    onClick: () -> Unit,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .then(
                if (description != null) {
                    Modifier.clearAndSetSemantics { contentDescription = description }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.BackspaceKey(modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val longClickLabel = stringResource(R.string.editor_a11y_key_clear)
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                role = Role.Button,
                onLongClickLabel = longClickLabel,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = QingciIcons.of("backspace"),
            contentDescription = stringResource(R.string.editor_backspace_desc),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun RowScope.SaveKey(enabled: Boolean, saving: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val background = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val saveDesc = stringResource(R.string.editor_save_desc)
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(background)
            .clickable(enabled = enabled && !saving, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = saveDesc },
        contentAlignment = Alignment.Center,
    ) {
        if (saving) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Text(
                text = stringResource(R.string.editor_save),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
                autoSize = SaveKeyAutoSize,
            )
        }
    }
}

@Composable
private fun AccountTypeChip(type: AccountType, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(shape)
                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = QingciIcons.of(AccountVisuals.of(type).icon),
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = type.label,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                autoSize = ChipTextAutoSize,
            )
        }
    }
}

@Composable
private fun TxnType.labelRes(): Int = when (this) {
    TxnType.EXPENSE -> R.string.editor_type_expense
    TxnType.INCOME -> R.string.editor_type_income
    TxnType.TRANSFER -> R.string.editor_type_transfer
    TxnType.REFUND -> R.string.editor_type_refund
}

private fun Modifier.dashedRoundedBorder(color: Color, cornerRadius: Dp, strokeWidth: Dp = 1.dp): Modifier = drawBehind {
    val stroke = strokeWidth.toPx()
    val inset = stroke / 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(inset, inset),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
        style = Stroke(
            width = stroke,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
        ),
    )
}

private const val GRID_COLUMNS = 4

// ---------------- 按住说话（方案 6.14.1 / 6.14.2） ----------------

/**
 * 顶栏语音入口（v2.25：统一按住说话、松手结束）：
 * 新增模式且非忙碌时展示；离线引擎不可用时仍展示，按住后以 Snackbar 说明原因。
 * 首次按下无权限时发起 RECORD_AUDIO 运行时申请；按住启动会话，松手 stop，手势取消则 cancel。
 * 说话期间按钮保持挂载（仅视觉变化），保证松手事件仍回到这里。
 */
@Composable
private fun VoiceMicButton(
    enabled: Boolean,
    onPermissionRequired: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val context = LocalContext.current
    val description = stringResource(R.string.voice_mic_desc)
    val label = stringResource(R.string.voice_mic_label)
    val tint = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }
    Box(
        modifier = modifier
            .padding(end = 2.dp)
            .height(48.dp)
            .widthIn(min = 64.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            onStart()
                            val released = tryAwaitRelease()
                            if (released) onStop() else onCancel()
                        } else {
                            onPermissionRequired()
                        }
                    },
                )
            }
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    MaterialTheme.colorScheme.primaryContainer.copy(
                        alpha = when {
                            active -> 1f
                            enabled -> 0.7f
                            else -> 0.3f
                        },
                    ),
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = QingciIcons.of("mic"),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = tint,
                maxLines = 1,
                autoSize = VoiceLabelAutoSize,
            )
        }
    }
}

// ---------------- 预览 ----------------

private fun previewEditorState(type: TxnType = TxnType.EXPENSE): EditorUiState {
    val today = LocalDate.of(2026, 12, 25).toEpochDay()
    val categories = SeedData.categories().mapIndexed { index, category -> category.copy(id = index + 1L) }
    val expense = categories.filter { it.type == CategoryType.EXPENSE }
    val income = categories.filter { it.type == CategoryType.INCOME }
    val accounts = SeedData.accounts(ledgerId = 1).mapIndexed { index, account ->
        AccountWithBalance(
            account = account.copy(id = index + 1L),
            balance = if (index == 4) -200_000L else 120_000L,
        )
    }
    val shown = when (type) {
        TxnType.INCOME -> income
        else -> expense
    }
    return EditorUiState(
        loading = false,
        type = type,
        expression = "12.5+3",
        displayAmount = "15.50",
        amountValid = true,
        amountHint = AmountHint.Preview("12.5+3", "15.50"),
        allCategories = categories,
        categories = shown,
        recentCategories = shown.take(4),
        selectedCategoryId = shown.first().id,
        accounts = accounts,
        selectedAccountId = 2L,
        selectedToAccountId = 4L,
        dateEpochDay = today,
        today = today,
        occurredTime = 12 * 60 + 30,
        note = "",
        recentNotes = listOf("午饭", "地铁", "买菜"),
        dirty = true,
        canSave = true,
    )
}

@Preview(name = "记一笔 · 支出", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun EditorExpensePreview() {
    QingciTheme {
        EditorContent(
            state = previewEditorState(TxnType.EXPENSE),
            snackbarHostState = remember { SnackbarHostState() },
            onClose = {}, onSave = {}, onKey = {}, onClear = {}, onSelectType = {}, onSelectCategory = {},
            onNewCategory = {}, onPickAccount = {}, onPickDate = {}, onPickTime = {}, onNoteChange = {},
            onCamera = {}, onGallery = {}, onRemoveReceipt = {}, onPreviewReceipt = {}, onRefund = {},
        )
    }
}

@Preview(name = "记一笔 · 转账", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun EditorTransferPreview() {
    val base = previewEditorState(TxnType.TRANSFER)
    QingciTheme {
        EditorContent(
            state = base.copy(expression = "200", displayAmount = "200.00", amountHint = AmountHint.None),
            snackbarHostState = remember { SnackbarHostState() },
            onClose = {}, onSave = {}, onKey = {}, onClear = {}, onSelectType = {}, onSelectCategory = {},
            onNewCategory = {}, onPickAccount = {}, onPickDate = {}, onPickTime = {}, onNoteChange = {},
            onCamera = {}, onGallery = {}, onRemoveReceipt = {}, onPreviewReceipt = {}, onRefund = {},
        )
    }
}
