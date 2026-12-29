package com.iwip.qingci.domain.model

/**
 * 回收站保留策略（方案 6.10 / 5.5）：软删除流水保留 30 天供恢复，
 * 超过 30 天由启动清理与每日维护任务物理删除（`deleted_at < now - 30 天`，严格早于阈值）。
 * 纯 Kotlin，便于 JVM 单测。
 */
object RecycleBinPolicy {
    /** 回收站保留天数 */
    const val RETENTION_DAYS = 30
    const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
    const val RETENTION_MILLIS = RETENTION_DAYS * MILLIS_PER_DAY

    /** 物理清理阈值：`deleted_at` 严格早于该值即过期。 */
    fun expiryCutoff(now: Long): Long = now - RETENTION_MILLIS

    /** 是否已超过保留期（恰好满 30 天不算过期，早 1 毫秒算过期）。 */
    fun isExpired(deletedAt: Long, now: Long): Boolean = deletedAt < expiryCutoff(now)

    /** 剩余保留天数（向上取整，范围 0..30；0 表示已到期、等待清理）。 */
    fun remainingDays(deletedAt: Long, now: Long): Int {
        val left = deletedAt + RETENTION_MILLIS - now
        if (left <= 0L) return 0
        return ((left + MILLIS_PER_DAY - 1) / MILLIS_PER_DAY).toInt().coerceAtMost(RETENTION_DAYS)
    }
}
