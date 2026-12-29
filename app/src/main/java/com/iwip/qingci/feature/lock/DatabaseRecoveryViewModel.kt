package com.iwip.qingci.feature.lock

import androidx.lifecycle.ViewModel
import com.iwip.qingci.core.AppExit
import com.iwip.qingci.domain.model.ClearAllDataResult
import com.iwip.qingci.domain.usecase.ClearAllDataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * 数据库恢复页 ViewModel（方案 6.13）：只提供「清空全部数据」逃生路径与退出应用。
 * 不注入任何数据库 DAO / Repository，避免加密库不可用时在创建 ViewModel 阶段触发数据库打开。
 */
@HiltViewModel
class DatabaseRecoveryViewModel @Inject constructor(
    private val clearAllDataUseCase: ClearAllDataUseCase,
    private val appExit: AppExit,
) : ViewModel() {

    suspend fun clearAllData(): ClearAllDataResult = clearAllDataUseCase()

    /** 退出并重新打开应用（清空后按全新安装进入首次引导）。 */
    fun exitApp() = appExit.exit()
}
