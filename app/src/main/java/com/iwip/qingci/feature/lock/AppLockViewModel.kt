package com.iwip.qingci.feature.lock

import androidx.lifecycle.ViewModel
import com.iwip.qingci.core.AppExit
import com.iwip.qingci.data.security.AppLockManager
import com.iwip.qingci.domain.model.AppLockState
import com.iwip.qingci.domain.model.ClearAllDataResult
import com.iwip.qingci.domain.model.PinVerifyResult
import com.iwip.qingci.domain.usecase.ClearAllDataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * 锁屏页 ViewModel（方案 6.13）：只读应用锁会话状态，转交 PIN 校验、生物识别解锁成功后的解锁
 * 与「忘记 PIN → 清空全部数据」逃生路径（明文库清空成功后由界面重建 Activity 回到首次引导；
 * 加密库无法写明文清表，清空即删除数据库文件并退出进程，下次打开按全新安装进入引导）。
 */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val appLockManager: AppLockManager,
    private val clearAllDataUseCase: ClearAllDataUseCase,
    private val appExit: AppExit,
) : ViewModel() {

    val state: StateFlow<AppLockState> = appLockManager.state

    suspend fun verifyPin(pin: String): PinVerifyResult = appLockManager.verifyPin(pin)

    /** 当前剩余锁定毫秒数（0 表示可以输入 PIN）。 */
    fun lockRemainingMillis(): Long = appLockManager.lockRemainingMillis()

    /** 生物识别成功后的解锁。 */
    fun unlock() = appLockManager.unlock()

    /** 忘记 PIN 的逃生路径：清空全部数据并重置全部设置（含应用锁）。 */
    suspend fun clearAllData(): ClearAllDataResult = clearAllDataUseCase()

    /** 退出并重新打开应用（加密库清空后数据库文件已删除，需按全新安装重新开始）。 */
    fun exitApp() = appExit.exit()
}
