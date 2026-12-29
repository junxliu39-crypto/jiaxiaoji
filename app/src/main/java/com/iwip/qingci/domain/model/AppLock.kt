package com.iwip.qingci.domain.model

/** 应用锁自动锁定时机（方案 6.13）：从后台回到前台超过所选时长后需重新验证。 */
enum class AppLockTimeout(val key: String, val label: String, val millis: Long) {
    IMMEDIATE("immediate", "立即", 0L),
    ONE_MINUTE("1m", "1 分钟", 60_000L),
    FIVE_MINUTES("5m", "5 分钟", 300_000L),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): AppLockTimeout = key?.let(byKey::get) ?: ONE_MINUTE
    }
}

/**
 * 应用锁纯规则（方案 6.13，纯 JVM 便于单测）：
 * 6 位数字 PIN、连续输错 5 次锁定 30 秒（纯本地计时，杀进程后重新计时，仅防误触不防暴力破解）。
 */
object AppLockRules {
    const val PIN_LENGTH = 6
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_MILLIS = 30_000L

    /** 仅 6 位 0-9 数字（半角）视为合法 PIN。 */
    fun isValidPin(pin: String): Boolean = pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

    /**
     * 从后台回到前台是否需要重新验证：
     * 「立即」任何时长的后台都锁；其余情况下在后台停留严格超过设定时长才锁（恰好等于不锁）。
     * [backgroundMillis] 为后台停留时长（单调时钟差值，非负）。
     */
    fun shouldLockOnReturn(timeout: AppLockTimeout, backgroundMillis: Long): Boolean =
        timeout == AppLockTimeout.IMMEDIATE || backgroundMillis > timeout.millis
}

/**
 * PIN 失败计数与锁定（纯内存，杀进程后重新计时；仅防误触，不防暴力破解）。
 * 调用方使用同一单调时钟（Android 为 `SystemClock.elapsedRealtime()`）传入 `now`。
 */
class PinAttemptTracker(
    private val maxAttempts: Int = AppLockRules.MAX_FAILED_ATTEMPTS,
    private val lockoutMillis: Long = AppLockRules.LOCKOUT_MILLIS,
) {
    private var failedAttempts: Int = 0
    private var lockedUntil: Long = 0L

    /** 当前剩余锁定毫秒数（0 表示未锁定，可以尝试）。 */
    fun remainingLockMillis(now: Long): Long = (lockedUntil - now).coerceAtLeast(0L)

    /**
     * 记录一次失败：返回本次失败后剩余可尝试次数（`0` 表示本次触发锁定，锁定 [lockoutMillis] 毫秒）。
     * 第 [maxAttempts] 次失败时计数清零，锁定到期后重新从 0 累计。
     */
    fun recordFailure(now: Long): Int {
        failedAttempts += 1
        if (failedAttempts >= maxAttempts) {
            failedAttempts = 0
            lockedUntil = now + lockoutMillis
            return 0
        }
        return maxAttempts - failedAttempts
    }

    /** 验证成功 / 关闭应用锁 / 清空数据后重置计数与锁定。 */
    fun reset() {
        failedAttempts = 0
        lockedUntil = 0L
    }
}

/** PIN 校验结果（锁屏解锁与设置页关闭应用锁共用）。 */
sealed interface PinVerifyResult {
    data object Success : PinVerifyResult

    /**
     * PIN 错误：[remainingAttempts] 为剩余可尝试次数（1..4）；
     * 若本次恰好触发锁定则 [remainingAttempts] 为 0 且 [lockedMillis] 为锁定时长。
     */
    data class Wrong(val remainingAttempts: Int, val lockedMillis: Long = 0L) : PinVerifyResult

    /** 锁定中：还需等待 [remainingMillis] 毫秒才能重试。 */
    data class Locked(val remainingMillis: Long) : PinVerifyResult
}

/** 应用锁会话对外状态（AppLockManager 暴露给界面）。 */
data class AppLockState(
    /** 是否已读到首次设置：未读到前界面保持底色，避免冷启动瞬间闪现内容 */
    val loaded: Boolean = false,
    /** 应用锁是否生效（开关开启且已设置 PIN） */
    val enabled: Boolean = false,
    /** 当前是否需要验证才能查看内容 */
    val locked: Boolean = false,
    /** 生物识别解锁是否开启（设备支持时优先，失败回退 PIN） */
    val biometricEnabled: Boolean = false,
    /** 自动锁定时机 */
    val timeout: AppLockTimeout = AppLockTimeout.ONE_MINUTE,
)
