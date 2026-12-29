package com.iwip.qingci.core.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 按住说话纯规则（方案 6.14.1 / 6.14.2）：中文语言包判定、15 秒上限、电平映射、文本兜底与入口显示条件。 */
class VoiceCaptureRulesTest {

    @Test
    fun chineseLanguageTag_matchesBcp47ChineseVariantsOnly() {
        assertTrue(VoiceCaptureRules.isChineseLanguageTag("zh"))
        assertTrue(VoiceCaptureRules.isChineseLanguageTag("zh-CN"))
        assertTrue(VoiceCaptureRules.isChineseLanguageTag("zh_CN"))
        assertTrue(VoiceCaptureRules.isChineseLanguageTag(" ZH-Hans-CN "))

        assertFalse(VoiceCaptureRules.isChineseLanguageTag(null))
        assertFalse(VoiceCaptureRules.isChineseLanguageTag(""))
        assertFalse(VoiceCaptureRules.isChineseLanguageTag("   "))
        assertFalse(VoiceCaptureRules.isChineseLanguageTag("en-US"))
        assertFalse(VoiceCaptureRules.isChineseLanguageTag("zho"))
        assertFalse(VoiceCaptureRules.isChineseLanguageTag("zhx"))
        assertFalse(VoiceCaptureRules.isChineseLanguageTag("ja-JP"))
    }

    @Test
    fun remainingMillis_clampsToFifteenSecondsWindow() {
        assertEquals(15_000L, VoiceCaptureRules.remainingMillis(-500L))
        assertEquals(15_000L, VoiceCaptureRules.remainingMillis(0L))
        assertEquals(7_300L, VoiceCaptureRules.remainingMillis(7_700L))
        assertEquals(0L, VoiceCaptureRules.remainingMillis(15_000L))
        assertEquals(0L, VoiceCaptureRules.remainingMillis(20_000L))
    }

    @Test
    fun progress_isClampedToZeroOne() {
        assertEquals(0f, VoiceCaptureRules.progress(-100L), 0.0001f)
        assertEquals(0.5f, VoiceCaptureRules.progress(7_500L), 0.0001f)
        assertEquals(1f, VoiceCaptureRules.progress(15_000L), 0.0001f)
        assertEquals(1f, VoiceCaptureRules.progress(99_000L), 0.0001f)
    }

    @Test
    fun levelFromRmsDb_mapsSystemRangeToZeroOne() {
        assertEquals(0f, VoiceCaptureRules.levelFromRmsDb(-2f), 0.0001f)
        assertEquals(0f, VoiceCaptureRules.levelFromRmsDb(-30f), 0.0001f)
        assertEquals(0.5f, VoiceCaptureRules.levelFromRmsDb(4f), 0.0001f)
        assertEquals(1f, VoiceCaptureRules.levelFromRmsDb(10f), 0.0001f)
        assertEquals(1f, VoiceCaptureRules.levelFromRmsDb(50f), 0.0001f)
        assertEquals(0f, VoiceCaptureRules.levelFromRmsDb(Float.NaN), 0.0001f)
    }

    @Test
    fun levelFromPcm16_mapsDbfsRangeAndIgnoresSilence() {
        assertEquals(0f, VoiceCaptureRules.levelFromPcm16(0.0), 0.0001f)
        assertEquals(0f, VoiceCaptureRules.levelFromPcm16(1.0), 0.0001f)
        assertEquals(0f, VoiceCaptureRules.levelFromPcm16(-5.0), 0.0001f)
        // 约 -20dBFS → (60 - 20) / 60 ≈ 0.667
        assertEquals(0.6667f, VoiceCaptureRules.levelFromPcm16(3276.7), 0.002f)
        // -60dBFS 以下静音
        assertEquals(0f, VoiceCaptureRules.levelFromPcm16(20.0), 0.0001f)
        assertEquals(1f, VoiceCaptureRules.levelFromPcm16(Short.MAX_VALUE.toDouble()), 0.0001f)
    }

    @Test
    fun resolveTranscript_prefersFinalThenFallsBackToPartial() {
        assertEquals("买菜五块", VoiceCaptureRules.resolveTranscript("  买菜五块 ", "买菜"))
        assertEquals("买菜", VoiceCaptureRules.resolveTranscript("", " 买菜 "))
        assertEquals("买菜", VoiceCaptureRules.resolveTranscript("   ", "买菜"))
        assertEquals("", VoiceCaptureRules.resolveTranscript(null, null))
        assertEquals("", VoiceCaptureRules.resolveTranscript("  ", "   "))
    }

    @Test
    fun shouldShowEntry_requiresNonEditAndNotBusyRegardlessOfAvailability() {
        // v2.24：入口不再因离线语音不可用而隐藏（不可用时点击 / 按住会给原因说明）
        assertTrue(VoiceCaptureRules.shouldShowEntry(isEdit = false, busy = false))

        assertFalse(VoiceCaptureRules.shouldShowEntry(isEdit = true, busy = false))
        assertFalse(VoiceCaptureRules.shouldShowEntry(isEdit = false, busy = true))
        assertFalse(VoiceCaptureRules.shouldShowEntry(isEdit = true, busy = true))
    }

    @Test
    fun constants_matchDesign() {
        assertEquals(15_000L, VoiceCaptureRules.MAX_LISTEN_MILLIS)
        assertEquals(16_000, VoiceCaptureRules.SAMPLE_RATE)
        assertEquals(1_600, VoiceCaptureRules.FRAME_SAMPLES)
        assertEquals(100L, VoiceCaptureRules.TICK_MILLIS)
        // 16kHz 单声道 100ms 一帧 = 1600 采样
        assertEquals(VoiceCaptureRules.SAMPLE_RATE / 10, VoiceCaptureRules.FRAME_SAMPLES)
    }
}
