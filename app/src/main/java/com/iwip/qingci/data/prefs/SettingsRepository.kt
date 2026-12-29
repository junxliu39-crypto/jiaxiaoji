package com.iwip.qingci.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.iwip.qingci.domain.model.AppLockTimeout
import com.iwip.qingci.domain.model.AppSettings
import com.iwip.qingci.domain.model.DbRekeyPending
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode
import com.iwip.qingci.domain.model.WeekStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 数据库加密相关 DataStore 键（方案 6.13）：开关与 [AppSettings.databaseEncrypted] 对应；
 * 密钥封装记录与待收尾的重加密标记由 [com.iwip.qingci.data.security.DatabaseCrypto] 直接读写，
 * 不展示、不进备份，`resetAll()` 一并清空。
 */
internal object DbEncryptionPrefKeys {
    val ENCRYPTED = booleanPreferencesKey("db_encrypted")
    val KEY_BLOB = stringPreferencesKey("db_key_blob")
    val REKEY_PENDING = stringPreferencesKey("db_rekey_pending")

    /** 上次加密切换在启动收尾时失败的一次性提示（"enable" / "disable"），进入设置页提示后清除 */
    val NOTICE = stringPreferencesKey("db_rekey_notice")
}

/**
 * 轻量设置（DataStore Preferences）：皮肤、主题模式、引导完成标记等。
 * 应用锁、截图保护、数据库加密开关、备份提醒时间、默认账户等在 M1–M3 追加 key，不放入数据库。
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val SKIN = stringPreferencesKey("skin_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        /** 品牌更名 + 默认外观切换（黛蓝 / 浅色）的一次性迁移标记，避免覆盖迁移后用户自己的选择 */
        val APPEARANCE_V2_MIGRATED = booleanPreferencesKey("appearance_v2_migrated")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val WEEK_START = stringPreferencesKey("week_start")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val ONBOARDING_DONE_AT = longPreferencesKey("onboarding_done_at")
        val BACKUP_REMINDER = booleanPreferencesKey("backup_reminder")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val BANNER_DISMISSED_AT = longPreferencesKey("banner_dismissed_at")
        val LAST_ACCOUNT_ID = longPreferencesKey("last_account_id")
        val CURRENT_LEDGER_ID = longPreferencesKey("current_ledger_id")
        val BUDGET_ALERT_ENABLED = booleanPreferencesKey("budget_alert_enabled")
        val BUDGET_ALERT_NOTIFIED = stringSetPreferencesKey("budget_alert_notified")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val APP_LOCK_BIOMETRIC = booleanPreferencesKey("app_lock_biometric")
        val APP_LOCK_TIMEOUT = stringPreferencesKey("app_lock_timeout")
        val SCREENSHOT_PROTECTION = booleanPreferencesKey("screenshot_protection")
    }

    val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            val lastAccountId = prefs[Keys.LAST_ACCOUNT_ID]?.takeIf { it > 0 }
            val currentLedgerId = prefs[Keys.CURRENT_LEDGER_ID]?.takeIf { it > 0 }
            AppSettings(
                skin = SkinId.fromKey(prefs[Keys.SKIN]),
                themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
                weekStart = WeekStart.fromKey(prefs[Keys.WEEK_START]),
                onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
                onboardingDoneAt = prefs[Keys.ONBOARDING_DONE_AT]?.takeIf { it > 0 },
                backupReminder = prefs[Keys.BACKUP_REMINDER] ?: true,
                lastBackupAt = prefs[Keys.LAST_BACKUP_AT]?.takeIf { it > 0 },
                bannerDismissedAt = prefs[Keys.BANNER_DISMISSED_AT]?.takeIf { it > 0 },
                lastAccountId = lastAccountId,
                currentLedgerId = currentLedgerId,
                budgetAlertEnabled = prefs[Keys.BUDGET_ALERT_ENABLED] ?: false,
                appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
                appLockPinHash = prefs[Keys.APP_LOCK_PIN_HASH]?.takeIf { it.isNotBlank() },
                appLockBiometricEnabled = prefs[Keys.APP_LOCK_BIOMETRIC] ?: false,
                appLockTimeout = AppLockTimeout.fromKey(prefs[Keys.APP_LOCK_TIMEOUT]),
                screenshotProtection = prefs[Keys.SCREENSHOT_PROTECTION] ?: false,
                databaseEncrypted = prefs[DbEncryptionPrefKeys.ENCRYPTED] ?: false,
            )
        }

    /**
     * 一次性把旧默认外观（青瓷 · 跟随系统）迁移为新默认（黛蓝 · 浅色）：仅首次启动执行一次，
     * 写入迁移标记后不再干预，用户在设置页改过的皮肤 / 深浅模式此后照常生效。
     */
    suspend fun migrateAppearanceDefaultsIfNeeded() = dataStore.edit { prefs ->
        if (prefs[Keys.APPEARANCE_V2_MIGRATED] != true) {
            prefs[Keys.SKIN] = SkinId.DAILAN.key
            prefs[Keys.THEME_MODE] = ThemeMode.LIGHT.key
            prefs[Keys.APPEARANCE_V2_MIGRATED] = true
        }
    }

    suspend fun setSkin(skin: SkinId) = dataStore.edit { it[Keys.SKIN] = skin.key }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit { it[Keys.THEME_MODE] = mode.key }

    suspend fun setDynamicColor(enabled: Boolean) = dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }

    suspend fun setWeekStart(weekStart: WeekStart) = dataStore.edit { it[Keys.WEEK_START] = weekStart.key }

    /** 首次完成引导时顺带记录完成时间（仅首次写入，作为备份提醒 30 天计时起点）。 */
    suspend fun setOnboardingDone(done: Boolean) = dataStore.edit { prefs ->
        prefs[Keys.ONBOARDING_DONE] = done
        if (done && prefs[Keys.ONBOARDING_DONE_AT] == null) {
            prefs[Keys.ONBOARDING_DONE_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setBackupReminder(enabled: Boolean) = dataStore.edit { it[Keys.BACKUP_REMINDER] = enabled }

    /** 成功导出 CSV / 备份 JSON 后调用：重置备份提醒计时（方案 6.12）。 */
    suspend fun setLastBackupAt(at: Long) = dataStore.edit { it[Keys.LAST_BACKUP_AT] = at }

    /** 用户关闭明细页备份提示条：7 天内不再出现。 */
    suspend fun setBannerDismissedAt(at: Long) = dataStore.edit { it[Keys.BANNER_DISMISSED_AT] = at }

    suspend fun setLastAccountId(accountId: Long) = dataStore.edit { it[Keys.LAST_ACCOUNT_ID] = accountId }

    /**
     * 切换当前账本（M3 账本管理）；传 null 或非法值表示清除选择，回退到排序最前的未归档账本。
     */
    suspend fun setCurrentLedgerId(ledgerId: Long?) = dataStore.edit { prefs ->
        if (ledgerId == null || ledgerId <= 0) {
            prefs.remove(Keys.CURRENT_LEDGER_ID)
        } else {
            prefs[Keys.CURRENT_LEDGER_ID] = ledgerId
        }
    }

    /** 预算超支提醒开关（方案 6.8）：需用户主动开启，Android 13+ 开启前还应取得通知权限。 */
    suspend fun setBudgetAlertEnabled(enabled: Boolean) = dataStore.edit { it[Keys.BUDGET_ALERT_ENABLED] = enabled }

    /**
     * 当月已发送的预算提醒记录（`ledgerId:作用域:yyyy-MM:级别`，见 `BudgetAlertRules`），
     * 用于「每次序每月每预算最多两次」的抑制；一次性读取，不进入全局设置流。
     */
    suspend fun budgetAlertNotified(): Set<String> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .first()[Keys.BUDGET_ALERT_NOTIFIED] ?: emptySet()

    /** 写回提醒记录（调用方已用 `BudgetAlertRules.pruneOtherMonths` 裁剪为当月条目）。 */
    suspend fun setBudgetAlertNotified(entries: Set<String>) = dataStore.edit { prefs ->
        if (entries.isEmpty()) {
            prefs.remove(Keys.BUDGET_ALERT_NOTIFIED)
        } else {
            prefs[Keys.BUDGET_ALERT_NOTIFIED] = entries
        }
    }

    // ---------------- 应用锁与截图保护（方案 6.13） ----------------

    /**
     * 开启应用锁：在同一事务内写入开关与 PIN 哈希（不存明文），并先关闭生物识别；
     * 自动锁定时机保留原值（首次默认 1 分钟）。
     */
    suspend fun enableAppLock(pinHash: String) = dataStore.edit { prefs ->
        prefs[Keys.APP_LOCK_ENABLED] = true
        prefs[Keys.APP_LOCK_PIN_HASH] = pinHash
        prefs[Keys.APP_LOCK_BIOMETRIC] = false
    }

    /** 关闭应用锁：清除 PIN 哈希与生物识别开关（自动锁定时机保留，下次开启沿用）。 */
    suspend fun clearAppLock() = dataStore.edit { prefs ->
        prefs[Keys.APP_LOCK_ENABLED] = false
        prefs.remove(Keys.APP_LOCK_PIN_HASH)
        prefs[Keys.APP_LOCK_BIOMETRIC] = false
    }

    /** 生物识别解锁开关（仅应用锁开启时有意义）。 */
    suspend fun setAppLockBiometricEnabled(enabled: Boolean) =
        dataStore.edit { it[Keys.APP_LOCK_BIOMETRIC] = enabled }

    /** 自动锁定时机：立即 / 1 分钟 / 5 分钟。 */
    suspend fun setAppLockTimeout(timeout: AppLockTimeout) =
        dataStore.edit { it[Keys.APP_LOCK_TIMEOUT] = timeout.key }

    /** 截图保护开关：FLAG_SECURE 禁止截屏并隐藏最近任务预览（独立于应用锁，默认关）。 */
    suspend fun setScreenshotProtection(enabled: Boolean) =
        dataStore.edit { it[Keys.SCREENSHOT_PROTECTION] = enabled }

    // ---------------- 数据库加密（方案 6.13） ----------------

    /**
     * 标记开启数据库加密：写入开关、Keystore 封装的密钥记录与待收尾标记（`db_rekey_pending = enable`）。
     * 调用前重加密临时库已导出并校验；进程退出后由下次启动先替换文件再用新密钥打开。
     */
    suspend fun markDbEncryptionEnabled(keyBlob: String) = dataStore.edit { prefs ->
        prefs[DbEncryptionPrefKeys.ENCRYPTED] = true
        prefs[DbEncryptionPrefKeys.KEY_BLOB] = keyBlob
        prefs[DbEncryptionPrefKeys.REKEY_PENDING] = DbRekeyPending.ENABLE.key
    }

    /**
     * 标记关闭数据库加密：开关写为关并写入待收尾标记（`db_rekey_pending = disable`）。
     * 密钥封装记录暂时保留：若下次启动替换文件失败、原加密库仍在，还能用旧密钥打开（回滚为加密开启），
     * 替换成功后由 [clearDbEncryptionMeta] 一并清除。
     */
    suspend fun markDbEncryptionDisabled() = dataStore.edit { prefs ->
        prefs[DbEncryptionPrefKeys.ENCRYPTED] = false
        prefs[DbEncryptionPrefKeys.REKEY_PENDING] = DbRekeyPending.DISABLE.key
    }

    /**
     * 自愈：数据库文件仍是加密的但开关为关（关闭加密未完成 / 替换失败回滚）→
     * 开关恢复为开并清除待收尾标记，密钥记录保留。
     */
    suspend fun restoreDbEncryptionEnabled() = dataStore.edit { prefs ->
        prefs[DbEncryptionPrefKeys.ENCRYPTED] = true
        prefs.remove(DbEncryptionPrefKeys.REKEY_PENDING)
    }

    /** 清除待收尾标记（下次启动完成文件替换后调用）。 */
    suspend fun clearDbRekeyPending() = dataStore.edit { prefs ->
        prefs.remove(DbEncryptionPrefKeys.REKEY_PENDING)
    }

    /** 清除数据库加密元数据（数据库文件为明文 / 缺失时自愈：视为未开启，密钥记录作废）。 */
    suspend fun clearDbEncryptionMeta() = dataStore.edit { prefs ->
        prefs.remove(DbEncryptionPrefKeys.ENCRYPTED)
        prefs.remove(DbEncryptionPrefKeys.KEY_BLOB)
        prefs.remove(DbEncryptionPrefKeys.REKEY_PENDING)
    }

    /** 记录一次加密切换失败提示（启动收尾失败时写入，下次进入设置页由 [consumeDbRekeyNotice] 取出展示）。 */
    suspend fun setDbRekeyNotice(value: String) = dataStore.edit { prefs ->
        prefs[DbEncryptionPrefKeys.NOTICE] = value
    }

    /** 取出并清除未展示的加密切换失败提示；没有时返回 null。 */
    suspend fun consumeDbRekeyNotice(): String? {
        var value: String? = null
        dataStore.edit { prefs ->
            value = prefs[DbEncryptionPrefKeys.NOTICE]
            prefs.remove(DbEncryptionPrefKeys.NOTICE)
        }
        return value
    }

    /** 清空全部数据（方案 6.16）：所有偏好回到初始值（含数据库加密元数据；引导完成标记一并清除，重新进入首次引导）。 */
    suspend fun resetAll() = dataStore.edit { it.clear() }
}
