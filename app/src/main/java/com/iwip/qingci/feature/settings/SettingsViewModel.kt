package com.iwip.qingci.feature.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.R
import com.iwip.qingci.core.AppExit
import com.iwip.qingci.data.backup.BackupDocument
import com.iwip.qingci.data.backup.BackupError
import com.iwip.qingci.data.backup.BackupInspection
import com.iwip.qingci.data.backup.BackupSchema
import com.iwip.qingci.data.backup.CsvExporter
import com.iwip.qingci.data.backup.ExportScope
import com.iwip.qingci.data.backup.JsonBackupManager
import com.iwip.qingci.data.backup.RestoreOutcome
import com.iwip.qingci.data.backup.RestorePreview
import com.iwip.qingci.data.notify.BudgetAlertNotifier
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.security.AppLockManager
import com.iwip.qingci.data.security.DatabaseEncryptionManager
import com.iwip.qingci.data.security.DbEncryptionOutcome
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.AppLockTimeout
import com.iwip.qingci.domain.model.AppSettings
import com.iwip.qingci.domain.model.ClearAllDataResult
import com.iwip.qingci.domain.model.PinVerifyResult
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode
import com.iwip.qingci.domain.model.WeekStart
import com.iwip.qingci.domain.usecase.ClearAllDataUseCase
import com.iwip.qingci.domain.usecase.PurgeDeletedTxnsUseCase
import com.iwip.qingci.domain.usecase.RecurringGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/** 恢复备份的交互阶段：空闲 →（加密文件）输密码 → 确认覆盖 → 恢复中。 */
sealed interface RestoreUiState {
    data object Idle : RestoreUiState

    /** 加密备份等待输入密码；[wrong] 为 true 表示上一次密码错误 */
    data class PasswordRequired(val fileName: String, val wrong: Boolean = false) : RestoreUiState

    /** 校验通过，等待用户确认覆盖当前数据；[encrypted] 表示选中的是需密码的加密备份（否则为明文备份，无需密码） */
    data class Confirming(val preview: RestorePreview, val encrypted: Boolean = false) : RestoreUiState

    /** 正在读取 / 解密 / 写入数据库 */
    data object Restoring : RestoreUiState
}

/** 设置页状态：外观（皮肤 / 模式 / 动态取色）、周起始日、备份提醒、数据操作忙碌态与恢复阶段。 */
data class SettingsUiState(
    val loading: Boolean = true,
    val skin: SkinId = SkinId.DAILAN,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val dynamicColor: Boolean = false,
    val weekStart: WeekStart = WeekStart.MONDAY,
    val backupReminder: Boolean = true,
    /** 预算超支提醒开关（Android 13+ 需通知权限后才可开启） */
    val budgetAlertEnabled: Boolean = false,
    /** 应用锁开关（方案 6.13） */
    val appLockEnabled: Boolean = false,
    /** 生物识别解锁（仅应用锁开启时有意义） */
    val appLockBiometricEnabled: Boolean = false,
    /** 自动锁定时机：立即 / 1 分钟 / 5 分钟 */
    val appLockTimeout: AppLockTimeout = AppLockTimeout.ONE_MINUTE,
    /** 截图保护（FLAG_SECURE，默认关，独立于应用锁） */
    val screenshotProtection: Boolean = false,
    /** 数据库加密开关（方案 6.13，需先开启应用锁；切换后需退出并重新打开应用生效） */
    val databaseEncrypted: Boolean = false,
    /** 正在导出重加密临时库（开启 / 关闭数据库加密的耗时阶段） */
    val dbRekeying: Boolean = false,
    /** 当前账本名称 / id：导出 CSV、备份 JSON 选择「当前账本」时展示范围 */
    val currentLedgerName: String = "",
    val currentLedgerId: Long? = null,
    val exporting: Boolean = false,
    val backingUp: Boolean = false,
    val restoring: Boolean = false,
    val clearing: Boolean = false,
    val restore: RestoreUiState = RestoreUiState.Idle,
    /** 上次启动收尾数据库加密切换失败的一次性提示（"enable" / "disable"），展示后清除 */
    val rekeyNotice: String? = null,
)

/** 设置页正在进行的耗时操作（同一时刻只允许一个）。 */
private enum class SettingsBusy { NONE, EXPORTING, BACKUP, RESTORING, CLEARING, DB_REKEY }

