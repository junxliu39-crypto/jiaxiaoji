package com.iwip.qingci.core.voice

import com.iwip.qingci.domain.model.VoiceDraft

/**
 * 语音识别引擎抽象（方案 6.14.2）：
 * - `standard` 风味：系统 on-device 识别（[SystemVoiceEngine]，API 33+ 且已安装中文离线包才可用）；
 * - `voice` 风味：sherpa-onnx 中文流式小模型（[SherpaVoiceEngine]，随包模型，不依赖系统引擎）。
 *
 * 引擎只负责把语音转成文本（中间结果 + 最终结果）；文本到 [VoiceDraft] 的解析、确认卡片、
 * 入账与撤销都在引擎之外（见 `VoiceCommandParser` 与 `EditorViewModel`），两种引擎共用同一套链路。
 * 约定：除 [availability] 外，所有回调都在主线程触发；会话结束（final / failure / cancel）后必须释放麦克风。
 */
interface VoiceEngine {
    /** 当前设备 / 安装包是否支持离线中文语音识别；不可用时界面隐藏麦克风入口（不回退在线）。 */
    suspend fun availability(): VoiceAvailability

    /** 开始一次识别会话（按住说话）。同一时刻只应存在一个会话；重复调用由调用方保证不发生。 */
    fun startSession(listener: VoiceListener): VoiceSession
}

/** 一次识别会话：松手时调用 [stop] 等待最终结果，取消 / 离开页面时调用 [cancel] 立即释放。 */
interface VoiceSession {
    /** 松手：结束录音并尽快回调 [VoiceListener.onFinal] 或 [VoiceListener.onFailure]。 */
    fun stop()

    /** 取消：立即停止并释放麦克风与识别资源，不再回调任何结果。 */
    fun cancel()
}

/** 识别会话回调（主线程）。 */
interface VoiceListener {
    /** 录音已开始（引擎就绪），界面可更新提示。 */
    fun onReady()

    /** 实时转写中间结果（已去除首尾空白、非空才回调）。 */
    fun onPartial(text: String)

    /** 音量电平：0f（静音）~ 1f（很响），用于声波动效。 */
    fun onLevel(level: Float)

    /** 最终识别文本（非空，已去除首尾空白）。 */
    fun onFinal(text: String)

    /** 识别失败；原因见 [VoiceFailure]。 */
    fun onFailure(failure: VoiceFailure)
}

/** 离线识别是否可用。 */
sealed interface VoiceAvailability {
    data object Available : VoiceAvailability

    data class Unavailable(val reason: VoiceUnavailableReason) : VoiceAvailability
}

/** 离线识别不可用的原因（仅用于说明与排查，界面只统一隐藏入口）。 */
enum class VoiceUnavailableReason {
    /** 系统版本低于 Android 13，无法确认中文离线包（标准版隐藏入口） */
    SYSTEM_TOO_OLD,

    /** 设备没有可用的离线中文识别包（标准版隐藏入口） */
    NO_OFFLINE_CHINESE,

    /** 系统未提供 on-device 语音识别服务 */
    ENGINE_NOT_INSTALLED,

    /** 内置模型资源缺失（voice 风味） */
    MODEL_MISSING,

    /** 当前设备 ABI 不受支持（voice 风味仅 arm64-v8a） */
    ABI_UNSUPPORTED,
}

/** 一次识别会话的失败原因（映射到界面提示文案）。 */
enum class VoiceFailure {
    /** 未授予 RECORD_AUDIO 权限 */
    PERMISSION,

    /** 识别器被占用（另一个识别会话正在运行等） */
    BUSY,

    /** 没有听清 / 没有有效语音 */
    NO_SPEECH,

    /** 离线识别不可用（语言包被移除、原生库缺失等） */
    UNAVAILABLE,

    /** 引擎内部错误（含系统识别器客户端错误） */
    ENGINE_ERROR,
}
