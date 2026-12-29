package com.iwip.qingci.data.security

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.iwip.qingci.core.security.DbKeyProtector
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseFiles
import com.iwip.qingci.data.db.DatabaseRekeyer
import com.iwip.qingci.data.prefs.DbEncryptionPrefKeys
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.DbCryptoMode
import com.iwip.qingci.domain.model.DbEncryptionRules
import com.iwip.qingci.domain.model.DbFileFormat
import com.iwip.qingci.domain.model.DbRekeyPending
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** 数据库不可恢复的具体原因（恢复页展示诊断码，便于定位；不影响清空数据的恢复路径）。 */
enum class DbCryptoFailure(val code: String) {
    /** 数据库文件已加密，但本机密钥库中拿不到可用密钥（换机 / 密钥库被重置 / 记录丢失） */
    NO_KEY("K1"),

    /** 密钥可以解封，但用 SQLCipher 打不开加密库（口令与文件不匹配或文件损坏） */
    KEY_MISMATCH("K2"),

    /** 启动准备阶段出现未预期异常 */
    STARTUP_ERROR("K3"),
}

/**
 * 数据库加密的打开准备与会话状态（方案 6.13）：
 *
 * 启动（或首次需要打开数据库）时执行一次 [ensurePrepared]（线程安全、幂等、不抛异常）：
 * 1. **收尾设置页登记的加密切换**（此时本进程尚未打开数据库，SQLCipher 可独占文件）：
 *    - 待开启：明文库存在则解封密钥 → 导出加密临时库 → 核对 `txn` 行数 → 原子替换主库 → 清标记；
 *      已是加密库或尚无库文件则只清标记；任何一步失败回滚为明文并记录失败提示；
 *    - 待关闭：加密库存在则解封密钥 → 导出明文临时库 → 核对行数 → 原子替换 → 清全部加密元数据；
 *      失败则恢复开关为开（库保持加密）并记录失败提示；
 * 2. **解封密钥**：加密开关对应 Keystore 封装的密钥记录；解封失败视为无密钥；
 * 3. **看文件头决定模式**：明文文件 → 明文打开（开关为开时自愈为关）；加密文件 + 密钥可用 →
 *    再用 SQLCipher 实际打开校验一次，通过为 [DbCryptoMode.ENCRYPTED]，否则
 *    [DbCryptoMode.UNRECOVERABLE] 并记录 [DbCryptoFailure.KEY_MISMATCH]；加密文件 + 无密钥 →
 *    [DbCryptoMode.UNRECOVERABLE] 并记录 [DbCryptoFailure.NO_KEY]；
 * 4. **自愈**：文件为明文但开关为开（异常残留）→ 清除元数据；文件为加密但开关为关（异常残留）→ 恢复开关为开。
 *
 * 为什么不在设置页直接导出：设置页操作时 Room 正以系统 SQLite 打开同一个数据库（WAL 模式），
 * 再用 SQLCipher（另一份 SQLite 实现）打开同一文件会争抢锁并试图切换日志模式，可能导出 / 校验失败，
 * 甚至破坏旧库的 WAL；把导出与替换推迟到下次启动、数据库尚未打开时，SQLCipher 独占文件，
 * 逻辑与设备测试一致，也不会丢掉「开启后到退出前」这段时间写入的流水。
 */