/** 设置页一次性事件（Snackbar 提示与清空后回到引导）。 */
sealed interface SettingsEvent {
    data class CsvExportDone(val rowCount: Int) : SettingsEvent
    data object CsvExportFailed : SettingsEvent
    data class BackupDone(val txnCount: Int, val encrypted: Boolean) : SettingsEvent
    data object BackupFailed : SettingsEvent
    data class RestoreDone(
        val ledgerCount: Int,
        val txnCount: Int,
        val receiptCount: Int,
        /** 恢复完成后按备份中的周期规则补记的流水笔数（方案 6.12：过期的 next_run_on 由补记追平） */
        val recurringGenerated: Int = 0,
    ) : SettingsEvent
    data class RestoreFailed(@StringRes val messageRes: Int) : SettingsEvent
    data object Cleared : SettingsEvent

    /** 加密库清空完成：库文件已删除、设置已重置，界面提示退出应用（下次打开进入首次引导） */
    data object ClearRestartRequired : SettingsEvent
    data object ClearFailed : SettingsEvent
    data object AppLockEnabled : SettingsEvent
    data object AppLockDisabled : SettingsEvent
    data class AppLockPinWrong(val remainingAttempts: Int) : SettingsEvent
    data class AppLockPinLocked(val remainingMillis: Long) : SettingsEvent
    data object AppLockOperationFailed : SettingsEvent

    /** 数据库加密开启成功：临时库已导出校验，界面弹出不可取消的重启提示 */
    data object DbEncryptionEnabled : SettingsEvent

    /** 数据库加密关闭成功：明文临时库已导出校验，界面弹出不可取消的重启提示 */
    data object DbEncryptionDisabled : SettingsEvent
    data object DbEncryptionNeedsAppLock : SettingsEvent
    data class DbEncryptionPinWrong(val remainingAttempts: Int) : SettingsEvent
    data class DbEncryptionPinLocked(val remainingMillis: Long) : SettingsEvent
    data object DbEncryptionFailed : SettingsEvent

    /** 数据库加密开启期间关闭应用锁被拒绝（需先关闭数据库加密） */
    data object AppLockDisableBlockedByEncryption : SettingsEvent
}

internal fun AppSettings.toSettingsUiState(): SettingsUiState = SettingsUiState(
    loading = false,
    skin = skin,
    themeMode = themeMode,
    dynamicColor = dynamicColor,
    weekStart = weekStart,
    backupReminder = backupReminder,
    budgetAlertEnabled = budgetAlertEnabled,
    appLockEnabled = appLockEnabled,
    appLockBiometricEnabled = appLockBiometricEnabled,
    appLockTimeout = appLockTimeout,
    screenshotProtection = screenshotProtection,
    databaseEncrypted = databaseEncrypted,
)

