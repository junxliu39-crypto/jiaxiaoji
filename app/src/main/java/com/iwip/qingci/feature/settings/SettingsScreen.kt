package com.iwip.qingci.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.BuildConfig
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.LocalQingciPalette
import com.iwip.qingci.core.designsystem.theme.QingciPalette
import com.iwip.qingci.core.security.Biometrics
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.backup.BackupNaming
import com.iwip.qingci.data.backup.CsvFormat
import com.iwip.qingci.data.backup.ExportScope
import com.iwip.qingci.data.backup.RestorePreview
import com.iwip.qingci.domain.model.AppLockRules
import com.iwip.qingci.domain.model.AppLockTimeout
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode
import com.iwip.qingci.domain.model.WeekStart
import com.iwip.qingci.feature.lock.ceilSeconds
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** 备份密码最大长度 */
private const val MAX_BACKUP_PASSWORD = 64

// 大字体 / 长文案时按可用宽度自动缩小，避免 200% 字体下截断
private val SettingsTitleAutoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 16.sp, stepSize = 1.sp)
private val ThemeTabAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 1.sp)
private val SkinLabelAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 0.5.sp)

/**
 * 设置页（方案 6.16）：显示（主题模式 / 主题皮肤 / 动态取色 / 周起始日）、
 * 数据（导出 CSV / 备份 JSON / 从备份恢复 / 备份提醒 / 清空全部数据）与关于（版本 + 离线说明）。
 * 外观弹层按方案 7.4 包含主题模式分段 + 5 套皮肤色样，点选即时生效；
 * 导出 / 备份 / 恢复均经系统文件选择器（SAF）读写，不需要存储权限；
 * 恢复按「密码 → 预览确认 → 覆盖」推进；清空成功后由 [onCleared] 重建页面回到首次引导。
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onCleared: () -> Unit = {},
    onAboutClick: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    // Android 13+ 首次开启预算超支提醒时申请通知权限；拒绝则不开启并 Snackbar 提示
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.setBudgetAlertEnabled(true)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(resources.getString(R.string.settings_budget_alert_denied))
            }
        }
    }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    var showWeekStart by rememberSaveable { mutableStateOf(false) }
    // 安全分组（方案 6.13）：设置 PIN → 输入两次确认；关闭应用锁需验证当前 PIN；自动锁定弹层
    var showSetPinDialog by rememberSaveable { mutableStateOf(false) }
    var showDisablePinDialog by rememberSaveable { mutableStateOf(false) }
    var disablePin by rememberSaveable { mutableStateOf("") }
    var disableSubmitting by remember { mutableStateOf(false) }
    var disableError by remember { mutableStateOf<String?>(null) }
    var showTimeoutSheet by rememberSaveable { mutableStateOf(false) }
    // 数据库加密（方案 6.13）：开关需验证当前 PIN；切换成功后弹出不可取消的重启提示
    var dbPinDialog by rememberSaveable { mutableStateOf("") } // "" 无；"enable" / "disable"
    var dbPin by rememberSaveable { mutableStateOf("") }
    var dbPinError by remember { mutableStateOf<String?>(null) }
    var dbRestartReason by rememberSaveable { mutableStateOf("") } // "" 无；"enable" / "disable" / "clear"
    val biometricAvailable = remember { Biometrics.isAvailable(context) }
    var showExportSheet by rememberSaveable { mutableStateOf(false) }
    var showBackupSheet by rememberSaveable { mutableStateOf(false) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var clearInput by rememberSaveable { mutableStateOf("") }
    // CreateDocument 异步返回 URI，暂存发起导出时的参数
    var pendingCsvScope by remember { mutableStateOf<ExportScope?>(null) }
    var pendingBackup by remember { mutableStateOf<Pair<ExportScope, String>?>(null) }
    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val scope = pendingCsvScope
        pendingCsvScope = null
        if (uri != null && scope != null) viewModel.exportCsv(scope, uri)
    }
    fun consumeBackupUri(uri: Uri?) {
        val request = pendingBackup
        pendingBackup = null
        if (uri != null && request != null) viewModel.exportBackup(request.first, request.second, uri)
    }
    val encryptedBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> consumeBackupUri(uri) }
    val plainBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> consumeBackupUri(uri) }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.prepareRestore(uri)
    }
    val dynamicColorSupported = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
    val dynamicActive = state.dynamicColor && dynamicColorSupported
    val busy = state.exporting || state.backingUp || state.restoring || state.clearing || state.dbRekeying

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.CsvExportDone -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.settings_export_done, event.rowCount),
                )
                SettingsEvent.CsvExportFailed -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.settings_export_failed),
                )
                is SettingsEvent.BackupDone -> snackbarHostState.showSnackbar(
                    resources.getString(
                        if (event.encrypted) R.string.settings_backup_done_encrypted else R.string.settings_backup_done_plain,
                        event.txnCount,
                    ),
                )
                SettingsEvent.BackupFailed -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.settings_backup_failed),
                )
                is SettingsEvent.RestoreDone -> {
                    val message = resources.getString(
                        R.string.settings_restore_done,
                        event.ledgerCount,
                        event.txnCount,
                    ) + if (event.receiptCount > 0) {
                        resources.getString(R.string.settings_restore_done_receipts, event.receiptCount)
                    } else {
                        ""
                    } + if (event.recurringGenerated > 0) {
                        resources.getString(R.string.settings_restore_done_recurring, event.recurringGenerated)
                    } else {
                        ""
                    }
                    snackbarHostState.showSnackbar(message)
                }
                is SettingsEvent.RestoreFailed -> snackbarHostState.showSnackbar(
                    resources.getString(event.messageRes),
                )
                SettingsEvent.Cleared -> onCleared()
                SettingsEvent.ClearRestartRequired -> dbRestartReason = "clear"
                SettingsEvent.ClearFailed -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.settings_clear_failed),
                )
                SettingsEvent.AppLockEnabled -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.settings_app_lock_enabled_msg),
                )
                SettingsEvent.AppLockDisabled -> {
                    disableSubmitting = false
                    disablePin = ""
                    disableError = null
                    showDisablePinDialog = false
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.settings_app_lock_disabled_msg),
                    )
                }
                is SettingsEvent.AppLockPinWrong -> {
                    disableSubmitting = false
                    disablePin = ""
                    disableError = resources.getString(R.string.settings_app_lock_wrong, event.remainingAttempts)
                }
                is SettingsEvent.AppLockPinLocked -> {
                    disableSubmitting = false
                    disablePin = ""
                    disableError = resources.getString(
                        R.string.settings_app_lock_locked,
                        ceilSeconds(event.remainingMillis),
                    )
                }
                SettingsEvent.AppLockOperationFailed -> {
                    disableSubmitting = false
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.settings_app_lock_failed_msg),
                    )
                }
                SettingsEvent.AppLockDisableBlockedByEncryption -> {
                    disableSubmitting = false
                    disablePin = ""
                    disableError = null
                    showDisablePinDialog = false
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.settings_db_encryption_disable_first),
                    )
                }
                SettingsEvent.DbEncryptionEnabled -> {
                    dbPinDialog = ""
                    dbPin = ""
                    dbPinError = null
                    dbRestartReason = "enable"
                }
                SettingsEvent.DbEncryptionDisabled -> {
                    dbPinDialog = ""
                    dbPin = ""
                    dbPinError = null
                    dbRestartReason = "disable"
                }
                SettingsEvent.DbEncryptionNeedsAppLock -> {
                    dbPinDialog = ""
                    dbPin = ""
                    dbPinError = null
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.settings_db_encryption_need_app_lock),
                    )
                }
                is SettingsEvent.DbEncryptionPinWrong -> {
                    dbPin = ""
                    dbPinError = resources.getString(
                        R.string.settings_db_encryption_pin_wrong,
                        event.remainingAttempts,
                    )
                }
                is SettingsEvent.DbEncryptionPinLocked -> {
                    dbPin = ""
                    dbPinError = resources.getString(
                        R.string.settings_db_encryption_pin_locked,
                        ceilSeconds(event.remainingMillis),
                    )
                }
                SettingsEvent.DbEncryptionFailed -> {
                    dbPinDialog = ""
                    dbPin = ""
                    dbPinError = null
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.settings_db_encryption_failed_msg),
                    )
                }
            }
        }
    }

    // 上次启动收尾数据库加密切换失败（已自动回滚为原状态、原数据未受影响）：进入设置页提示一次
    LaunchedEffect(state.rekeyNotice) {
        val notice = state.rekeyNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            resources.getString(
                if (notice == "disable") {
                    R.string.settings_db_encryption_rekey_failed_disable
                } else {
                    R.string.settings_db_encryption_rekey_failed_enable
                },
            ),
        )
        viewModel.clearRekeyNotice()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            SettingsTopBar(
                title = stringResource(R.string.settings_title),
                onBack = onBack,
            )
            if (state.loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp),
                ) {
                    Spacer(Modifier.height(4.dp))
                    SectionLabel(stringResource(R.string.settings_group_display))
                    SettingsCard {
                        SettingsRow(
                            icon = "sun",
                            title = stringResource(R.string.settings_theme_mode),
                            subtitle = stringResource(R.string.settings_theme_mode_sub),
                            value = state.themeMode.label,
                            onClick = { showAppearance = true },
                        )
                        RowDivider()
                        SettingsRow(
                            icon = "swatch",
                            title = stringResource(R.string.settings_theme_skin),
                            subtitle = if (dynamicActive) {
                                stringResource(R.string.settings_theme_skin_taken)
                            } else {
                                stringResource(R.string.settings_theme_skin_sub)
                            },
                            value = if (dynamicActive) {
                                stringResource(R.string.settings_theme_skin_taken_value)
                            } else {
                                state.skin.label
                            },
                            enabled = !dynamicActive,
                            onClick = { showAppearance = true },
                        )
                        RowDivider()
                        SwitchRow(
                            icon = "palette",
                            title = stringResource(R.string.settings_dynamic_color),
                            subtitle = if (dynamicColorSupported) {
                                stringResource(R.string.settings_dynamic_color_sub)
                            } else {
                                stringResource(R.string.settings_dynamic_color_unsupported)
                            },
                            checked = dynamicActive,
                            enabled = dynamicColorSupported,
                            onCheckedChange = viewModel::setDynamicColor,
                        )
                        RowDivider()
                        SettingsRow(
                            icon = "calendar",
                            title = stringResource(R.string.settings_week_start),
                            subtitle = stringResource(R.string.settings_week_start_sub),
                            value = state.weekStart.label,
                            onClick = { showWeekStart = true },
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    SectionLabel(stringResource(R.string.settings_group_security))
                    SettingsCard {
                        SwitchRow(
                            icon = "lock",
                            title = stringResource(R.string.settings_app_lock),
                            subtitle = if (state.appLockEnabled) {
                                stringResource(R.string.settings_app_lock_on_sub)
                            } else {
                                stringResource(R.string.settings_app_lock_sub)
                            },
                            checked = state.appLockEnabled,
                            enabled = true,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    // 开启前先设置 6 位 PIN（两次输入确认），确认后才真正开启
                                    showSetPinDialog = true
                                } else if (state.databaseEncrypted) {
                                    // 数据库加密开启期间禁止关闭应用锁（PIN 是加密开关凭证）
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            resources.getString(R.string.settings_db_encryption_disable_first),
                                        )
                                    }
                                } else {
                                    // 关闭前必须验证当前 PIN
                                    disablePin = ""
                                    disableError = null
                                    disableSubmitting = false
                                    showDisablePinDialog = true
                                }
                            },
                        )
                        if (state.appLockEnabled) {
                            RowDivider()
                            SwitchRow(
                                icon = "shield",
                                title = stringResource(R.string.settings_app_lock_biometric),
                                subtitle = if (biometricAvailable) {
                                    stringResource(R.string.settings_app_lock_biometric_sub)
                                } else {
                                    stringResource(R.string.settings_app_lock_biometric_unavailable)
                                },
                                checked = state.appLockBiometricEnabled,
                                enabled = biometricAvailable || state.appLockBiometricEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !biometricAvailable) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                resources.getString(R.string.settings_app_lock_biometric_unavailable),
                                            )
                                        }
                                    } else {
                                        viewModel.setAppLockBiometricEnabled(enabled)
                                    }
                                },
                            )
                            RowDivider()
                            SettingsRow(
                                icon = "key",
                                title = stringResource(R.string.settings_app_lock_timeout),
                                subtitle = stringResource(R.string.settings_app_lock_timeout_sub),
                                value = state.appLockTimeout.label,
                                onClick = { showTimeoutSheet = true },
                            )
                        }
                        RowDivider()
                        SwitchRow(
                            icon = "key",
                            title = stringResource(R.string.settings_db_encryption),
                            subtitle = when {
                                state.databaseEncrypted ->
                                    stringResource(R.string.settings_db_encryption_on_sub)
                                !state.appLockEnabled ->
                                    stringResource(R.string.settings_db_encryption_need_app_lock_sub)
                                else -> stringResource(R.string.settings_db_encryption_sub)
                            },
                            checked = state.databaseEncrypted,
                            enabled = !busy,
                            onCheckedChange = { enabled ->
                                when {
                                    busy -> Unit
                                    enabled && !state.appLockEnabled -> scope.launch {
                                        snackbarHostState.showSnackbar(
                                            resources.getString(R.string.settings_db_encryption_need_app_lock),
                                        )
                                    }
                                    else -> {
                                        dbPin = ""
                                        dbPinError = null
                                        dbPinDialog = if (enabled) "enable" else "disable"
                                    }
                                }
                            },
                        )
                        RowDivider()
                        SwitchRow(
                            icon = "shield",
                            title = stringResource(R.string.settings_screenshot_protection),
                            subtitle = stringResource(R.string.settings_screenshot_protection_sub),
                            checked = state.screenshotProtection,
                            enabled = true,
                            onCheckedChange = viewModel::setScreenshotProtection,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_security_note),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(18.dp))
                    SectionLabel(stringResource(R.string.settings_group_data))
                    SettingsCard {
                        SettingsRow(
                            icon = "file",
                            title = stringResource(R.string.settings_data_export_csv),
                            subtitle = stringResource(R.string.settings_data_export_csv_sub),
                            value = if (state.exporting) {
                                stringResource(R.string.settings_exporting)
                            } else {
                                ""
                            },
                            onClick = { showExportSheet = true },
                            enabled = !busy,
                        )
                        RowDivider()
                        SettingsRow(
                            icon = "backup",
                            title = stringResource(R.string.settings_backup_row),
                            subtitle = stringResource(R.string.settings_backup_row_sub),
                            value = if (state.backingUp) {
                                stringResource(R.string.settings_backing_up)
                            } else {
                                ""
                            },
                            onClick = { showBackupSheet = true },
                            enabled = !busy,
                        )
                        RowDivider()
                        SettingsRow(
                            icon = "restore",
                            title = stringResource(R.string.settings_restore_row),
                            subtitle = stringResource(R.string.settings_restore_row_sub),
                            value = if (state.restoring) {
                                stringResource(R.string.settings_restoring)
                            } else {
                                ""
                            },
                            onClick = { restoreLauncher.launch(arrayOf("*/*")) },
                            enabled = !busy,
                        )
                        RowDivider()
                        SwitchRow(
                            icon = "bell",
                            title = stringResource(R.string.settings_backup_reminder),
                            subtitle = stringResource(R.string.settings_backup_reminder_sub),
                            checked = state.backupReminder,
                            enabled = true,
                            onCheckedChange = viewModel::setBackupReminder,
                        )
                        RowDivider()
                        SwitchRow(
                            icon = "target",
                            title = stringResource(R.string.settings_budget_alert),
                            subtitle = stringResource(R.string.settings_budget_alert_sub),
                            checked = state.budgetAlertEnabled,
                            enabled = true,
                            onCheckedChange = { enabled ->
                                when {
                                    !enabled -> viewModel.setBudgetAlertEnabled(false)
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS,
                                        ) != PackageManager.PERMISSION_GRANTED ->
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    else -> viewModel.setBudgetAlertEnabled(true)
                                }
                            },
                        )
                        RowDivider()
                        SettingsRow(
                            icon = "trash",
                            title = stringResource(R.string.settings_clear_row),
                            subtitle = stringResource(R.string.settings_clear_row_sub),
                            value = "",
                            onClick = {
                                clearInput = ""
                                showClearDialog = true
                            },
                            enabled = !busy,
                            danger = true,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    SectionLabel(stringResource(R.string.settings_group_about))
                    SettingsCard {
                        SettingsRow(
                            icon = "info",
                            title = stringResource(R.string.settings_version),
                            subtitle = stringResource(R.string.about_privacy_row_sub),
                            value = BuildConfig.VERSION_NAME,
                            onClick = onAboutClick,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.settings_privacy_note),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }

    if (showAppearance) {
        AppearanceSheet(
            skin = state.skin,
            themeMode = state.themeMode,
            dynamicColor = dynamicActive,
            onThemeModeSelect = viewModel::setThemeMode,
            onSkinSelect = viewModel::setSkin,
            onDismiss = { showAppearance = false },
        )
    }
    if (showWeekStart) {
        WeekStartSheet(
            selected = state.weekStart,
            onSelect = { weekStart ->
                viewModel.setWeekStart(weekStart)
                showWeekStart = false
            },
            onDismiss = { showWeekStart = false },
        )
    }
    if (showExportSheet) {
        ExportScopeSheet(
            ledgerName = state.currentLedgerName,
            onConfirm = { scope ->
                showExportSheet = false
                pendingCsvScope = scope
                csvLauncher.launch(CsvFormat.suggestedFileName(DateUtil.today()))
            },
            onDismiss = { showExportSheet = false },
        )
    }
    if (showBackupSheet) {
        BackupSheet(
            ledgerName = state.currentLedgerName,
            onConfirm = { scope, password ->
                showBackupSheet = false
                pendingBackup = scope to password
                val now = LocalDateTime.now()
                if (password.isEmpty()) {
                    plainBackupLauncher.launch(BackupNaming.plainFileName(now))
                } else {
                    encryptedBackupLauncher.launch(BackupNaming.encryptedFileName(now))
                }
            },
            onDismiss = { showBackupSheet = false },
        )
    }
    when (val restore = state.restore) {
        RestoreUiState.Idle -> Unit
        is RestoreUiState.PasswordRequired -> RestorePasswordDialog(
            fileName = restore.fileName,
            wrong = restore.wrong,
            submitting = state.restoring,
            onSubmit = viewModel::submitRestorePassword,
            onDismiss = viewModel::cancelRestore,
        )
        is RestoreUiState.Confirming -> RestoreConfirmDialog(
            preview = restore.preview,
            encrypted = restore.encrypted,
            onConfirm = viewModel::confirmRestore,
            onDismiss = viewModel::cancelRestore,
        )
        RestoreUiState.Restoring -> RestoreProgressDialog()
    }
    if (showClearDialog) {
        ClearAllDialog(
            input = clearInput,
            onInputChange = { clearInput = it },
            clearing = state.clearing,
            onConfirm = {
                showClearDialog = false
                viewModel.clearAllData()
            },
            onDismiss = { if (!state.clearing) showClearDialog = false },
        )
    }
    if (showSetPinDialog) {
        SetAppLockPinDialog(
            onConfirm = { pin ->
                showSetPinDialog = false
                viewModel.enableAppLock(pin)
            },
            onDismiss = { showSetPinDialog = false },
        )
    }
    if (showDisablePinDialog) {
        DisableAppLockPinDialog(
            pin = disablePin,
            onPinChange = { disablePin = it },
            error = disableError,
            submitting = disableSubmitting,
            onSubmit = {
                if (disablePin.length == AppLockRules.PIN_LENGTH && !disableSubmitting) {
                    disableSubmitting = true
                    disableError = null
                    viewModel.disableAppLock(disablePin)
                }
            },
            onDismiss = {
                if (!disableSubmitting) {
                    showDisablePinDialog = false
                    disablePin = ""
                    disableError = null
                }
            },
        )
    }
    if (showTimeoutSheet) {
        AppLockTimeoutSheet(
            selected = state.appLockTimeout,
            onSelect = { timeout ->
                viewModel.setAppLockTimeout(timeout)
                showTimeoutSheet = false
            },
            onDismiss = { showTimeoutSheet = false },
        )
    }
    if (dbPinDialog.isNotEmpty()) {
        DbEncryptionPinDialog(
            enabling = dbPinDialog == "enable",
            pin = dbPin,
            onPinChange = { dbPin = it },
            error = dbPinError,
            submitting = state.dbRekeying,
            onSubmit = {
                if (dbPin.length == AppLockRules.PIN_LENGTH && !state.dbRekeying) {
                    dbPinError = null
                    if (dbPinDialog == "enable") {
                        viewModel.enableDatabaseEncryption(dbPin)
                    } else {
                        viewModel.disableDatabaseEncryption(dbPin)
                    }
                }
            },
            onDismiss = {
                if (!state.dbRekeying) {
                    dbPinDialog = ""
                    dbPin = ""
                    dbPinError = null
                }
            },
        )
    }
    if (dbRestartReason.isNotEmpty()) {
        RestartRequiredDialog(
            message = when (dbRestartReason) {
                "enable" -> stringResource(R.string.settings_db_encryption_restart_enable_message)
                "disable" -> stringResource(R.string.settings_db_encryption_restart_disable_message)
                else -> stringResource(R.string.settings_clear_restart_message)
            },
            onExit = viewModel::exitApp,
        )
    }
}

