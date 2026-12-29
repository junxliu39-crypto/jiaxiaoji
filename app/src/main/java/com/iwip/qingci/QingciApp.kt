package com.iwip.qingci

import android.app.Application
import com.iwip.qingci.data.security.AppLockManager
import com.iwip.qingci.work.MaintenanceScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * 应用入口：初始化 Hilt、注册每日维护任务（WorkManager，约 00:10，KEEP：
 * 周期补记 + 回收站过期清理），并在进程启动时立即初始化 [AppLockManager]
 * （注册 `ProcessLifecycleOwner` 观察者与设置流收集，保证冷启动首帧前开始判定是否锁定）。
 * 首次启动的种子数据由首次引导完成时写入（见 OnboardingViewModel / DatabaseSeeder）；
 * 升级安装的默认种子由 AppViewModel 启动判定时补齐；
 * 进入首页前由 AppViewModel 执行一次启动维护（周期补记 → 过期回收站清理 → 孤儿收据清理）。
 */
@HiltAndroidApp
class QingciApp : Application() {

    @Inject
    lateinit var appLockManager: AppLockManager

    override fun onCreate() {
        super.onCreate()
        MaintenanceScheduler.schedule(this)
        // 触发 Hilt 字段注入后的首次访问：初始化应用锁会话观察（冷启动锁定 / 前后台计时）
        appLockManager
    }
}
