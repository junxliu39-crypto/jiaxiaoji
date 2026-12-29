package com.iwip.qingci.feature.voice

import com.iwip.qingci.core.voice.VoiceCaptureRules
import com.iwip.qingci.core.voice.VoiceEngine
import com.iwip.qingci.core.voice.VoiceFailure
import com.iwip.qingci.core.voice.VoiceListener
import com.iwip.qingci.core.voice.VoiceSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 按住说话界面状态（方案 6.14.1）：与表单 / 列表状态分开，音量 / 计时高频更新不驱动整页重组。
 * - [listening]：按住录音 / 识别中；[finishing]：已松手（或到 15 秒上限），等待引擎最终结果；
 * - [partialText]：实时转写；[level]：0f..1f 电平；[elapsedMillis]：已按住时长（上限 15 秒）。
 */
data class VoiceUiState(
    val listening: Boolean = false,
    val finishing: Boolean = false,
    val partialText: String = "",
    val level: Float = 0f,
    val elapsedMillis: Long = 0L,
)

/**
 * 按住说话会话控制器（首页「语音记账」与记一笔页「语音」共用，v2.25 统一为按住说话、松手结束）：
 * - [start]：按住启动一次识别会话；到 [VoiceCaptureRules.MAX_LISTEN_MILLIS] 自动结束；
 * - [stop]：松手停止录音并等待引擎最终结果；超时未回调时用已有中间结果收尾（没有则失败 NO_SPEECH）；
 * - [cancel]：取消（滑出 / 返回 / 离开页面），立即释放麦克风且不回调结果；
 * - [onResult] / [onError] 仅在会话仍有效时回调，回调前状态已复位。
 */
class VoiceCaptureSession(
    private val scope: CoroutineScope,
    private val engine: VoiceEngine,
    // 回调命名刻意与 VoiceListener.onFinal / onFailure 区分：否则在匿名 listener 内调用同名回调
    // 会解析到自己的 override，形成自递归（finish 后 token 失效直接 return），结果永远传不出去
    private val onResult: (String) -> Unit,
    private val onError: (VoiceFailure) -> Unit,
) {
    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var session: VoiceSession? = null
    private var token = 0L
    private var timerJob: Job? = null
    private var timeoutJob: Job? = null
    private var partial = ""

    val isActive: Boolean get() = _state.value.listening || _state.value.finishing

    /** 按住：启动一次会话；已在会话中或引擎同步启动失败时返回 false（失败原因走 [onError]）。 */
    fun start(): Boolean {
        if (session != null) return false
        val currentToken = ++token
        partial = ""
        _state.value = VoiceUiState(listening = true)
        val listener = object : VoiceListener {
            override fun onReady() = Unit

            override fun onPartial(text: String) {
                if (currentToken != token) return
                partial = text
                _state.update { it.copy(partialText = text) }
            }

            override fun onLevel(level: Float) {
                if (currentToken != token) return
                _state.update { it.copy(level = level) }
            }

            override fun onFinal(text: String) {
                if (currentToken != token) return
                finish()
                onResult(text)
            }

            override fun onFailure(failure: VoiceFailure) {
                if (currentToken != token) return
                finish()
                onError(failure)
            }
        }
        val started = try {
            engine.startSession(listener)
        } catch (e: Exception) {
            finish()
            onError(VoiceFailure.ENGINE_ERROR)
            return false
        }
        // 引擎在返回前已同步失败（已 finish 并使 token 失效）：取消该会话，不覆盖状态
        if (currentToken != token) {
            runCatching { started.cancel() }
            return false
        }
        session = started
        timerJob = scope.launch {
            var elapsed = 0L
            while (elapsed < VoiceCaptureRules.MAX_LISTEN_MILLIS) {
                delay(VoiceCaptureRules.TICK_MILLIS)
                if (currentToken != token) return@launch
                elapsed = (elapsed + VoiceCaptureRules.TICK_MILLIS)
                    .coerceAtMost(VoiceCaptureRules.MAX_LISTEN_MILLIS)
                _state.update { it.copy(elapsedMillis = elapsed) }
                if (elapsed >= VoiceCaptureRules.MAX_LISTEN_MILLIS) {
                    stop()
                    return@launch
                }
            }
        }
        return true
    }

    /** 松手：停止录音并等待引擎最终结果；超时未回调时用已有中间结果收尾（没有则失败 NO_SPEECH）。 */
    fun stop() {
        val active = session ?: return
        if (_state.value.finishing) return
        timerJob?.cancel()
        timerJob = null
        _state.update { it.copy(finishing = true, level = 0f) }
        active.stop()
        val currentToken = token
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(FINISH_TIMEOUT_MILLIS)
            if (currentToken != token || session == null) return@launch
            val fallback = partial
            finish()
            if (fallback.isNotBlank()) {
                onResult(fallback)
            } else {
                onError(VoiceFailure.NO_SPEECH)
            }
        }
    }

    /** 取消：立即释放麦克风，不产生任何结果。 */
    fun cancel() {
        val active = session ?: return
        runCatching { active.cancel() }
        finish()
    }

    /** ViewModel 销毁时释放会话。 */
    fun release() {
        cancel()
    }

    private fun finish() {
        token++
        timerJob?.cancel()
        timerJob = null
        timeoutJob?.cancel()
        timeoutJob = null
        session = null
        partial = ""
        _state.value = VoiceUiState()
    }

    companion object {
        /** 松手后等待引擎最终结果的兜底时长（毫秒）：超时用已有中间结果收尾或提示没听清 */
        const val FINISH_TIMEOUT_MILLIS = 3_500L
    }
}