@Composable
private fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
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
            maxLines = 1,
            autoSize = SettingsTitleAutoSize,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.width(48.dp))
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface),
        content = content,
    )
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
    )
}

@Composable
private fun RowIcon(
    icon: String,
    enabled: Boolean,
) {
    val background = if (enabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val tint = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = QingciIcons.of(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsRow(
    icon: String,
    title: String,
    subtitle: String?,
    value: String,
    onClick: (() -> Unit)?,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val largeFont = SettingsA11y.isLargeFont(LocalDensity.current.fontScale)
    val interaction = if (onClick != null) {
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    val valueColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(interaction)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon = icon, enabled = enabled)
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    danger -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onBackground
                },
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (largeFont && value.isNotEmpty()) {
                // 200% 字体：当前值换行到副标题下方，避免与标题挤在同一行
                Spacer(Modifier.height(3.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = valueColor,
                )
            }
        }
        if (!largeFont && value.isNotEmpty()) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = valueColor,
            )
        }
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = QingciIcons.of("chev-right"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun SwitchRow(
    icon: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    // 整行可切换并合并朗读（标题、副标题与开关状态），开关本身不再单独聚焦
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon = icon, enabled = enabled)
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (enabled) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledUncheckedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
            ),
        )
    }
}

// ---------------- 外观弹层（方案 7.4） ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSheet(
    skin: SkinId,
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    onThemeModeSelect: (ThemeMode) -> Unit,
    onSkinSelect: (SkinId) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = LocalQingciPalette.current.isDark
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_appearance_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(16.dp))
            ThemeModeSegmented(selected = themeMode, onSelect = onThemeModeSelect)
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_appearance_skin_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.settings_appearance_skin_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SkinId.entries.forEach { item ->
                    SkinSwatchCard(
                        skin = item,
                        selected = item == skin,
                        enabled = !dynamicColor,
                        isDark = isDark,
                        onClick = { onSkinSelect(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(
                    if (dynamicColor) R.string.settings_appearance_note_taken else R.string.settings_appearance_note,
                ),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.common_done),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun ThemeModeSegmented(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
    ) {
        ThemeMode.entries.forEach { mode ->
            val isSelected = mode == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(mode) }
                    .semantics { this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mode.label,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    autoSize = ThemeTabAutoSize,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SkinSwatchCard(
    skin: SkinId,
    selected: Boolean,
    enabled: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = QingciPalette.of(skin, isDark)
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .alpha(if (enabled) 1f else 0.42f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(palette.primary, palette.primaryStrong))),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = QingciIcons.of("check"),
                        contentDescription = null,
                        tint = palette.onPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = skin.label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            autoSize = SkinLabelAutoSize,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
        )
    }
}

// ---------------- 周起始日弹层 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeekStartSheet(
    selected: WeekStart,
    onSelect: (WeekStart) -> Unit,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_week_sheet_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            WeekStart.entries.forEach { option ->
                val isSelected = option == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { onSelect(option) }
                        .semantics { this.selected = isSelected }
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = QingciIcons.of("check"),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_week_sheet_note),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------- 导出 CSV 范围弹层（方案 8.3） ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportScopeSheet(
    ledgerName: String,
    onConfirm: (ExportScope) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var scope by rememberSaveable { mutableStateOf(ExportScope.CURRENT_LEDGER) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_export_sheet_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.settings_export_scope_title),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                title = stringResource(R.string.settings_export_scope_current),
                description = stringResource(R.string.settings_export_scope_current_desc, ledgerName),
                selected = scope == ExportScope.CURRENT_LEDGER,
                onClick = { scope = ExportScope.CURRENT_LEDGER },
            )
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                title = stringResource(R.string.settings_export_scope_all),
                description = stringResource(R.string.settings_export_scope_all_desc),
                selected = scope == ExportScope.ALL_LEDGERS,
                onClick = { scope = ExportScope.ALL_LEDGERS },
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.settings_export_note),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { onConfirm(scope) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_export_sheet_confirm),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun ScopeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Icon(
                imageVector = QingciIcons.of("check"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// ---------------- 清空全部数据确认（方案 6.16） ----------------

@Composable
private fun ClearAllDialog(
    input: String,
    onInputChange: (String) -> Unit,
    clearing: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val keyword = stringResource(R.string.settings_clear_dialog_keyword)
    val confirmed = input.trim() == keyword
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_clear_dialog_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.settings_clear_dialog_message),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    enabled = !clearing,
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_clear_dialog_input_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = confirmed && !clearing,
            ) {
                Text(
                    text = stringResource(R.string.settings_clear_dialog_confirm),
                    color = if (confirmed && !clearing) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !clearing) {
                Text(
                    text = stringResource(R.string.settings_clear_dialog_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

// ---------------- 备份 JSON 弹层（方案 6.12） ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackupSheet(
    ledgerName: String,
    onConfirm: (ExportScope, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var scope by rememberSaveable { mutableStateOf(ExportScope.CURRENT_LEDGER) }
    var password by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_backup_sheet_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.settings_backup_scope_title),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                title = stringResource(R.string.settings_export_scope_current),
                description = stringResource(R.string.settings_backup_scope_current_desc, ledgerName),
                selected = scope == ExportScope.CURRENT_LEDGER,
                onClick = { scope = ExportScope.CURRENT_LEDGER },
            )
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                title = stringResource(R.string.settings_export_scope_all),
                description = stringResource(R.string.settings_backup_scope_all_desc),
                selected = scope == ExportScope.ALL_LEDGERS,
                onClick = { scope = ExportScope.ALL_LEDGERS },
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.settings_backup_password_title),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { if (it.length <= MAX_BACKUP_PASSWORD) password = it },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                label = { Text(stringResource(R.string.settings_backup_password_label)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    if (password.isEmpty()) {
                        R.string.settings_backup_plain_warning
                    } else {
                        R.string.settings_backup_encrypted_note
                    },
                ),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = if (password.isEmpty()) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.settings_backup_note),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { onConfirm(scope, password) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_backup_sheet_confirm),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

// ---------------- 从备份恢复（方案 8.4） ----------------

@Composable
private fun RestorePasswordDialog(
    fileName: String,
    wrong: Boolean,
    submitting: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by rememberSaveable(fileName) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_restore_password_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.settings_restore_password_message, fileName),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { if (it.length <= MAX_BACKUP_PASSWORD) password = it },
                    enabled = !submitting,
                    singleLine = true,
                    isError = wrong,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.settings_restore_password_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (wrong) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.settings_restore_password_wrong),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(password) },
                enabled = password.isNotEmpty() && !submitting,
            ) {
                Text(
                    text = stringResource(R.string.settings_restore_password_confirm),
                    color = if (password.isNotEmpty() && !submitting) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun RestoreConfirmDialog(
    preview: RestorePreview,
    encrypted: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_restore_confirm_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(
                        R.string.settings_restore_confirm_message,
                        preview.ledgerCount,
                        preview.txnCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 明确告知选中的是加密备份还是明文备份：明文备份导出时未设密码，因此刚才没有密码输入步骤
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        if (encrypted) {
                            R.string.settings_restore_confirm_kind_encrypted
                        } else {
                            R.string.settings_restore_confirm_kind_plain
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (preview.receiptCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_restore_confirm_receipts, preview.receiptCount),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.settings_restore_confirm_action),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun RestoreProgressDialog() {
    AlertDialog(
        onDismissRequest = {},
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_restore_progress_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.settings_restore_progress_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {},
    )
}

// ---------------- 应用锁与截图保护（方案 6.13） ----------------

/**
 * 开启应用锁的 PIN 设置对话框：两步输入（输入 6 位 PIN → 再次输入确认），
 * 两次不一致时提示并回到第一步重输；同时展示「忘记 PIN 无法找回」的警告。
 */
@Composable
private fun SetAppLockPinDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var firstPin by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var mismatch by rememberSaveable { mutableStateOf(false) }
    val pinComplete = pin.length == AppLockRules.PIN_LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_app_lock_dialog_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        pin = value.filter { it in '0'..'9' }.take(AppLockRules.PIN_LENGTH)
                        mismatch = false
                    },
                    singleLine = true,
                    isError = mismatch,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    label = {
                        Text(
                            stringResource(
                                if (confirming) {
                                    R.string.settings_app_lock_dialog_confirm_label
                                } else {
                                    R.string.settings_app_lock_dialog_pin_label
                                },
                            ),
                        )
                    },
                    supportingText = {
                        Text(
                            stringResource(
                                if (confirming) {
                                    R.string.settings_app_lock_dialog_confirm
                                } else {
                                    R.string.settings_app_lock_dialog_enter
                                },
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (mismatch) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.settings_app_lock_dialog_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_app_lock_dialog_warning),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.9f),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!confirming) {
                        firstPin = pin
                        pin = ""
                        confirming = true
                    } else if (pin == firstPin) {
                        onConfirm(pin)
                    } else {
                        mismatch = true
                        confirming = false
                        firstPin = ""
                        pin = ""
                    }
                },
                enabled = pinComplete,
            ) {
                Text(
                    text = stringResource(
                        if (confirming) {
                            R.string.settings_app_lock_dialog_enable
                        } else {
                            R.string.settings_app_lock_dialog_next
                        },
                    ),
                    color = if (pinComplete) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/**
 * 关闭应用锁的验证对话框：输入当前 6 位 PIN；错误与锁定文案由外层事件驱动传入 [error]，
 * 提交期间禁用输入与按钮（[submitting]）。
 */
@Composable
private fun DisableAppLockPinDialog(
    pin: String,
    onPinChange: (String) -> Unit,
    error: String?,
    submitting: Boolean,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val complete = pin.length == AppLockRules.PIN_LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_app_lock_disable_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.settings_app_lock_disable_message),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        onPinChange(value.filter { it in '0'..'9' }.take(AppLockRules.PIN_LENGTH))
                    },
                    enabled = !submitting,
                    singleLine = true,
                    isError = error != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    label = { Text(stringResource(R.string.settings_app_lock_dialog_pin_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit, enabled = complete && !submitting) {
                Text(
                    text = stringResource(R.string.settings_app_lock_disable_confirm),
                    color = if (complete && !submitting) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/** 自动锁定时机弹层：立即 / 1 分钟 / 5 分钟，点选即生效并关闭。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppLockTimeoutSheet(
    selected: AppLockTimeout,
    onSelect: (AppLockTimeout) -> Unit,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_app_lock_timeout_sheet_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            AppLockTimeout.entries.forEach { option ->
                val isSelected = option == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { onSelect(option) }
                        .semantics { this.selected = isSelected }
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = QingciIcons.of("check"),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_app_lock_timeout_sheet_note),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 数据库加密开关的 PIN 验证对话框：开启 / 关闭都必须输入当前 6 位 PIN（与锁屏 / 关闭应用锁共用失败计数）；
 * 开启时明示「需退出重开生效、旧备份需关闭加密或使用相同密码才能恢复、忘记 PIN 后数据不可恢复」。
 */
@Composable
private fun DbEncryptionPinDialog(
    enabling: Boolean,
    pin: String,
    onPinChange: (String) -> Unit,
    error: String?,
    submitting: Boolean,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val complete = pin.length == AppLockRules.PIN_LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        properties = DialogProperties(
            dismissOnBackPress = !submitting,
            dismissOnClickOutside = !submitting,
        ),
        title = {
            Text(
                text = stringResource(
                    if (enabling) {
                        R.string.settings_db_encryption_enable_title
                    } else {
                        R.string.settings_db_encryption_disable_title
                    },
                ),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(
                        if (enabling) {
                            R.string.settings_db_encryption_enable_message
                        } else {
                            R.string.settings_db_encryption_disable_message
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        onPinChange(value.filter { it in '0'..'9' }.take(AppLockRules.PIN_LENGTH))
                    },
                    enabled = !submitting,
                    singleLine = true,
                    isError = error != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    label = { Text(stringResource(R.string.settings_app_lock_dialog_pin_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit, enabled = complete && !submitting) {
                Text(
                    text = if (submitting) {
                        stringResource(R.string.settings_db_encryption_progress)
                    } else {
                        stringResource(
                            if (enabling) {
                                R.string.settings_db_encryption_confirm_enable
                            } else {
                                R.string.settings_db_encryption_confirm_disable
                            },
                        )
                    },
                    color = if (complete && !submitting) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/**
 * 退出重启提示（不可取消）：数据库加密开关切换或加密库清空全部数据后，当前进程仍持有旧数据库连接，
 * 必须退出并重新打开应用才能按新的数据库状态生效。仅提供「退出应用」按钮，拦截返回与点击外部关闭。
 */
@Composable
private fun RestartRequiredDialog(
    message: String,
    onExit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = MaterialTheme.colorScheme.surface,
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        title = {
            Text(
                text = stringResource(R.string.settings_db_encryption_restart_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Text(
                text = message,
                modifier = Modifier.verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = onExit) {
                Text(
                    text = stringResource(R.string.settings_db_encryption_restart_exit),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}
