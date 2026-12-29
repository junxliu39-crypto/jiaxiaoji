package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 关于页诊断入口规则单测（连点解锁、完整性判定、体积格式化）。 */
class AboutRulesTest {

    @Test
    fun nextTap_unlocksOnlyOnSeventhConsecutiveTap() {
        var count = 0
        var unlocked = false
        var lastAt = 0L
        for (tap in 1..7) {
            val now = tap * 100L
            val (nextCount, nextUnlocked) = AboutRules.nextTap(count, lastAt, now)
            count = nextCount
            unlocked = nextUnlocked
            lastAt = now
            assertEquals(tap, count)
            assertEquals(tap == AboutRules.TAPS_TO_UNLOCK, unlocked)
        }
        assertTrue(unlocked)
    }

    @Test
    fun nextTap_resetsWhenIntervalExceedsWindow() {
        val (count1, unlocked1) = AboutRules.nextTap(0, 0L, 1_000L)
        assertEquals(1, count1)
        assertFalse(unlocked1)

        val (count2, unlocked2) = AboutRules.nextTap(6, 1_000L, 1_000L + AboutRules.TAP_WINDOW_MILLIS)
        assertEquals(7, count2)
        assertTrue(unlocked2) // 恰好等于窗口仍算连点

        val (count3, unlocked3) = AboutRules.nextTap(6, 1_000L, 1_001L + AboutRules.TAP_WINDOW_MILLIS)
        assertEquals(1, count3)
        assertFalse(unlocked3)

        val (count4, unlocked4) = AboutRules.nextTap(6, 5_000L, 4_999L)
        assertEquals(1, count4)
        assertFalse(unlocked4) // 系统时钟回拨重新计数
    }

    @Test
    fun isIntegrityOk_acceptsOnlyOk() {
        assertTrue(AboutRules.isIntegrityOk("ok"))
        assertTrue(AboutRules.isIntegrityOk(" OK "))
        assertFalse(AboutRules.isIntegrityOk("database disk image is malformed"))
        assertFalse(AboutRules.isIntegrityOk(""))
        assertFalse(AboutRules.isIntegrityOk(null))
    }

    @Test
    fun formatBytes_handlesUnitsAndBoundaries() {
        assertEquals("0 B", AboutRules.formatBytes(0L))
        assertEquals("0 B", AboutRules.formatBytes(-1L))
        assertEquals("1 B", AboutRules.formatBytes(1L))
        assertEquals("1023 B", AboutRules.formatBytes(1023L))
        assertEquals("1 KB", AboutRules.formatBytes(1024L))
        assertEquals("1.5 KB", AboutRules.formatBytes(1536L))
        assertEquals("1 MB", AboutRules.formatBytes(1024L * 1024L))
        assertEquals("2.5 MB", AboutRules.formatBytes(1024L * 1024L * 5L / 2L))
        assertEquals("1 GB", AboutRules.formatBytes(1024L * 1024L * 1024L))
        assertEquals("1 TB", AboutRules.formatBytes(1024L * 1024L * 1024L * 1024L))
    }

    @Test
    fun sizeReport_totalSumsAllParts() {
        val report = DbSizeReport(
            dbBytes = 100L,
            sidecarBytes = 20L,
            tempBytes = 5L,
            receiptsBytes = 75L,
            receiptFiles = 2,
            txnCount = 3,
        )
        assertEquals(200L, report.totalBytes)
    }
}
