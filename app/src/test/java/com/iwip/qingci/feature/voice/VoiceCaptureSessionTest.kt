package com.iwip.qingci.feature.voice

import com.iwip.qingci.core.voice.VoiceAvailability
import com.iwip.qingci.core.voice.VoiceEngine
import com.iwip.qingci.core.voice.VoiceFailure
import com.iwip.qingci.core.voice.VoiceListener
import com.iwip.qingci.core.voice.VoiceSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 按住说话会话控制器单测：引擎最终结果 / 失败回调必须送达到 ViewModel（曾因匿名 listener 内
 * 同名回调解析到自身 override，导致识别成功却不跳转、也不提示），并覆盖松手兜底与取消。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceCaptureSessionTest {

    private class FakeEngine : VoiceEngine {
        var listener: VoiceListener? = null
        var stopped = 0
        var cancelled = 0
        var failOnStart: VoiceFailure? = null

        override suspend fun availability(): VoiceAvailability = VoiceAvailability.Available

        override fun startSession(listener: VoiceListener): VoiceSession {
            failOnStart?.let {
                listener.onFailure(it)
                return object : VoiceSession {
                    override fun stop() = Unit
                    override fun cancel() = Unit
                }
            }
            this.listener = listener
            return object : VoiceSession {
                override fun stop() {
                    stopped++
                }

                override fun cancel() {
                    cancelled++
                }
            }
        }
    }

    @Test
    fun engineFinal_deliversTextAndResetsState() = runTest {
        val engine = FakeEngine()
        val results = mutableListOf<String>()
        val errors = mutableListOf<VoiceFailure>()
        val session = VoiceCaptureSession(
            scope = this,
            engine = engine,
            onResult = { results += it },
            onError = { errors += it },
        )

        assertTrue(session.start())
        assertTrue(session.state.value.listening)
        val listener = engine.listener!!

        listener.onPartial("买菜")
        assertEquals("买菜", session.state.value.partialText)

        session.stop()
        assertTrue(session.state.value.finishing)
        assertEquals(1, engine.stopped)

        listener.onFinal("买菜 5 元")
        advanceUntilIdle()

        assertEquals(listOf("买菜 5 元"), results)
        assertTrue(errors.isEmpty())
        assertFalse(session.isActive)
        assertEquals("", session.state.value.partialText)
    }

    @Test
    fun engineFailure_deliversFailureAndResetsState() = runTest {
        val engine = FakeEngine()
        val results = mutableListOf<String>()
        val errors = mutableListOf<VoiceFailure>()
        val session = VoiceCaptureSession(
            scope = this,
            engine = engine,
            onResult = { results += it },
            onError = { errors += it },
        )

        session.start()
        engine.listener!!.onFailure(VoiceFailure.NO_SPEECH)
        advanceUntilIdle()

        assertTrue(results.isEmpty())
        assertEquals(listOf(VoiceFailure.NO_SPEECH), errors)
        assertFalse(session.isActive)
    }

    @Test
    fun stopWithoutFinal_usesPartialAfterTimeout() = runTest {
        val engine = FakeEngine()
        val results = mutableListOf<String>()
        val errors = mutableListOf<VoiceFailure>()
        val session = VoiceCaptureSession(
            scope = this,
            engine = engine,
            onResult = { results += it },
            onError = { errors += it },
        )

        session.start()
        engine.listener!!.onPartial("打车去机场")
        session.stop()
        advanceTimeBy(VoiceCaptureSession.FINISH_TIMEOUT_MILLIS - 1)
        runCurrent()
        assertTrue(results.isEmpty())

        advanceTimeBy(2)
        advanceUntilIdle()
        assertEquals(listOf("打车去机场"), results)
        assertTrue(errors.isEmpty())
        assertFalse(session.isActive)
    }

    @Test
    fun stopWithoutAnyText_reportsNoSpeechAfterTimeout() = runTest {
        val engine = FakeEngine()
        val results = mutableListOf<String>()
        val errors = mutableListOf<VoiceFailure>()
        val session = VoiceCaptureSession(
            scope = this,
            engine = engine,
            onResult = { results += it },
            onError = { errors += it },
        )

        session.start()
        session.stop()
        advanceTimeBy(VoiceCaptureSession.FINISH_TIMEOUT_MILLIS + 1)
        advanceUntilIdle()

        assertTrue(results.isEmpty())
        assertEquals(listOf(VoiceFailure.NO_SPEECH), errors)
    }

    @Test
    fun cancel_releasesMicAndProducesNoCallback() = runTest {
        val engine = FakeEngine()
        val results = mutableListOf<String>()
        val errors = mutableListOf<VoiceFailure>()
        val session = VoiceCaptureSession(
            scope = this,
            engine = engine,
            onResult = { results += it },
            onError = { errors += it },
        )

        session.start()
        val listener = engine.listener!!
        session.cancel()
        assertEquals(1, engine.cancelled)
        listener.onFinal("迟到的结果")
        listener.onFailure(VoiceFailure.ENGINE_ERROR)
        advanceUntilIdle()

        assertTrue(results.isEmpty())
        assertTrue(errors.isEmpty())
        assertFalse(session.isActive)
    }

    @Test
    fun syncStartFailure_reportsFailureAndAllowsRestart() = runTest {
        val engine = FakeEngine().apply { failOnStart = VoiceFailure.BUSY }
        val results = mutableListOf<String>()
        val errors = mutableListOf<VoiceFailure>()
        val session = VoiceCaptureSession(
            scope = this,
            engine = engine,
            onResult = { results += it },
            onError = { errors += it },
        )

        // 引擎在 startSession 内同步回调 onFailure：会话应回到空闲并送达失败原因
        assertFalse(session.start())
        advanceUntilIdle()
        assertEquals(listOf(VoiceFailure.BUSY), errors)
        assertTrue(results.isEmpty())
        assertFalse(session.isActive)

        engine.failOnStart = null
        assertTrue(session.start())
        assertTrue(session.state.value.listening)
    }
}
