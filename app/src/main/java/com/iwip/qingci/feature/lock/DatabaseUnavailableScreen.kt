package com.iwip.qingci.feature.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.iwip.qingci.R
import com.iwip.qingci.core.designsystem.icon.QingciIcons
import com.iwip.qingci.data.security.DbCryptoFailure
import com.iwip.qingci.domain.model.ClearAllDataResult
import kotlinx.coroutines.launch

/**
 * 数据库恢复页（方案 6.13）：数据库已加密但本机密钥不可用（换机迁移 Keystore 不随迁 /
 * 系统密钥库被重置 / 数据库文件损坏）时的全屏兜底页，不依赖任何业务数据与 DataStore 设置。
 * - 说明无法通过 PIN / 生物识别 / 备份找回，应用内无法解密；
 * - 唯一操作是「清空全部数据」（输入「清空」二次确认）：删除加密库文件、收据与全部设置后退出进程，
 *   下次打开按全新安装进入首次引导；
 * - 拦截返回键，避免误触退出后被误认为数据仍在。
 */
@Composable
fun DatabaseUnavailableScreen(
    modifier: Modifier = Modifier,
    failure: DbCryptoFailure? = null,
    viewModel: DatabaseRecoveryViewModel = hiltViewModel(),
) {
    val scope = rememberCoroutineScope()
    var showConfirm by rememberSaveable { mutableStateOf(false) }
    var clearInput by rememberSaveable { mutableStateOf("") }
    var clearing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    BackHandler(enabled = true) { }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QingciIcons.of("shield"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.db_recovery_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.db_recovery_message),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.db_recovery_message_clear),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (failure != null) {
                // 诊断码：便于排查是哪一环失败（密钥缺失 / 密钥与文件不匹配 / 启动异常），不影响恢复路径
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(
                        when (failure) {
                            DbCryptoFailure.NO_KEY -> R.string.db_recovery_diag_no_key
                            DbCryptoFailure.KEY_MISMATCH -> R.string.db_recovery_diag_key_mismatch
                            DbCryptoFailure.STARTUP_ERROR -> R.string.db_recovery_diag_startup_error
                        },
                        failure.code,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                )
            }
            if (failed) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.db_recovery_clear_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(28.dp))
            TextButton(
                onClick = {
                    clearInput = ""
                    failed = false
                    showConfirm = true
                },
                enabled = !clearing,
            ) {
                Text(
                    text = stringResource(R.string.db_recovery_clear_button),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showConfirm) {
        val keyword = stringResource(R.string.app_lock_forgot_clear_keyword)
        val confirmed = clearInput.trim() == keyword
        AlertDialog(
            onDismissRequest = { if (!clearing) showConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            properties = DialogProperties(
                dismissOnBackPress = !clearing,
                dismissOnClickOutside = !clearing,
            ),
            title = {
                Text(
                    text = stringResource(R.string.db_recovery_clear_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.db_recovery_clear_message),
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
                            if (result == ClearAllDataResult.FAILED) {
                                clearing = false
                                showConfirm = false
                                failed = true
                            } else {
                                viewModel.exitApp()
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
                TextButton(onClick = { showConfirm = false }, enabled = !clearing) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}
