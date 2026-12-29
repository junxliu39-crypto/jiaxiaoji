package com.iwip.qingci.data.security

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.iwip.qingci.core.security.PinHasher
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.AppLockRules
import com.iwip.qingci.domain.model.AppLockState
import com.iwip.qingci.domain.model.AppLockTimeout
import com.iwip.qingci.domain.model.PinAttemptTracker
import com.iwip.qingci.domain.model.PinVerifyResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 应用锁会话管理（方案 6.13）：
 * - 监听 DataStore 设置，维护 [state]（是否启用 / 当前是否锁定 / 生物识别 / 自动锁定时机）；
 * - 冷启动首次读到已启用即锁定；在本进程前台期间解锁后不再重复要求验证；
 * - 通过 `ProcessLifecycleOwner` 记录进入后台的时刻，回到前台时按「自动锁定」时长决定是否重新锁定
 *   （「立即」任意后台时长都锁；其余严格超过设定时长才锁）；
 * - 会话内新开启应用锁不立即锁定（用户刚设置完 PIN），关闭应用锁 / 清空全部数据后自动解除；
 * - PIN 校验使用 PBKDF2（Default 线程），连续输错 5 次锁定 30 秒（纯内存计数，杀进程后重新计时）。
 *
 * 必须保证进程内只存在一个实例（Hilt `@Singleton`，由 `QingciApp` 在启动时注入初始化）。
 */
@Singleton
class AppLockManager @Inject constructor(
    private val settingsRepository: SettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(AppLockState())
    val state: StateFlow<AppLockState> = _state.asStateFlow()

    private val attempts = PinAttemptTracker()

    /** 单调时钟（毫秒）：后台停留时长与锁定倒计时均基于它，不受用户改系统时间影响。 */
    private val timeSource: () -> Long = { SystemClock.elapsedRealtime() }

    /** 当前 PIN 哈希记录（仅内存，来自 DataStore 设置流；不对外暴露） */
    @Volatile
    private var pinHash: String? = null

    /** 数据库加密开关（来自设置流）：开启期间禁止关闭应用锁（需先关闭数据库加密） */
    @Volatile
    private var databaseEncrypted: Boolean = false

    private var backgroundedAt: Long = 0L
    private var foregroundedOnce: Boolean = false

    /** 上一次生效的启用状态；null 表示尚未读到首次设置 */
    private var appliedEnabled: Boolean? = null

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val current = _state.value
                if (!foregroundedOnce) {
                    foregroundedOnce = true
                    // 冷启动：设置尚未读到时由下面的 settings 收集回调锁定
                    if (current.enabled && appliedEnabled != null) {
                        _state.update { it.copy(locked = true) }
                    }
                } else if (current.enabled &&
                    AppLockRules.shouldLockOnReturn(current.timeout, timeSource() - backgroundedAt)
                ) {
                    _state.update { it.copy(locked = true) }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                backgroundedAt = timeSource()
            }
        })
        scope.launch {
            settingsRepository.settings.collect { settings ->
                val enabled = settings.appLockEnabled && !settings.appLockPinHash.isNullOrBlank()
                pinHash = settings.appLockPinHash
                databaseEncrypted = settings.databaseEncrypted
                val previous = appliedEnabled
                appliedEnabled = enabled
                if (!enabled) attempts.reset()
                _state.update { current ->
                    val locked = when {
                        !enabled -> false
                        previous == null -> true // 冷启动首次读取：已启用即锁定
                        previous != enabled -> false // 会话内刚开启：视为已验证
                        else -> current.locked
                    }
                    current.copy(
                        loaded = true,
                        enabled = enabled,
                        locked = locked,
                        biometricEnabled = enabled && settings.appLockBiometricEnabled,
                        timeout = settings.appLockTimeout,
                    )
                }
            }
        }
    }

    /** 当前剩余锁定毫秒数（锁屏倒计时与设置页验证共用）；0 表示可以尝试。 */
    fun lockRemainingMillis(): Long = attempts.remainingLockMillis(timeSource())

    /**
     * 校验 PIN：锁定期间直接返回 [PinVerifyResult.Locked]；否则在 Default 线程计算 PBKDF2 哈希比对。
     * 成功 → 重置失败计数并解锁当前会话（关闭应用锁验证时同样解锁，无副作用）；失败 → 计数，
     * 第 5 次失败锁定 30 秒（返回 `Wrong(remainingAttempts = 0, lockedMillis = 30_000)`）。
     */
    suspend fun verifyPin(pin: String): PinVerifyResult {
        val now = timeSource()
        val remaining = attempts.remainingLockMillis(now)
        if (remaining > 0L) return PinVerifyResult.Locked(remaining)
        val record = pinHash
        if (record == null || !AppLockRules.isValidPin(pin)) return failureResult(now)
        val matched = withContext(Dispatchers.Default) { PinHasher.verify(pin, record) }
        if (!matched) return failureResult(now)
        attempts.reset()
        _state.update { it.copy(locked = false) }
        return PinVerifyResult.Success
    }

    /** 生物识别成功：解锁当前会话并重置 PIN 失败计数。 */
    fun unlock() {
        attempts.reset()
        _state.update { it.copy(locked = false) }
    }

    /** 开启应用锁（设置 PIN 后调用）：哈希后写入 DataStore；写入失败返回 false，状态由设置流同步。 */
    suspend fun enableAppLock(pin: String): Boolean {
        if (!AppLockRules.isValidPin(pin)) return false
        val record = withContext(Dispatchers.Default) { PinHasher.hash(pin) }
        val ok = runCatching { settingsRepository.enableAppLock(record) }.isSuccess
        if (ok) attempts.reset()
        return ok
    }

    /**
     * 关闭应用锁（调用方应先用 [verifyPin] 验证当前 PIN）：清除 PIN 哈希与生物识别开关。
     * 数据库加密开启期间拒绝（返回 false）：PIN 是加密开关的凭证与「忘记 PIN 只能清空数据」的前提，
     * 必须先关闭数据库加密。
     */
    suspend fun disableAppLock(): Boolean {
        if (databaseEncrypted) return false
        val ok = runCatching { settingsRepository.clearAppLock() }.isSuccess
        if (ok) {
            attempts.reset()
            _state.update { it.copy(locked = false) }
        }
        return ok
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        settingsRepository.setAppLockBiometricEnabled(enabled)
    }

    suspend fun setTimeout(timeout: AppLockTimeout) {
        settingsRepository.setAppLockTimeout(timeout)
    }

    private fun failureResult(now: Long): PinVerifyResult {
        val left = attempts.recordFailure(now)
        return if (left == 0) {
            PinVerifyResult.Wrong(remainingAttempts = 0, lockedMillis = AppLockRules.LOCKOUT_MILLIS)
        } else {
            PinVerifyResult.Wrong(remainingAttempts = left)
        }
    }
}
