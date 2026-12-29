package com.iwip.qingci.domain.model

import kotlin.math.round

/**
 * 关于页诊断入口规则（方案 6.16 / 9.3）：
 * - 连点版本号 [TAPS_TO_UNLOCK] 次解锁「数据库诊断」入口，两次点击间隔超过 [TAP_WINDOW_MILLIS] 重新计数；
 * - 诊断内容只在本机展示，不导出、不进备份，也不包含任何账目明细。
 */
object AboutRules {
    const val TAPS_TO_UNLOCK = 7
    const val TAP_WINDOW_MILLIS = 2_000L

    /**
     * 计算本次点击后的连点计数与是否解锁。
     * 首次点击、上次点击超过窗口、或系统时钟回拨（负间隔）均从 1 重新计数；
     * 解锁后继续点击保持已解锁状态，不重置计数。
     */
    fun nextTap(previousCount: Int, previousAtMillis: Long, nowMillis: Long): Pair<Int, Boolean> {
        val elapsed = nowMillis - previousAtMillis
        val count = if (previousCount > 0 && elapsed in 0..TAP_WINDOW_MILLIS) {
            previousCount + 1
        } else {
            1
        }
        return count to (count >= TAPS_TO_UNLOCK)
    }

    /** `PRAGMA integrity_check` 返回单行 `ok` 才算通过；其余任何文本视为异常。 */
    fun isIntegrityOk(result: String?): Boolean =
        result?.trim()?.equals("ok", ignoreCase = true) == true

    /** 字节数格式化为 B / KB / MB / GB（1024 进制，除 B 外保留 1 位小数，负数按 0）。 */
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val value = bytes.toDouble()
        if (value < 1024.0) return "${bytes} B"
        val units = listOf("KB", "MB", "GB", "TB")
        var scaled = value / 1024.0
        var index = 0
        while (scaled >= 1024.0 && index < units.lastIndex) {
            scaled /= 1024.0
            index++
        }
        val rounded = round(scaled * 10.0) / 10.0
        val formatted = if (rounded >= 1024.0 || rounded % 1.0 == 0.0) {
            rounded.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.1f", rounded)
        }
        return "$formatted ${units[index]}"
    }
}

/** 数据库完整性检查结果（不携带任何账目内容）。 */
sealed interface IntegrityOutcome {
    data object Ok : IntegrityOutcome

    /** SQLite 返回的具体错误描述（如 `database disk image is malformed`）。 */
    data class Problem(val detail: String) : IntegrityOutcome

    /** 检查本身执行失败（数据库不可用 / 异常）。 */
    data class Failed(val detail: String) : IntegrityOutcome
}

/** 数据库与收据占用的体积统计（方案 9.3）。 */
data class DbSizeReport(
    val dbBytes: Long = 0L,
    val sidecarBytes: Long = 0L,
    val tempBytes: Long = 0L,
    val receiptsBytes: Long = 0L,
    val receiptFiles: Int = 0,
    val txnCount: Int = 0,
) {
    val totalBytes: Long
        get() = dbBytes + sidecarBytes + tempBytes + receiptsBytes
}
