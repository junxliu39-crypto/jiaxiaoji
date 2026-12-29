package com.iwip.qingci.core.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

/**
 * voice 风味语音引擎（方案 6.14.2）：sherpa-onnx 2.0.1 + 中文流式小模型（zipformer2 CTC int8），
 * 识别全程在应用进程内完成，不依赖系统语音服务、不联网。
 *
 * - 可用性：设备 ABI 为 arm64-v8a（AAR 只打包该 ABI 的 so）且 assets 下模型与 tokens 完整；
 * - 识别器进程内复用（首次创建需加载约 26MB 模型，后续按住说话不再重复加载）；
 * - 录音：AudioRecord 16kHz 单声道 PCM16、`VOICE_RECOGNITION` 音源，100ms 一帧喂给 OnlineStream；
 *   音频只在内存中流转，不写文件；
 * - 松手：`stream.inputFinished()` 后解码剩余帧并回调最终文本；取消：立即停止并不再回调。
 */
@Singleton
class SherpaVoiceEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : VoiceEngine {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionActive = AtomicBoolean(false)
    private val recognizerLock = Any()

    @Volatile
    private var recognizer: OnlineRecognizer? = null

    override suspend fun availability(): VoiceAvailability {
        if (!Build.SUPPORTED_ABIS.contains(SUPPORTED_ABI)) {
            return VoiceAvailability.Unavailable(VoiceUnavailableReason.ABI_UNSUPPORTED)
        }
        val files = runCatching { context.assets.list(ASSET_DIR)?.toSet() }.getOrNull().orEmpty()
        if (MODEL_FILE !in files || TOKENS_FILE !in files) {
            return VoiceAvailability.Unavailable(VoiceUnavailableReason.MODEL_MISSING)
        }
        return VoiceAvailability.Available
    }

    override fun startSession(listener: VoiceListener): VoiceSession {
        if (!Build.SUPPORTED_ABIS.contains(SUPPORTED_ABI)) {
            mainHandler.post { listener.onFailure(VoiceFailure.UNAVAILABLE) }
            return NoopSession
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            mainHandler.post { listener.onFailure(VoiceFailure.PERMISSION) }
            return NoopSession
        }
        if (!sessionActive.compareAndSet(false, true)) {
            mainHandler.post { listener.onFailure(VoiceFailure.BUSY) }
            return NoopSession
        }
        val session = Session(listener)
        session.start()
        return session
    }