@Singleton
class DatabaseCrypto @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val settingsRepository: SettingsRepository,
    private val keyProtector: DbKeyProtector,
    private val rekeyer: DatabaseRekeyer,
) {
    private data class Prepared(
        val mode: DbCryptoMode,
        val passphrase: String?,
        val failure: DbCryptoFailure? = null,
    )

    private val lock = Any()

    @Volatile
    private var prepared: Prepared? = null

    private val _mode = MutableStateFlow<DbCryptoMode?>(null)

    /** 数据库打开模式：首次判定前为 null（主界面据此保持底色 / 等待）；不可恢复时展示恢复页。 */
    val mode: StateFlow<DbCryptoMode?> = _mode.asStateFlow()

    private val _failure = MutableStateFlow<DbCryptoFailure?>(null)

    /** 不可恢复时的具体原因（供恢复页展示诊断码）；其余情况为 null。 */
    val failure: StateFlow<DbCryptoFailure?> = _failure.asStateFlow()

    /** 主数据库文件（`<databases>/qingci.db`）。 */
    fun databaseFile(): File = context.getDatabasePath(AppDatabase.NAME)

    /** 重加密临时库（与主库同目录，固定名）。 */
    fun tempFile(): File = DatabaseFiles.tempFile(databaseFile())

    /**
     * 完成启动准备并返回打开模式；幂等、线程安全，内部异常一律按 [DbCryptoMode.UNRECOVERABLE] 处理。
     */
    fun ensurePrepared(): DbCryptoMode {
        prepared?.let { return it.mode }
        synchronized(lock) {
            prepared?.let { return it.mode }
            val result = runCatching { prepareLocked() }
                .getOrElse { error ->
                    Log.w(TAG, "prepare failed", error)
                    Prepared(DbCryptoMode.UNRECOVERABLE, null, DbCryptoFailure.STARTUP_ERROR)
                }
            prepared = result
            _failure.value = result.failure
            _mode.value = result.mode
            return result.mode
        }
    }

    /** 已判定为加密时的 SQLCipher 口令（64 位十六进制）；明文 / 不可恢复返回 null。 */
    fun passphraseOrNull(): String? {
        ensurePrepared()
        val current = prepared ?: return null
        return if (current.mode == DbCryptoMode.ENCRYPTED) current.passphrase else null
    }

    /** 是否存在待收尾的重加密切换（后台维护任务据此跳过本轮，避免写入即将被替换的库）。每次实时读 DataStore。 */
    fun isRekeyPending(): Boolean = runCatching {
        readPrefs()[DbEncryptionPrefKeys.REKEY_PENDING] != null
    }.getOrDefault(false)

    /** 删除主库、侧车文件与重加密临时库（清空全部数据时使用；调用方负责随后退出进程）。 */
    fun deleteAllDatabaseFiles() {
        DatabaseFiles.deleteDatabaseAndTemp(databaseFile())
    }

    private fun prepareLocked(): Prepared {
        var prefs = readPrefs()
        val dbFile = databaseFile()
        val temp = tempFile()

        // 1) 收尾设置页登记的加密切换（本进程尚未打开数据库，SQLCipher 可独占文件）
        when (DbRekeyPending.fromKey(prefs[DbEncryptionPrefKeys.REKEY_PENDING])) {
            DbRekeyPending.ENABLE -> {
                finishEnableLocked(dbFile, temp, prefs)
                prefs = readPrefs()
            }

            DbRekeyPending.DISABLE -> {
                finishDisableLocked(dbFile, temp, prefs)
                prefs = readPrefs()
            }

            null -> {
                // 无待收尾标记却残留临时库：上次导出被中断（进程被杀 / 闪退），直接丢弃
                if (temp.exists()) DatabaseFiles.deleteQuietly(temp)
            }
        }

        // 2) 解封数据库密钥（仅当密钥记录存在且能解封时才算可用；开关状态由下面统一自愈）
        val encryptedFlag = prefs[DbEncryptionPrefKeys.ENCRYPTED] ?: false
        var passphrase: String? = unwrapPassphrase(prefs)

        // 3) 看文件头决定模式
        val format = DatabaseFiles.detectFormat(dbFile)
        var mode = DbEncryptionRules.planOpen(format, hasKey = passphrase != null)
        var failure: DbCryptoFailure? = if (mode == DbCryptoMode.UNRECOVERABLE) {
            DbCryptoFailure.NO_KEY
        } else {
            null
        }

        // 4) 加密库：用 SQLCipher 实际打开校验口令（解封成功但密文损坏 / 密钥不匹配 → 不可恢复）
        if (mode == DbCryptoMode.ENCRYPTED && format == DbFileFormat.ENCRYPTED) {
            val candidate = passphrase
            val usable = candidate != null &&
                runCatching { rekeyer.txnCount(dbFile, candidate) }
                    .onFailure { Log.w(TAG, "encrypted database validation failed", it) }
                    .isSuccess
            if (!usable) {
                mode = DbCryptoMode.UNRECOVERABLE
                failure = if (candidate == null) DbCryptoFailure.NO_KEY else DbCryptoFailure.KEY_MISMATCH
                passphrase = null
            }
        }

        // 5) 自愈开关状态
        when {
            mode == DbCryptoMode.PLAIN && encryptedFlag -> {
                // 明文文件（或缺失且无可用密钥）但开关为开：视为异常残留，回写为未加密并作废密钥
                blockingEdit { settingsRepository.clearDbEncryptionMeta() }
                DatabaseFiles.deleteQuietly(temp)
                passphrase = null
            }

            mode == DbCryptoMode.ENCRYPTED && !encryptedFlag -> {
                // 加密文件但开关为关（关闭未完成 / 替换失败回滚）→ 恢复为开启，密钥保留
                blockingEdit { settingsRepository.restoreDbEncryptionEnabled() }
            }
        }

        if (mode == DbCryptoMode.UNRECOVERABLE) {
            Log.w(TAG, "database unrecoverable: ${failure?.code} format=$format hasKey=${passphrase != null}")
        }
        return Prepared(mode, if (mode == DbCryptoMode.ENCRYPTED) passphrase else null, failure)
    }

    /**
     * 收尾开启数据库加密：设置页只登记「开关开 + 密钥记录 + 待收尾 enable」，这里在数据库尚未打开时
     * 导出加密临时库、核对行数并原子替换主库；失败则回滚为明文（清元数据 + 记录失败提示）。
     */
    private fun finishEnableLocked(dbFile: File, temp: File, prefs: Preferences) {
        val passphrase = unwrapPassphrase(prefs)
        if (passphrase == null) {
            Log.w(TAG, "enable: key unavailable, keep plaintext")
            fallbackPlain(temp, notice = NOTICE_ENABLE)
            return
        }
        val format = DatabaseFiles.detectFormat(dbFile)
        if (format == DbFileFormat.ENCRYPTED || format == DbFileFormat.MISSING) {
            // 已是加密库（上一次启动已替换成功）或尚无数据库文件（首次创建即加密）：无需导出
            DatabaseFiles.deleteQuietly(temp)
            blockingEdit { settingsRepository.clearDbRekeyPending() }
            return
        }
        try {
            val expected = rekeyer.txnCount(dbFile, "")
            val candidateOk = temp.isFile &&
                runCatching { rekeyer.txnCount(temp, passphrase) }.getOrNull() == expected
            if (!candidateOk) {
                DatabaseFiles.deleteQuietly(temp)
                rekeyer.exportTo(dbFile, "", temp, passphrase)
                val actual = rekeyer.txnCount(temp, passphrase)
                check(actual == expected) { "export row count mismatch: $actual != $expected" }
            }
            DatabaseFiles.replaceWith(temp, dbFile)
            check(DatabaseFiles.detectFormat(dbFile) == DbFileFormat.ENCRYPTED) { "swapped file is not encrypted" }
            blockingEdit { settingsRepository.clearDbRekeyPending() }
            Log.i(TAG, "enable: database re-encrypted, rows=$expected")
        } catch (t: Throwable) {
            Log.w(TAG, "enable: rekey failed", t)
            // 替换不可逆：若主库已是加密格式，绝不能再按明文回滚（否则密钥被清、数据再也打不开），
            // 保留密钥与开启记录并清待收尾标记；后续启动若仍打不开会进入恢复页并给出诊断码。
            if (DatabaseFiles.detectFormat(dbFile) == DbFileFormat.ENCRYPTED) {
                Log.w(TAG, "enable: main file is already encrypted, keep encryption metadata")
                blockingEdit { settingsRepository.restoreDbEncryptionEnabled() }
            } else {
                fallbackPlain(temp, notice = NOTICE_ENABLE)
            }
        }
    }

    /**
     * 收尾关闭数据库加密：在数据库尚未打开时把加密库导出为明文临时库、核对行数并原子替换主库，
     * 随后清除全部加密元数据；失败则恢复开关为开（数据库仍加密，下次启动照常打开）并记录失败提示。
     */
    private fun finishDisableLocked(dbFile: File, temp: File, prefs: Preferences) {
        val format = DatabaseFiles.detectFormat(dbFile)
        if (format != DbFileFormat.ENCRYPTED) {
            // 已是明文（上一次启动已替换成功）或没有文件：清掉全部加密元数据即可
            DatabaseFiles.deleteQuietly(temp)
            blockingEdit { settingsRepository.clearDbEncryptionMeta() }
            return
        }
        val passphrase = unwrapPassphrase(prefs)
        if (passphrase == null) {
            // 加密库但拿不到密钥：保持原状，由后续判定进入恢复页并给出诊断码
            Log.w(TAG, "disable: key unavailable")
            return
        }
        try {
            val expected = rekeyer.txnCount(dbFile, passphrase)
            val candidateOk = temp.isFile &&
                runCatching { rekeyer.txnCount(temp, "") }.getOrNull() == expected
            if (!candidateOk) {
                DatabaseFiles.deleteQuietly(temp)
                rekeyer.exportTo(dbFile, passphrase, temp, "")
                val actual = rekeyer.txnCount(temp, "")
                check(actual == expected) { "export row count mismatch: $actual != $expected" }
            }
            DatabaseFiles.replaceWith(temp, dbFile)
            check(DatabaseFiles.detectFormat(dbFile) == DbFileFormat.PLAIN) { "swapped file is not plain" }
            blockingEdit { settingsRepository.clearDbEncryptionMeta() }
            Log.i(TAG, "disable: database re-exported to plaintext, rows=$expected")
        } catch (t: Throwable) {
            Log.w(TAG, "disable: rekey failed", t)
            DatabaseFiles.deleteQuietly(temp)
            DatabaseFiles.deleteSidecars(temp)
            if (DatabaseFiles.detectFormat(dbFile) == DbFileFormat.PLAIN) {
                // 替换已完成：主库已是明文，直接清元数据即可
                blockingEdit { settingsRepository.clearDbEncryptionMeta() }
            } else {
                // 主库仍是加密文件：恢复开关为开（保持加密），下次启动照常打开
                blockingEdit { settingsRepository.restoreDbEncryptionEnabled() }
                blockingEdit { settingsRepository.setDbRekeyNotice(NOTICE_DISABLE) }
            }
        }
    }

    /** 开启失败回滚为明文：删临时库、清加密元数据并记下失败提示，原明文库保持可用。 */
    private fun fallbackPlain(temp: File, notice: String) {
        DatabaseFiles.deleteQuietly(temp)
        DatabaseFiles.deleteSidecars(temp)
        blockingEdit { settingsRepository.clearDbEncryptionMeta() }
        blockingEdit { settingsRepository.setDbRekeyNotice(notice) }
    }

    /** 解封数据库密钥为 SQLCipher 口令（64 位十六进制）；记录缺失 / 解封失败 / 格式非法一律返回 null。 */
    private fun unwrapPassphrase(prefs: Preferences): String? {
        val blob = prefs[DbEncryptionPrefKeys.KEY_BLOB]
        if (blob.isNullOrBlank()) return null
        return runCatching { keyProtector.unwrap(blob) }
            .onFailure { Log.w(TAG, "database key unwrap failed", it) }
            .getOrNull()
            ?.let { key -> runCatching { DbEncryptionRules.passphraseOf(key) }.getOrNull() }
    }

    private fun readPrefs(): Preferences = runBlocking {
        dataStore.data
            .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
            .first()
    }

    private fun blockingEdit(block: suspend () -> Unit) {
        runBlocking { runCatching { block() } }
    }

    companion object {
        private const val TAG = "DbCrypto"
        private const val NOTICE_ENABLE = "enable"
        private const val NOTICE_DISABLE = "disable"
    }
}
