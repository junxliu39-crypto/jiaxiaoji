package com.iwip.qingci.feature.lock

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.core.security.Biometrics
import com.iwip.qingci.domain.model.AppLockRules
import com.iwip.qingci.domain.model.ClearAllDataResult
import com.iwip.qingci.domain.model.PinVerifyResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 应用锁锁屏（方案 6.13）：全屏不透明覆盖层，6 位圆点 + 自绘数字键盘（不经过系统输入法）。
 * - 连续输错 5 次锁定 30 秒，显示倒计时并禁用键盘（纯内存计时，杀进程后重新计时）；
 * - 开启生物识别且设备可用时进入锁屏自动尝试一次，失败 / 取消回退 PIN，可再次点按发起；
 * - 「忘记 PIN？」说明无法找回，提供「清空全部数据」逃生入口（输入「清空」二次确认），不做后门；
 * - 拦截返回键，避免锁屏时下层页面被返回或退出应用。
 */
@Composable
fun AppLockScreen(
    onDataCleared: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AppLockViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var verifying by remember { mutableStateOf(false) }
    var lockRemainingMs by remember { mutableLongStateOf(0L) }
    var showForgot by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var clearInput by rememberSaveable { mutableStateOf("") }
    var clearing by rememberSaveable { mutableStateOf(false) }
    var biometricAttempted by rememberSaveable { mutableStateOf(false) }

    // 锁屏时拦截返回键：不让下层 NavHost 被 pop，也不退出应用
    BackHandler(enabled = true) { }

    // 刷新锁定倒计时（锁定到期后自动恢复键盘可用）
    LaunchedEffect(Unit) {
        while (true) {
            lockRemainingMs = viewModel.lockRemainingMillis()
            delay(200L)
        }
    }
    val lockedOut = lockRemainingMs > 0L

    val biometricReady = state.biometricEnabled && remember { Biometrics.isAvailable(context) }

    fun launchBiometric() {
        val activity = context.findFragmentActivity() ?: return
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.unlock()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = Unit

                override fun onAuthenticationFailed() = Unit
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(resources.getString(R.string.app_lock_biometric_title))
                .setSubtitle(resources.getString(R.string.app_lock_biometric_subtitle))
                .setNegativeButtonText(resources.getString(R.string.app_lock_biometric_use_pin))
                .setAllowedAuthenticators(Biometrics.authenticators)
                .setConfirmationRequired(false)
                .build(),
        )
    }

    // 进入锁屏（或旋转重建后）自动尝试一次生物识别；失败 / 取消后留在 PIN 键盘，可再次点按
    LaunchedEffect(biometricReady) {
        if (biometricReady && !biometricAttempted && !lockedOut) {
            biometricAttempted = true
            launchBiometric()
        }
    }

    fun submit(value: String) {
        if (verifying) return
        verifying = true
        scope.launch {
            when (val result = viewModel.verifyPin(value)) {
                PinVerifyResult.Success -> {
                    pin = ""
                    message = null
                }

                is PinVerifyResult.Wrong -> {
                    pin = ""
                    message = if (result.remainingAttempts > 0) {
                        resources.getString(R.string.app_lock_pin_wrong, result.remainingAttempts)
                    } else {
                        resources.getString(
                            R.string.app_lock_pin_locked,
                            ceilSeconds(result.lockedMillis),
                        )
                    }
                }

                is PinVerifyResult.Locked -> {
                    pin = ""
                    message = null
                    lockRemainingMs = result.remainingMillis
                }
            }
            verifying = false
        }
    }

    fun onDigit(digit: Char) {
        if (verifying || lockedOut || pin.length >= AppLockRules.PIN_LENGTH) return
        val next = pin + digit
        pin = next
        message = null
        if (next.length == AppLockRules.PIN_LENGTH) submit(next)
    }

    fun onDelete() {
        if (verifying || lockedOut || pin.isEmpty()) return
        pin = pin.dropLast(1)
        message = null
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QingciIcons.of("lock"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (lockedOut) {
                    stringResource(R.string.app_lock_pin_locked, ceilSeconds(lockRemainingMs))
                } else {
                    stringResource(R.string.app_lock_prompt)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (lockedOut) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            PinDots(filled = pin.length)
            Spacer(Modifier.height(10.dp))
            // 固定高度提示区，避免错误文案出现时键盘跳动
            Box(
                modifier = Modifier.height(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                val hint = message
                if (hint != null && !lockedOut) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            PinKeypad(
                enabled = !verifying && !lockedOut,
                onDigit = ::onDigit,
                onDelete = ::onDelete,
                modifier = Modifier.width(288.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (biometricReady) {
                    TextButton(onClick = { if (!lockedOut) launchBiometric() }, enabled = !lockedOut) {
                        Icon(
                            imageVector = QingciIcons.of("shield"),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.app_lock_biometric_button),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                TextButton(onClick = { showForgot = true }) {
                    Text(
                        text = stringResource(R.string.app_lock_forgot),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.weight(0.6f))
        }
    }

    if (showForgot) {
        AlertDialog(
            onDismissRequest = { showForgot = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.app_lock_forgot_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.app_lock_forgot_message),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showForgot = false
                        clearInput = ""
                        showClearConfirm = true
                    },
                ) {
                    Text(
                        text = stringResource(R.string.app_lock_forgot_continue),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgot = false }) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    if (showClearConfirm) {
        val keyword = stringResource(R.string.app_lock_forgot_clear_keyword)
        val confirmed = clearInput.trim() == keyword
        AlertDialog(
            onDismissRequest = { if (!clearing) showClearConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.app_lock_forgot_clear_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.app_lock_forgot_clear_message),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = clearInput,
                        onValueChange = { clearInput = it },
                        enabled = !clearing,
                        singleLine = true,
                        label = { Text(stringResource(R.string.app_lock_forgot_clear_input_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearing = true
                        scope.launch {
                            val result = runCatching { viewModel.clearAllData() }
                                .getOrDefault(ClearAllDataResult.FAILED)
                            clearing = false
                            when (result) {
                                // 明文库：已清空并重置设置，重建 Activity 回到首次引导
                                ClearAllDataResult.CLEARED -> {
                                    showClearConfirm = false
                                    onDataCleared()
                                }
                                // 加密库：库文件已删除、设置已重置，退出进程后按全新安装重新开始
                                ClearAllDataResult.CLEARED_NEED_RESTART -> {
                                    showClearConfirm = false
                                    viewModel.exitApp()
                                }
                                ClearAllDataResult.FAILED -> {
                                    showClearConfirm = false
                                    message = resources.getString(R.string.app_lock_forgot_clear_failed)
                                }
                            }
                        }
                    },
                    enabled = confirmed && !clearing,
                ) {
                    Text(
                        text = if (clearing) {
                            stringResource(R.string.app_lock_clearing)
                        } else {
                            stringResource(R.string.app_lock_forgot_clear_confirm)
                        },
                        color = if (confirmed && !clearing) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }, enabled = !clearing) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

/** 6 位 PIN 输入圆点：已输入位为实心主题色，未输入位为描边空心。 */
@Composable
private fun PinDots(filled: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(AppLockRules.PIN_LENGTH) { index ->
            val active = index < filled
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    ),
            )
        }
    }
}

/**
 * 自绘数字键盘：3×4（1–9、空白、0、退格），不使用系统输入法。
 * [enabled] 为 false（校验中 / 锁定中）时降低透明度并忽略点击。
 */
@Composable
private fun PinKeypad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = listOf("123", "456", "789", " 0D")
    Column(
        modifier = modifier.alpha(if (enabled) 1f else 0.45f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                row.forEach { ch ->
                    when (ch) {
                        ' ' -> Spacer(Modifier.weight(1f))
                        'D' -> Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = enabled, onClick = onDelete),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = QingciIcons.of("backspace"),
                                contentDescription = stringResource(R.string.app_lock_digit_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        else -> Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                .clickable(enabled = enabled) { onDigit(ch) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = ch.toString(),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 毫秒向上取整为秒（至少 1 秒），用于倒计时显示。 */
internal fun ceilSeconds(millis: Long): Int = ((millis + 999L) / 1000L).toInt().coerceAtLeast(1)

/** 沿 ContextWrapper 向上查找宿主 FragmentActivity（BiometricPrompt 需要 FragmentActivity）。 */
private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return current as? FragmentActivity
}