    /** 懒加载并复用识别器：首次从 assets 载入模型，之后同一进程内复用。 */
    private fun ensureRecognizer(): OnlineRecognizer {
        recognizer?.let { return it }
        synchronized(recognizerLock) {
            recognizer?.let { return it }
            val config = OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = VoiceCaptureRules.SAMPLE_RATE, featureDim = FEATURE_DIM),
                modelConfig = OnlineModelConfig(
                    zipformer2Ctc = OnlineZipformer2CtcModelConfig(model = "$ASSET_DIR/$MODEL_FILE"),
                    tokens = "$ASSET_DIR/$TOKENS_FILE",
                    numThreads = NUM_THREADS,
                    debug = false,
                    provider = "cpu",
                ),
                enableEndpoint = false,
                decodingMethod = "greedy_search",
                maxActivePaths = MAX_ACTIVE_PATHS,
            )
            val created = OnlineRecognizer(assetManager = context.assets, config = config)
            recognizer = created
            return created
        }
    }

    /** 一次按住说话会话：工作线程独占 AudioRecord 与 OnlineStream，回调切回主线程。 */
    private inner class Session(private val listener: VoiceListener) : VoiceSession {
        @Volatile
        private var stopRequested = false

        @Volatile
        private var cancelled = false

        private var worker: Thread? = null

        fun start() {
            worker = Thread({ run() }, "qingci-voice-session").apply {
                isDaemon = true
                start()
            }
        }

        override fun stop() {
            stopRequested = true
        }

        override fun cancel() {
            cancelled = true
            stopRequested = true
        }

        private fun post(block: () -> Unit) {
            mainHandler.post { if (!cancelled) block() }
        }

        private fun run() {
            var audioRecord: AudioRecord? = null
            var stream: OnlineStream? = null
            try {
                val engine = ensureRecognizer()
                val minBuffer = AudioRecord.getMinBufferSize(
                    VoiceCaptureRules.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                if (minBuffer <= 0) {
                    post { listener.onFailure(VoiceFailure.ENGINE_ERROR) }
                    return
                }
                val bufferSize = maxOf(minBuffer, VoiceCaptureRules.FRAME_SAMPLES * BYTES_PER_SAMPLE * 4)
                @SuppressLint("MissingPermission")
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    VoiceCaptureRules.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
                audioRecord = recorder
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    post { listener.onFailure(VoiceFailure.ENGINE_ERROR) }
                    return
                }
                val activeStream = engine.createStream()
                stream = activeStream
                try {
                    recorder.startRecording()
                } catch (e: SecurityException) {
                    post { listener.onFailure(VoiceFailure.PERMISSION) }
                    return
                }
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    post { listener.onFailure(VoiceFailure.ENGINE_ERROR) }
                    return
                }
                post { listener.onReady() }

                val shortFrame = ShortArray(VoiceCaptureRules.FRAME_SAMPLES)
                val floatFrame = FloatArray(VoiceCaptureRules.FRAME_SAMPLES)
                var lastPartial = ""
                while (!stopRequested && !cancelled) {
                    val read = recorder.read(shortFrame, 0, shortFrame.size)
                    if (cancelled) return
                    if (read < 0) {
                        post { listener.onFailure(VoiceFailure.ENGINE_ERROR) }
                        return
                    }
                    if (read == 0) continue
                    var sumSquares = 0.0
                    for (i in 0 until read) {
                        val sample = shortFrame[i].toFloat()
                        floatFrame[i] = sample / 32768f
                        sumSquares += (sample * sample).toDouble()
                    }
                    val level = VoiceCaptureRules.levelFromPcm16(sqrt(sumSquares / read))
                    val frame = if (read == floatFrame.size) floatFrame else floatFrame.copyOf(read)
                    activeStream.acceptWaveform(frame, VoiceCaptureRules.SAMPLE_RATE)
                    while (engine.isReady(activeStream)) engine.decode(activeStream)
                    val text = engine.getResult(activeStream).text.trim()
                    if (text.isNotEmpty() && text != lastPartial) {
                        lastPartial = text
                        post { listener.onPartial(text) }
                    }
                    post { listener.onLevel(level) }
                }
                if (cancelled) return

                // 松手：通知流输入结束，把剩余帧解码完再取最终文本
                activeStream.inputFinished()
                while (engine.isReady(activeStream)) engine.decode(activeStream)
                val finalText = VoiceCaptureRules.resolveTranscript(engine.getResult(activeStream).text, lastPartial)
                if (cancelled) return
                val failure = if (finalText.isEmpty()) VoiceFailure.NO_SPEECH else null
                mainHandler.post {
                    if (cancelled) return@post
                    if (failure != null) listener.onFailure(failure) else listener.onFinal(finalText)
                }
            } catch (e: UnsatisfiedLinkError) {
                post { listener.onFailure(VoiceFailure.UNAVAILABLE) }
            } catch (e: Throwable) {
                post { listener.onFailure(VoiceFailure.ENGINE_ERROR) }
            } finally {
                runCatching { stream?.release() }
                runCatching {
                    audioRecord?.let { recorder ->
                        if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
                        recorder.release()
                    }
                }
                sessionActive.set(false)
            }
        }
    }

    private object NoopSession : VoiceSession {
        override fun stop() = Unit
        override fun cancel() = Unit
    }

    private companion object {
        const val SUPPORTED_ABI = "arm64-v8a"
        const val ASSET_DIR = "voice/zh"
        const val MODEL_FILE = "model.int8.onnx"
        const val TOKENS_FILE = "tokens.txt"
        const val FEATURE_DIM = 80
        const val NUM_THREADS = 2
        const val MAX_ACTIVE_PATHS = 4
        const val BYTES_PER_SAMPLE = 2
    }
}
