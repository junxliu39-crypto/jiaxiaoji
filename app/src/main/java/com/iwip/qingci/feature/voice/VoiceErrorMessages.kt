package com.iwip.qingci.feature.voice

import androidx.annotation.StringRes
import com.iwip.qingci.R
import com.iwip.qingci.core.voice.VoiceFailure
import com.iwip.qingci.domain.model.VoiceAmountIssue

/** 识别会话失败 → 界面提示文案（首页与记一笔页共用）。 */
@StringRes
fun voiceFailureMessageRes(failure: VoiceFailure): Int = when (failure) {
    VoiceFailure.PERMISSION -> R.string.voice_error_permission
    VoiceFailure.BUSY -> R.string.voice_error_busy
    VoiceFailure.NO_SPEECH -> R.string.voice_error_no_speech
    VoiceFailure.UNAVAILABLE -> R.string.voice_error_unavailable
    VoiceFailure.ENGINE_ERROR -> R.string.voice_error_engine
}

/** 解析金额异常 → 记一笔页预填提示文案（已保留其余字段、金额留空，由用户补充）。 */
@StringRes
fun voiceAmountIssueMessageRes(issue: VoiceAmountIssue?): Int = when (issue) {
    VoiceAmountIssue.MULTIPLE_AMOUNTS -> R.string.voice_parse_multiple_amounts
    VoiceAmountIssue.INVALID_AMOUNT -> R.string.voice_parse_invalid_amount
    VoiceAmountIssue.NO_AMOUNT, null -> R.string.voice_parse_missing_amount
}

/** 解析金额异常 → 首页按住说话提示文案（不跳转、不入账，留在首页重说或手动记账）。 */
@StringRes
fun voiceHomeIssueMessageRes(issue: VoiceAmountIssue?): Int = when (issue) {
    VoiceAmountIssue.MULTIPLE_AMOUNTS -> R.string.voice_home_multiple_amounts
    VoiceAmountIssue.INVALID_AMOUNT -> R.string.voice_home_invalid_amount
    VoiceAmountIssue.NO_AMOUNT, null -> R.string.voice_home_missing_amount
}
