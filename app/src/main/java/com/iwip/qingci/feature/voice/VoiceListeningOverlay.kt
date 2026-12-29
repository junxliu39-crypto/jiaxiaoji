package com.iwip.qingci.feature.voice

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.designsystem.theme.semanticColors
import com.iwip.qingci.core.voice.VoiceCaptureRules
import kotlin.math.abs
import kotlin.math.sin

/**
 * 按住说话全屏遮罩（首页与记一笔页共用）：声波动效（随音量电平变化）+ 实时转写 + 15 秒进度；
 * 松手后切「正在识别…」并拦截点击，识别完成后由调用方关闭遮罩或跳转。
 *
 * 注意：聆听中遮罩**不注册 pointerInput**，否则会抢走按住 / 松手手势，导致松手无法结束录音。
 */
@Composable
fun VoiceListeningOverlay(
    voice: VoiceUiState,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val finishing = voice.finishing
    val animatedLevel by animateFloatAsState(
        targetValue = if (finishing) 0f else voice.level,
        animationSpec = tween(durationMillis = 120),
        label = "voiceLevel",
    )
    val progress = VoiceCaptureRules.progress(voice.elapsedMillis)
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f))
            .then(
                // 松手后已没有手势在手，拦截点击避免误触底下的首页 / 表单
                if (finishing) {
                    Modifier.pointerInput(Unit) { detectTapGestures { } }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QingciIcons.of("mic"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(
                    if (finishing) R.string.voice_finishing_title else R.string.voice_listening_title,
                ),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = voice.partialText.ifBlank { stringResource(R.string.voice_listening_placeholder) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (voice.partialText.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            VoiceWaveform(
                level = animatedLevel,
                active = !finishing,
                modifier = Modifier.fillMaxWidth().height(40.dp),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceAtLeast(0.02f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (progress >= 0.85f) {
                                MaterialTheme.semanticColors.warning
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        ),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.voice_listening_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (!finishing) {
                Spacer(Modifier.height(2.dp))
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.voice_listening_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 声波条：24 根竖条，高度由电平与相位决定；无声音时保持低矮静止。 */
@Composable
private fun VoiceWaveform(level: Float, active: Boolean, modifier: Modifier = Modifier) {
    val barColor = MaterialTheme.colorScheme.primary
    val idleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val transition = rememberInfiniteTransition(label = "voiceWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
        ),
        label = "voiceWavePhase",
    )
    Canvas(modifier = modifier) {
        val count = 24
        val step = size.width / count
        val barWidth = step * 0.42f
        val centerY = size.height / 2f
        for (i in 0 until count) {
            val t = i / (count - 1f)
            val shape = abs(sin((t * 2.2f + phase).toDouble())).toFloat() * 0.65f + 0.35f
            val amplitude = if (active) (0.12f + 0.88f * level * shape).coerceIn(0.1f, 1f) else 0.1f
            val barHeight = size.height * amplitude
            drawRoundRect(
                color = if (active && level > 0.02f) barColor else idleColor,
                topLeft = Offset(i * step + (step - barWidth) / 2f, centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}
