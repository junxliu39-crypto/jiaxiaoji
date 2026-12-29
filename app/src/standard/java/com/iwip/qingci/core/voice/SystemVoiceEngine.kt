package com.iwip.qingci.core.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * 标准版语音引擎（方案 6.14.2）：只使用系统 **on-device** 识别器，绝不回退在线识别。
 * - 可用性：Android 13（API 33）及以上，系统存在 on-device 识别服务，且 `checkRecognitionSupport`
 *   返回已安装语言中包含中文；API 31–32 无法查询离线语言包，一律不可用（界面隐藏入口）；
 * - 会话：按住时 `startListening`，松手 `stopListening` 等待 onResults / onError；
 *   若系统先自行结束（静音断句）则直接产出最终结果并释放识别器；
 * - 不保存任何音频，不写文件；会话结束 / 取消即 `destroy()` 释放识别器与麦克风。
 */
@Singleton
class SystemVoiceEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : VoiceEngine {

    override suspend fun availability(): VoiceAvailability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return VoiceAvailability.Unavailable(VoiceUnavailableReason.SYSTEM_TOO_OLD)
        }
        return withContext(Dispatchers.Main.immediate) { checkAvailabilityApi33() }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun checkAvailabilityApi33(): VoiceAvailability {
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            return VoiceAvailability.Unavailable(VoiceUnavailableReason.ENGINE_NOT_INSTALLED)
        }
        val recognizer = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
            ?: return VoiceAvailability.Unavailable(VoiceUnavailableReason.ENGINE_NOT_INSTALLED)
        return try {
            suspendCancellableCoroutine { cont ->
                val callback = object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        if (!cont.isActive) return
                        val supportsChinese = support.installedOnDeviceLanguages.any { tag ->
                            VoiceCaptureRules.isChineseLanguageTag(tag)
                        }
                        cont.resume(
                            if (supportsChinese) {
                                VoiceAvailability.Available
                            } else {
                                VoiceAvailability.Unavailable(VoiceUnavailableReason.NO_OFFLINE_CHINESE)
                            },
                        )
                    }

                    override fun onError(error: Int) {
                        if (!cont.isActive) return
                        cont.resume(VoiceAvailability.Unavailable(VoiceUnavailableReason.NO_OFFLINE_CHINESE))
                    }
                }
                try {
                    recognizer.checkRecognitionSupport(
                        buildIntent(context),
                        ContextCompat.getMainExecutor(context),
                        callback,
                    )
                } catch (e: Exception) {
                    if (cont.isActive) {
                        cont.resume(VoiceAvailability.Unavailable(VoiceUnavailableReason.ENGINE_NOT_INSTALLED))
                    }
                }
            }
        } finally {
            runCatching { recognizer.destroy() }
        }
    }

    override fun startSession(listener: VoiceListener): VoiceSession {
        val session = Session(listener)
        session.begin()
        return session
    }

    /** 一次按住说话会话：所有状态变更都在主线程（Handler）串行执行。 */
    private inner class Session(private val listener: VoiceListener) : VoiceSession, RecognitionListener {
        private val handler = Handler(Looper.getMainLooper())
        private var recognizer: SpeechRecognizer? = null
        private var finished = false
        private var stopping = false
        private var lastPartial = ""

        fun begin() {
            handler.post { setup() }
        }

        private fun setup() {
            if (finished) return
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                deliverFailure(VoiceFailure.UNAVAILABLE)
                return
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                deliverFailure(VoiceFailure.PERMISSION)
                return
            }
            try {
                val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                recognizer = r
                r.setRecognitionListener(this)
                r.startListening(buildIntent(context))
            } catch (e: Exception) {
                deliverFailure(VoiceFailure.ENGINE_ERROR)
            }
        }

        override fun stop() {
            handler.post {
                if (finished || stopping) return@post
                stopping = true
                runCatching { recognizer?.stopListening() }
            }
        }

        override fun cancel() {
            handler.post {
                if (finished) return@post
                finished = true
                releaseRecognizer()
            }
        }

        // ---- RecognitionListener（主线程回调） ----

        override fun onReadyForSpeech(params: Bundle?) {
            if (!finished) listener.onReady()
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (!finished) listener.onLevel(VoiceCaptureRules.levelFromRmsDb(rmsdB))
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (finished) return
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty() && text != lastPartial) {
                lastPartial = text
                listener.onPartial(text)
            }
        }

        override fun onResults(results: Bundle?) {
            if (finished) return
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            deliverFinal(VoiceCaptureRules.resolveTranscript(text, lastPartial))
        }

        override fun onError(error: Int) {
            if (finished) return
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> deliverFailure(VoiceFailure.PERMISSION)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> deliverFailure(VoiceFailure.BUSY)
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    // 有中间结果时以中间结果收尾，避免设备上 on-device 识别器偶发 NO_MATCH 丢掉已识别内容
                    val fallback = VoiceCaptureRules.resolveTranscript("", lastPartial)
                    if (fallback.isNotEmpty()) deliverFinal(fallback) else deliverFailure(VoiceFailure.NO_SPEECH)
                }

                SpeechRecognizer.ERROR_CLIENT -> deliverFailure(VoiceFailure.ENGINE_ERROR)
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
                    ) {
                        deliverFailure(VoiceFailure.UNAVAILABLE)
                    } else {
                        deliverFailure(VoiceFailure.ENGINE_ERROR)
                    }
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        private fun deliverFinal(text: String) {
            if (finished) return
            finished = true
            releaseRecognizer()
            val trimmed = text.trim()
            if (trimmed.isEmpty()) {
                listener.onFailure(VoiceFailure.NO_SPEECH)
            } else {
                listener.onFinal(trimmed)
            }
        }

        private fun deliverFailure(failure: VoiceFailure) {
            if (finished) return
            finished = true
            releaseRecognizer()
            listener.onFailure(failure)
        }

        private fun releaseRecognizer() {
            val r = recognizer ?: return
            recognizer = null
            runCatching { r.setRecognitionListener(null) }
            runCatching { r.destroy() }
        }
    }

    private companion object {
        const val LANGUAGE_TAG = "zh-CN"

        fun buildIntent(context: Context): Intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE_TAG)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE_TAG)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                // 明确要求离线：只走 on-device 识别器，不回退在线
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
    }
}
