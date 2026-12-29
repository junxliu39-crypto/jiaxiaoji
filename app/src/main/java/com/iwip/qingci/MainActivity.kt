package com.iwip.qingci

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iwip.qingci.core.AppExit
import com.iwip.qingci.core.designsystem.theme.QingciTheme
import com.iwip.qingci.data.security.AppLockManager
import com.iwip.qingci.data.security.DatabaseCrypto
import com.iwip.qingci.domain.model.DbCryptoMode
import com.iwip.qingci.feature.lock.AppLockScreen
import com.iwip.qingci.feature.lock.DatabaseUnavailableScreen
import com.iwip.qingci.feature.settings.AppUiState
import com.iwip.qingci.feature.settings.AppViewModel
import com.iwip.qingci.navigation.AppNavHost
import dagger.hilt.android.AndroidEntryPoint
import kotlin.system.exitProcess
import javax.inject.Inject

/**
 * 单 Activity 架构：承载 NavHost。启动时按数据库状态分三种情况：
 * - 数据库已加密但密钥不可用（[DbCryptoMode.UNRECOVERABLE]）：只显示全屏 [DatabaseUnavailableScreen]，
 *   不组合任何业务页面，也不访问数据库（方案 6.13）；
 * - 应用锁门禁：已开启且处于锁定状态时只显示全屏 [AppLockScreen]，不组合任何业务页面
 *   （不渲染明细 / 金额，不响应触摸、键盘与无障碍操作，避免从锁屏绕过）；解锁后进入起始页（明细或首次引导）；
 * - 其余情况进入 [AppNavHost]。
 *
 * 截图保护（方案 6.13）：开启时对窗口设置 `FLAG_SECURE`（禁止截屏 / 录屏，最近任务预览为空白），
 * Android 13+ 同时调用 `setRecentsScreenshotEnabled(false)` 显式隐藏最近任务截图；关闭后恢复。
 * 继承 `FragmentActivity` 以支持 `BiometricPrompt`。
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val viewModel: AppViewModel by viewModels()

    @Inject
    lateinit var appLockManager: AppLockManager

    @Inject
    lateinit var databaseCrypto: DatabaseCrypto

    @Inject
    lateinit var appExit: AppExit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 数据库加密开关切换 / 加密态清空数据 / 恢复页清空后统一经 AppExit 退出进程：
        // 结束任务并从最近任务移除，再结束进程，保证下次启动重新读取数据库状态
        appExit.action = {
            finishAndRemoveTask()
            exitProcess(0)
        }
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val lockState by appLockManager.state.collectAsStateWithLifecycle()
            val dbMode by databaseCrypto.mode.collectAsStateWithLifecycle()
            val dbFailure by databaseCrypto.failure.collectAsStateWithLifecycle()
            val settings = (state as? AppUiState.Ready)?.settings

            val secure = settings?.screenshotProtection == true
            LaunchedEffect(secure) { applyScreenProtection(secure) }

            when {
                // 加密库不可恢复：只展示恢复页（说明 + 清空全部数据），不依赖 DataStore 设置与应用锁
                dbMode == DbCryptoMode.UNRECOVERABLE -> QingciTheme {
                    DatabaseUnavailableScreen(failure = dbFailure)
                }

                // 数据库状态判定中 / 读取 DataStore 的极短过渡：仅铺主题底色，避免引导页 / 首页 / 锁屏闪烁
                dbMode == null || settings == null || !lockState.loaded -> QingciTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                }

                else -> QingciTheme(
                    skin = settings.skin,
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColor,
                ) {
                    val locked = lockState.enabled && lockState.locked
                    if (locked) {
                        AppLockScreen(onDataCleared = { recreate() })
                    } else {
                        AppNavHost(
                            onboardingDone = settings.onboardingDone,
                            // 清空全部数据（含锁屏「忘记 PIN」逃生）后已重置 DataStore，重建 Activity 回到首次引导
                            onDataCleared = { recreate() },
                        )
                    }
                }
            }
        }
    }

    /** 截图保护：`FLAG_SECURE` 禁止截屏 / 录屏且最近任务预览为空白；Android 13+ 同时关闭最近任务截图。 */
    private fun applyScreenProtection(enabled: Boolean) {
        if (enabled) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!enabled)
        }
    }
}