/**
 * 设置页（方案 6.16 / 6.12）：
 * - 外观 / 周起始日 / 备份提醒直接读写 DataStore，写回后由 AppViewModel 的全局设置流
 *   即时驱动 [com.iwip.qingci.core.designsystem.theme.QingciTheme]，无需重启；
 * - 数据操作：导出 CSV、备份 JSON（明文或密码加密）、从备份恢复（密码 → 预览确认 → 覆盖）、
 *   清空全部数据（成功后发 [SettingsEvent.Cleared]）。
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val ledgerRepository: CurrentLedgerRepository,
    private val csvExporter: CsvExporter,
    private val backupManager: JsonBackupManager,
    private val clearAllDataUseCase: ClearAllDataUseCase,
    private val recurringGenerator: RecurringGenerator,
    private val purgeDeletedTxnsUseCase: PurgeDeletedTxnsUseCase,
    private val budgetAlertNotifier: BudgetAlertNotifier,
    private val appLockManager: AppLockManager,
    private val databaseEncryptionManager: DatabaseEncryptionManager,
    private val appExit: AppExit,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val busy = MutableStateFlow(SettingsBusy.NONE)
    private val restore = MutableStateFlow<RestoreUiState>(RestoreUiState.Idle)
    private val rekeyNotice = MutableStateFlow<String?>(null)

    /** 等待输密码的加密备份文件字节与文件名 */
    private var pendingRestoreBytes: ByteArray? = null
    private var pendingRestoreFileName: String = ""

    /** 校验通过、等待确认覆盖的备份文档 */
    private var pendingDocument: BackupDocument? = null

    init {
        // 上次启动收尾数据库加密切换失败时留下的提示：进入设置页取出展示一次（取出即清除）
        viewModelScope.launch {
            rekeyNotice.value = runCatching { settingsRepository.consumeDbRekeyNotice() }.getOrNull()
        }
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        ledgerRepository.observeCurrent(),
        busy,
        restore,
        rekeyNotice,
    ) { settings, ledger, busyState, restoreState, notice ->
        settings.toSettingsUiState().copy(
            currentLedgerName = ledger?.name.orEmpty(),
            currentLedgerId = ledger?.id,
            exporting = busyState == SettingsBusy.EXPORTING,
            backingUp = busyState == SettingsBusy.BACKUP,
            restoring = busyState == SettingsBusy.RESTORING,
            clearing = busyState == SettingsBusy.CLEARING,
            dbRekeying = busyState == SettingsBusy.DB_REKEY,
            restore = restoreState,
            rekeyNotice = notice,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    /** 收起数据库加密失败提示（Snackbar 展示后调用）。 */
    fun clearRekeyNotice() {
        rekeyNotice.value = null
    }

    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    fun setSkin(skin: SkinId) {
        viewModelScope.launch { settingsRepository.setSkin(skin) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    }

    fun setWeekStart(weekStart: WeekStart) {
        viewModelScope.launch { settingsRepository.setWeekStart(weekStart) }
    }

    fun setBackupReminder(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBackupReminder(enabled) }
    }

    /** 预算超支提醒开关（方案 6.8）：权限申请由设置页在开启前处理，这里只持久化开关。 */
    fun setBudgetAlertEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBudgetAlertEnabled(enabled) }
    }

    // ---------------- 应用锁与截图保护（方案 6.13） ----------------

    /** 开启应用锁：界面已校验两次输入一致且为 6 位数字，这里只负责哈希并写入存储。 */
    fun enableAppLock(pin: String) {
        viewModelScope.launch {
            val ok = appLockManager.enableAppLock(pin)
            _events.emit(if (ok) SettingsEvent.AppLockEnabled else SettingsEvent.AppLockOperationFailed)
        }
    }

    /**
     * 关闭应用锁：必须先用当前 PIN 验证（与锁屏共用失败计数与 30 秒锁定）；
     * 成功后清除 PIN 哈希与生物识别。结果通过事件通知界面。
     */
    fun disableAppLock(pin: String) {
        viewModelScope.launch {
            when (val result = appLockManager.verifyPin(pin)) {
                PinVerifyResult.Success -> {
                    val ok = appLockManager.disableAppLock()
                    when {
                        ok -> _events.emit(SettingsEvent.AppLockDisabled)
                        // 数据库加密开启期间禁止关闭应用锁：PIN 是加密开关凭证，需先关闭数据库加密
                        settingsRepository.settings.first().databaseEncrypted ->
                            _events.emit(SettingsEvent.AppLockDisableBlockedByEncryption)
                        else -> _events.emit(SettingsEvent.AppLockOperationFailed)
                    }
                }
                is PinVerifyResult.Wrong -> if (result.lockedMillis > 0L) {
                    _events.emit(SettingsEvent.AppLockPinLocked(result.lockedMillis))
                } else {
                    _events.emit(SettingsEvent.AppLockPinWrong(result.remainingAttempts))
                }
                is PinVerifyResult.Locked -> _events.emit(SettingsEvent.AppLockPinLocked(result.remainingMillis))
            }
        }
    }

    /** 生物识别解锁开关（设备可用性由设置页检查）。 */
    fun setAppLockBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { appLockManager.setBiometricEnabled(enabled) }
                .onFailure { _events.emit(SettingsEvent.AppLockOperationFailed) }
        }
    }

    /** 自动锁定时机：立即 / 1 分钟 / 5 分钟。 */
    fun setAppLockTimeout(timeout: AppLockTimeout) {
        viewModelScope.launch {
            runCatching { appLockManager.setTimeout(timeout) }
                .onFailure { _events.emit(SettingsEvent.AppLockOperationFailed) }
        }
    }

    /** 截图保护开关：MainActivity 监听该设置即时切换 FLAG_SECURE 与最近任务截图。 */
    fun setScreenshotProtection(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { settingsRepository.setScreenshotProtection(enabled) }
                .onFailure { _events.emit(SettingsEvent.AppLockOperationFailed) }
        }
    }

    // ---------------- 数据库加密（方案 6.13） ----------------

    /**
     * 开启数据库加密：验证 PIN → 生成随机密钥并由 Keystore 封装 → 导出加密临时库并校验 →
     * 写开关与待收尾标记；成功后界面弹出不可取消的重启提示（退出应用后下次启动原子替换文件）。
     */
    fun enableDatabaseEncryption(pin: String) {
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.DB_REKEY
            val outcome = runCatching { databaseEncryptionManager.enable(pin) }
                .getOrDefault(DbEncryptionOutcome.Failed)
            busy.value = SettingsBusy.NONE
            _events.emit(outcome.toEvent(enabling = true))
        }
    }

    /** 关闭数据库加密：验证 PIN → 导出明文临时库并校验 → 写开关为关与待收尾标记；同样需退出应用生效。 */
    fun disableDatabaseEncryption(pin: String) {
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.DB_REKEY
            val outcome = runCatching { databaseEncryptionManager.disable(pin) }
                .getOrDefault(DbEncryptionOutcome.Failed)
            busy.value = SettingsBusy.NONE
            _events.emit(outcome.toEvent(enabling = false))
        }
    }

    private fun DbEncryptionOutcome.toEvent(enabling: Boolean): SettingsEvent = when (this) {
        DbEncryptionOutcome.Success ->
            if (enabling) SettingsEvent.DbEncryptionEnabled else SettingsEvent.DbEncryptionDisabled
        DbEncryptionOutcome.NeedsAppLock -> SettingsEvent.DbEncryptionNeedsAppLock
        is DbEncryptionOutcome.PinWrong -> SettingsEvent.DbEncryptionPinWrong(remainingAttempts)
        is DbEncryptionOutcome.PinLocked -> SettingsEvent.DbEncryptionPinLocked(remainingMillis)
        DbEncryptionOutcome.Failed -> SettingsEvent.DbEncryptionFailed
    }

    /** 退出并重新打开应用（数据库加密切换、加密态清空数据后由界面触发）。 */
    fun exitApp() = appExit.exit()

    // ---------------- 导出 CSV（方案 6.12 / 8.3） ----------------

    /** 导出 CSV 到用户通过系统文件选择器选定的 URI。 */
    fun exportCsv(scope: ExportScope, uri: Uri) {
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.EXPORTING
            val result = runCatching {
                val ledgerId = ledgerRepository.currentId()
                val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入所选位置")
                out.use { csvExporter.export(scope, ledgerId, it) }
            }
            busy.value = SettingsBusy.NONE
            result.fold(
                onSuccess = { _events.emit(SettingsEvent.CsvExportDone(it)) },
                onFailure = { _events.emit(SettingsEvent.CsvExportFailed) },
            )
        }
    }

    // ---------------- 备份 JSON（方案 6.12） ----------------

    /** 备份 JSON（明文或密码加密的 .qingci）到用户选定的 URI，成功重置备份提醒计时。 */
    fun exportBackup(scope: ExportScope, password: String, uri: Uri) {
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.BACKUP
            val result = runCatching {
                val ledgerId = ledgerRepository.currentId()
                val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入所选位置")
                out.use { stream ->
                    backupManager.exportTo(
                        scope = scope,
                        currentLedgerId = ledgerId,
                        password = password.takeIf { it.isNotEmpty() }?.toCharArray(),
                        out = stream,
                    )
                }
            }
            busy.value = SettingsBusy.NONE
            result.fold(
                onSuccess = { _events.emit(SettingsEvent.BackupDone(it.txnCount, it.encrypted)) },
                onFailure = { _events.emit(SettingsEvent.BackupFailed) },
            )
        }
    }

    // ---------------- 从备份恢复（方案 8.4） ----------------

    /** 选定备份文件：读取 → 判定明文 / 加密 → 明文直接校验并进入确认，加密则先要密码。 */
    fun prepareRestore(uri: Uri) {
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.RESTORING
            val bytes = withContext(Dispatchers.IO) { readBackupBytes(uri) }
            if (bytes == null) {
                busy.value = SettingsBusy.NONE
                _events.emit(SettingsEvent.RestoreFailed(R.string.settings_restore_err_read))
                return@launch
            }
            val fileName = withContext(Dispatchers.IO) { displayName(uri) }
            val inspection = withContext(Dispatchers.Default) { backupManager.inspect(bytes, null) }
            busy.value = SettingsBusy.NONE
            when (inspection) {
                BackupInspection.NeedsPassword -> {
                    pendingRestoreBytes = bytes
                    pendingRestoreFileName = fileName
                    restore.value = RestoreUiState.PasswordRequired(fileName)
                }
                is BackupInspection.Ready -> {
                    // 未输入密码即可解析：明文备份（导出时未设密码），确认框里明确告知无需密码
                    pendingDocument = inspection.document
                    pendingRestoreBytes = null
                    restore.value = RestoreUiState.Confirming(inspection.preview, encrypted = false)
                }
                is BackupInspection.Failed -> _events.emit(SettingsEvent.RestoreFailed(inspection.error.messageRes()))
            }
        }
    }

    /** 提交加密备份的密码：错误时停留在密码输入并标记 [RestoreUiState.PasswordRequired.wrong]。 */
    fun submitRestorePassword(password: String) {
        val bytes = pendingRestoreBytes ?: return
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.RESTORING
            val inspection = withContext(Dispatchers.Default) { backupManager.inspect(bytes, password.toCharArray()) }
            busy.value = SettingsBusy.NONE
            when (inspection) {
                BackupInspection.NeedsPassword -> {
                    restore.value = RestoreUiState.PasswordRequired(pendingRestoreFileName, wrong = true)
                }
                is BackupInspection.Ready -> {
                    pendingDocument = inspection.document
                    pendingRestoreBytes = null
                    restore.value = RestoreUiState.Confirming(inspection.preview, encrypted = true)
                }
                is BackupInspection.Failed -> {
                    if (inspection.error == BackupError.WRONG_PASSWORD) {
                        restore.value = RestoreUiState.PasswordRequired(pendingRestoreFileName, wrong = true)
                    } else {
                        clearPendingRestore()
                        _events.emit(SettingsEvent.RestoreFailed(inspection.error.messageRes()))
                    }
                }
            }
        }
    }

    /** 确认覆盖恢复：单事务清库并导入，失败回滚并保留原数据。 */
    fun confirmRestore() {
        val document = pendingDocument ?: return
        val preview = (restore.value as? RestoreUiState.Confirming)?.preview
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.RESTORING
            restore.value = RestoreUiState.Restoring
            val outcome = backupManager.restore(document)
            busy.value = SettingsBusy.NONE
            clearPendingRestore()
            when (outcome) {
                RestoreOutcome.Success -> {
                    // 恢复后按备份中的周期规则追平到今天的待生成流水（方案 6.12）
                    val recurringGenerated = runCatching { recurringGenerator.generate().generated }.getOrDefault(0)
                    // 备份可能带回已超过 30 天的回收站流水：按回收站策略清理（方案 6.10）
                    runCatching { purgeDeletedTxnsUseCase.purgeExpired() }
                    // 恢复备份后当月预算可能已越过阈值：按预算提醒规则检查（方案 6.8）
                    budgetAlertNotifier.checkAfterTxnSaved()
                    _events.emit(
                        SettingsEvent.RestoreDone(
                            ledgerCount = preview?.ledgerCount ?: document.ledgers.size,
                            txnCount = preview?.txnCount ?: document.txns.size,
                            receiptCount = preview?.receiptCount
                                ?: document.txns.count { !it.receiptPath.isNullOrBlank() },
                            recurringGenerated = recurringGenerated,
                        ),
                    )
                }
                RestoreOutcome.Failure -> _events.emit(SettingsEvent.RestoreFailed(R.string.settings_restore_err_db))
            }
        }
    }

    /** 取消恢复流程（读取 / 恢复进行中不允许取消）。 */
    fun cancelRestore() {
        if (busy.value == SettingsBusy.RESTORING) return
        clearPendingRestore()
    }

    // ---------------- 清空全部数据（方案 6.16） ----------------

    /** 清空全部数据：明文库成功后由界面重建 Activity 回到首次引导；加密库清空后需退出应用。 */
    fun clearAllData() {
        viewModelScope.launch {
            if (busy.value != SettingsBusy.NONE) return@launch
            busy.value = SettingsBusy.CLEARING
            val result = clearAllDataUseCase()
            busy.value = SettingsBusy.NONE
            _events.emit(
                when (result) {
                    ClearAllDataResult.CLEARED -> SettingsEvent.Cleared
                    ClearAllDataResult.CLEARED_NEED_RESTART -> SettingsEvent.ClearRestartRequired
                    ClearAllDataResult.FAILED -> SettingsEvent.ClearFailed
                },
            )
        }
    }

    private fun clearPendingRestore() {
        pendingRestoreBytes = null
        pendingRestoreFileName = ""
        pendingDocument = null
        restore.value = RestoreUiState.Idle
    }

    /** 读取备份文件字节，超过 [BackupSchema.MAX_FILE_BYTES] 或读取失败返回 null。 */
    private fun readBackupBytes(uri: Uri): ByteArray? = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > BackupSchema.MAX_FILE_BYTES) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } catch (_: Exception) {
        null
    }

    private fun displayName(uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "备份文件"
    }

    private fun BackupError.messageRes(): Int = when (this) {
        BackupError.WRONG_PASSWORD -> R.string.settings_restore_err_password
        BackupError.VERSION_TOO_NEW -> R.string.settings_restore_err_version
        BackupError.INVALID_FILE, BackupError.INVALID_STRUCTURE -> R.string.settings_restore_err_invalid
        BackupError.DB_FAILED -> R.string.settings_restore_err_db
    }
}
