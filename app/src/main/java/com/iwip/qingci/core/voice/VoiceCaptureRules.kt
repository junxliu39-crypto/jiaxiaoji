package com.iwip.qingci.core.voice

import kotlin.math.log10

/**
 * 按住说话相关纯规则（方案 6.14.1 / 6.14.2，纯 JVM，无 Android 依赖，便于单测）：
 * 时长上限、中文语言标签判定、电平归一化、最终文本兜底、麦克风入口显示条件。
 */
object VoiceCaptureRules {
    /** 单次按住说话最长时长（毫秒）：到时自动结束，与方案 6.14.1 一致。 */
    const val MAX_LISTEN_MILLIS = 15_000L

    /** 录音采样率：sherpa-onnx 中文小模型与系统识别均按 16kHz 单声道处理。 */
    const val SAMPLE_RATE = 16_000

    /** 每帧采样点数（16kHz × 100ms）。 */
    const val FRAME_SAMPLES = 1_600

    /** 电平更新节拍（毫秒）：ViewModel 计时与界面进度刷新共用。 */
    const val TICK_MILLIS = 100L

    /**
     * 判断系统返回的语言标签是否为中文：`zh`、`zh-CN`、`zh_CN`、`zh-Hans-CN` 等。
     * 不匹配 `zho` 等非 BCP-47 前缀与 `zhx` 之类的其他标签。
     */
    fun isChineseLanguageTag(tag: String?): Boolean {
        val t = tag?.trim()?.lowercase().orEmpty()
        if (t.isEmpty()) return false
        return t == "zh" || t.startsWith("zh-") || t.startsWith("zh_")
    }

    /** 剩余可按住时间（毫秒）：0..[MAX_LISTEN_MILLIS]。 */
    fun remainingMillis(elapsedMillis: Long): Long =
        (MAX_LISTEN_MILLIS - elapsedMillis).coerceIn(0L, MAX_LISTEN_MILLIS)

    /** 已按住时长占比：0f..1f（用于进度条）。 */
    fun progress(elapsedMillis: Long): Float =
        (elapsedMillis.toFloat() / MAX_LISTEN_MILLIS).coerceIn(0f, 1f)

    /** 系统 `onRmsChanged`（约 -2dB..10dB）→ 0f..1f 电平。 */
    fun levelFromRmsDb(rmsDb: Float): Float {
        if (rmsDb.isNaN()) return 0f
        return ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
    }

    /**
     * PCM16 一帧的 RMS（0..32767）→ 0f..1f 电平：按 dBFS 映射，-60dBFS 及以下为 0，0dBFS 为 1。
     */
    fun levelFromPcm16(rms: Double): Float {
        if (rms.isNaN() || rms <= 1.0) return 0f
        val db = 20.0 * log10((rms / Short.MAX_VALUE).coerceIn(0.0, 1.0))
        return ((db + 60.0) / 60.0).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * 最终文本兜底：优先采用去掉首尾空白的最终结果；最终结果为空时退回最后一次中间结果；都为空返回空串。
     */
    fun resolveTranscript(finalText: String?, partialText: String?): String {
        val final = finalText?.trim().orEmpty()
        if (final.isNotEmpty()) return final
        return partialText?.trim().orEmpty()
    }

    /**
     * 记一笔页 / 首页是否展示语音入口（方案 6.14.2，v2.24 调整）：
     * 不是编辑已有流水（语音只用于新增）、且当前不处于保存 / 导入 / 加载等忙碌态。
     * 入口不再因设备不支持离线语音而隐藏：点击 / 按住后由界面提示不可用原因，保证功能可发现且绝不回退在线识别。
     */
    fun shouldShowEntry(isEdit: Boolean, busy: Boolean): Boolean =
        !isEdit && !busy
}
