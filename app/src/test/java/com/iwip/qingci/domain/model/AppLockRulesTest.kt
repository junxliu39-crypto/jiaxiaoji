package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 应用锁规则（方案 6.13）：超时枚举、PIN 校验、回前台重新锁定判定、失败计数与 30 秒锁定（纯 JVM）。 */
class AppLockRulesTest {

    @Test
    fun timeoutKeys_roundTripAndDefaultToOneMinute() {
        AppLockTimeout.entries.forEach { assertEquals(it, AppLockTimeout.fromKey(it.key)) }
        assertEquals(AppLockTimeout.ONE_MINUTE, AppLockTimeout.fromKey(null))
        assertEquals(AppLockTimeout.ONE_MINUTE, AppLockTimeout.fromKey("forever"))
        assertEquals(0L, AppLockTimeout.IMMEDIATE.millis)
        assertEquals(60_000L, AppLockTimeout.ONE_MINUTE.millis)
        assertEquals(300_000L, AppLockTimeout.FIVE_MINUTES.millis)
        assertEquals(3, AppLockTimeout.entries.map { it.key }.toSet().size)
    }

    @Test
    fun validPin_onlySixAsciiDigits() {
        assertTrue(AppLockRules.isValidPin("000000"))
        assertTrue(AppLockRules.isValidPin("135790"))
        assertFalse(AppLockRules.isValidPin(""))
        assertFalse(AppLockRules.isValidPin("12345"))
        assertFalse(AppLockRules.isValidPin("1234567"))
        assertFalse(AppLockRules.isValidPin("12345a"))
        assertFalse(AppLockRules.isValidPin("12 456"))
        assertFalse(AppLockRules.isValidPin("１２３４５６"))
        assertEquals(6, AppLockRules.PIN_LENGTH)
    }

    @Test
    fun immediateTimeout_locksOnAnyBackgroundDuration() {
        assertTrue(AppLockRules.shouldLockOnReturn(AppLockTimeout.IMMEDIATE, 0L))
        assertTrue(AppLockRules.shouldLockOnReturn(AppLockTimeout.IMMEDIATE, 1L))
        assertTrue(AppLockRules.shouldLockOnReturn(AppLockTimeout.IMMEDIATE, 86_400_000L))
    }

    @Test
    fun oneMinuteTimeout_locksOnlyAfterStrictlyMoreThanOneMinute() {
        assertFalse(AppLockRules.shouldLockOnReturn(AppLockTimeout.ONE_MINUTE, 0L))
        assertFalse(AppLockRules.shouldLockOnReturn(AppLockTimeout.ONE_MINUTE, 59_999L))
        assertFalse(AppLockRules.shouldLockOnReturn(AppLockTimeout.ONE_MINUTE, 60_000L))
        assertTrue(AppLockRules.shouldLockOnReturn(AppLockTimeout.ONE_MINUTE, 60_001L))
    }

    @Test
    fun fiveMinutesTimeout_locksOnlyAfterStrictlyMoreThanFiveMinutes() {
        assertFalse(AppLockRules.shouldLockOnReturn(AppLockTimeout.FIVE_MINUTES, 299_999L))
        assertFalse(AppLockRules.shouldLockOnReturn(AppLockTimeout.FIVE_MINUTES, 300_000L))
        assertTrue(AppLockRules.shouldLockOnReturn(AppLockTimeout.FIVE_MINUTES, 300_001L))
    }

    @Test
    fun tracker_countsDownRemainingAttempts() {
        val tracker = PinAttemptTracker()
        assertEquals(4, tracker.recordFailure(1_000L))
        assertEquals(3, tracker.recordFailure(1_000L))
        assertEquals(2, tracker.recordFailure(1_000L))
        assertEquals(1, tracker.recordFailure(1_000L))
        assertEquals(0L, tracker.remainingLockMillis(1_000L))
    }

    @Test
    fun tracker_fifthFailureLocksThirtySeconds() {
        val tracker = PinAttemptTracker()
        val now = 10_000L
        repeat(4) { tracker.recordFailure(now) }
        assertEquals(0, tracker.recordFailure(now))
        assertEquals(AppLockRules.LOCKOUT_MILLIS, 30_000L)
        assertEquals(AppLockRules.MAX_FAILED_ATTEMPTS, 5)
        assertEquals(30_000L, tracker.remainingLockMillis(now))
        assertEquals(1L, tracker.remainingLockMillis(now + 29_999L))
        assertEquals(0L, tracker.remainingLockMillis(now + 30_000L))
        assertEquals(0L, tracker.remainingLockMillis(now + 30_001L))
    }

    @Test
    fun tracker_afterLockoutExpiresFailureCountStartsOver() {
        val tracker = PinAttemptTracker()
        val now = 1_000L
        repeat(5) { tracker.recordFailure(now) }
        val after = now + 30_000L
        assertEquals(0L, tracker.remainingLockMillis(after))
        assertEquals(4, tracker.recordFailure(after))
        assertEquals(3, tracker.recordFailure(after))
    }

    @Test
    fun tracker_resetClearsLockAndFailures() {
        val tracker = PinAttemptTracker()
        repeat(3) { tracker.recordFailure(100L) }
        tracker.reset()
        assertEquals(4, tracker.recordFailure(100L))

        val locked = PinAttemptTracker()
        repeat(5) { locked.recordFailure(500L) }
        locked.reset()
        assertEquals(0L, locked.remainingLockMillis(500L))
        assertEquals(4, locked.recordFailure(500L))
    }

    @Test
    fun tracker_customPolicy() {
        val tracker = PinAttemptTracker(maxAttempts = 3, lockoutMillis = 1_000L)
        assertEquals(2, tracker.recordFailure(0L))
        assertEquals(1, tracker.recordFailure(0L))
        assertEquals(0, tracker.recordFailure(0L))
        assertEquals(1_000L, tracker.remainingLockMillis(0L))
        assertEquals(1L, tracker.remainingLockMillis(999L))
        assertEquals(0L, tracker.remainingLockMillis(1_000L))
    }
}
