package com.iwip.qingci.data.security

import android.util.Log
import com.iwip.qingci.core.security.DbKeyProtector
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.DbCryptoMode
import com.iwip.qingci.domain.model.DbEncryptionRules
import com.iwip.qingci.domain.model.PinVerifyResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/** 数据库加密开关结果（设置页据此提示）。 */
sealed interface DbEncryptionOutcome {
    /** 已登记开关 / 密钥 / 待收尾标记：退出并重新打开应用后完成导出与替换并生效 */
    data object Success : DbEncryptionOutcome

    /** 未开启应用锁，不能开关数据库加密 */
    data object NeedsAppLock : DbEncryptionOutcome

    data class PinWrong(val remainingAttempts: Int) : DbEncryptionOutcome

    data class PinLocked(val remainingMillis: Long) : DbEncryptionOutcome

    /** 登记失败（状态不符 / 上次切换尚未收尾 / 写入失败）：原数据库与开关状态保持不变，可重试 */
    data object Failed : DbEncryptionOutcome
}

/**
 * 数据库加密开关流程（方案 6.13）：
 * - 开启与关闭都必须验证应用锁 PIN（与关闭应用锁共用失败计数与 30 秒锁定）；
 * - 开启：生成 256 位随机密钥 → Keystore 封装 → 写 DataStore（开关开 + 密钥记录 + 待收尾 enable）；
 * - 关闭：写 DataStore（开关关 + 待收尾 disable，暂留密钥记录以便失败回滚）；
 * - **本进程只登记、不导出**：真正的 `sqlcipher_export` 导出、行数校验与原子替换由下次启动时
 *   [DatabaseCrypto.ensurePrepared] 在 Room 打开数据库之前完成——避免 SQLCipher 与系统 SQLite
 *   同时打开同一个 WAL 数据库（会争抢锁并切换日志模式，导致导出失败或破坏旧库），
 *   也避免「开启后到退出前」这段时间的写入在替换时丢失；
 * - 成功后当前进程仍按原模式持有数据库连接：界面弹出不可取消的重启提示，退出后由下次启动收尾并按新状态打开；
 * - 下次启动收尾失败时自动回滚为原状态并留下提示（设置页 Snackbar 告知，原数据不受影响）。
 */
@Singleton
class DatabaseEncryptionManager @Inject constructor(
    private val appLockManager: AppLockManager,
    private val databaseCrypto: DatabaseCrypto,
    private val keyProtector: DbKeyProtector,
    private val settingsRepository: SettingsRepository,
) {
    private val mutex = Mutex()

    /** 开启数据库加密（明文库 → 加密库）：验证 PIN → 生成密钥并封装 → 登记开关与待收尾标记。 */
    suspend fun enable(pin: String): DbEncryptionOutcome = mutex.withLock {
        verifyIdentity(pin)?.let { return it }
        withContext(Dispatchers.IO) {
            runCatching {
                if (databaseCrypto.ensurePrepared() != DbCryptoMode.PLAIN) {
                    return@withContext DbEncryptionOutcome.Failed
                }
                if (databaseCrypto.isRekeyPending()) return@withContext DbEncryptionOutcome.Failed
                val key = ByteArray(DbEncryptionRules.KEY_BYTES).also { SecureRandom().nextBytes(it) }
                val blob = keyProtector.wrap(key)
                settingsRepository.markDbEncryptionEnabled(blob)
                DbEncryptionOutcome.Success
            }.getOrElse { error ->
                Log.w(TAG, "enable registration failed", error)
                DbEncryptionOutcome.Failed
            }
        }
    }

    /** 关闭数据库加密（加密库 → 明文库）：验证 PIN → 登记开关关与待收尾标记（暂留密钥记录用于失败回滚）。 */
    suspend fun disable(pin: String): DbEncryptionOutcome = mutex.withLock {
        verifyIdentity(pin)?.let { return it }
        withContext(Dispatchers.IO) {
            runCatching {
                if (databaseCrypto.ensurePrepared() != DbCryptoMode.ENCRYPTED) {
                    return@withContext DbEncryptionOutcome.Failed
                }
                if (databaseCrypto.passphraseOrNull() == null) return@withContext DbEncryptionOutcome.Failed
                if (databaseCrypto.isRekeyPending()) return@withContext DbEncryptionOutcome.Failed
                settingsRepository.markDbEncryptionDisabled()
                DbEncryptionOutcome.Success
            }.getOrElse { error ->
                Log.w(TAG, "disable registration failed", error)
                DbEncryptionOutcome.Failed
            }
        }
    }

    /** 校验应用锁 PIN：可用返回 null，否则返回对应的失败结果。 */
    private suspend fun verifyIdentity(pin: String): DbEncryptionOutcome? {
        if (!appLockManager.state.value.enabled) return DbEncryptionOutcome.NeedsAppLock
        return when (val result = appLockManager.verifyPin(pin)) {
            PinVerifyResult.Success -> null
            is PinVerifyResult.Wrong -> if (result.lockedMillis > 0L) {
                DbEncryptionOutcome.PinLocked(result.lockedMillis)
            } else {
                DbEncryptionOutcome.PinWrong(result.remainingAttempts)
            }
            is PinVerifyResult.Locked -> DbEncryptionOutcome.PinLocked(result.remainingMillis)
        }
    }

    private companion object {
        const val TAG = "DbEncryption"
    }
}
