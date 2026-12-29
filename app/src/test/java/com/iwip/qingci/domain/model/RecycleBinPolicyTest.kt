package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 回收站保留策略（方案 6.10）：30 天到期阈值与剩余天数展示。 */
class RecycleBinPolicyTest {

    private val now = 1_800_000_000_000L
    private val day = RecycleBinPolicy.MILLIS_PER_DAY

    @Test
    fun expiryBoundary_isStrictlyOlderThan30Days() {
        val cutoff = RecycleBinPolicy.expiryCutoff(now)
        assertEquals(now - 30 * day, cutoff)

        // 恰好满 30 天仍保留，早 1 毫秒即过期
        assertFalse(RecycleBinPolicy.isExpired(cutoff, now))
        assertTrue(RecycleBinPolicy.isExpired(cutoff - 1, now))
        assertFalse(RecycleBinPolicy.isExpired(now, now))
        assertTrue(RecycleBinPolicy.isExpired(now - 31 * day, now))
    }

    @Test
    fun remainingDays_roundsUpAndClampsToRetentionWindow() {
        assertEquals(30, RecycleBinPolicy.remainingDays(now, now))
        assertEquals(30, RecycleBinPolicy.remainingDays(now - day + 1, now))
        assertEquals(29, RecycleBinPolicy.remainingDays(now - day, now))
        assertEquals(2, RecycleBinPolicy.remainingDays(now - 28 * day, now))
        assertEquals(1, RecycleBinPolicy.remainingDays(now - 29 * day, now))
        assertEquals(1, RecycleBinPolicy.remainingDays(now - 30 * day + 1, now))
        // 已到期（等待清理）不再显示负数
        assertEquals(0, RecycleBinPolicy.remainingDays(now - 30 * day, now))
        assertEquals(0, RecycleBinPolicy.remainingDays(now - 45 * day, now))
    }
}
