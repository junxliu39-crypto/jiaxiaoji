package com.iwip.qingci.core

import javax.inject.Inject
import javax.inject.Singleton

/**
 * 退出当前应用进程（方案 6.13）：数据库加密开关切换、加密态清空全部数据与恢复页清空后，
 * 都要等当前进程退出、下次启动时才能按新的数据库状态打开（替换文件 / 按新密钥打开 / 全新安装）。
 *
 * 实际退出动作由 [com.iwip.qingci.MainActivity] 在 `onCreate` 注册（结束任务并从最近任务移除 + 结束进程）；
 * 未注册时直接结束进程。
 */
@Singleton
class AppExit @Inject constructor() {

    @Volatile
    var action: (() -> Unit)? = null

    fun exit() {
        val current = action
        if (current != null) current() else Runtime.getRuntime().exit(0)
    }
}
