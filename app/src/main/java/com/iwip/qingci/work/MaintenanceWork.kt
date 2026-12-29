package com.iwip.qingci.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.iwip.qingci.data.db.DatabaseUnavailableException
import com.iwip.qingci.data.security.DatabaseCrypto
import com.iwip.qingci.domain.model.DbCryptoMode
import com.iwip.qingci.domain.usecase.PurgeDeletedTxnsUseCase
import com.iwip.qingci.domain.usecase.RecurringGenerator
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** 供 WorkManager 任务从 Hilt 单例图取周期补记与回收站清理用例（避免引入 hilt-work 的 Application 改造）。 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MaintenanceWorkerEntryPoint {
    fun recurringGenerator(): RecurringGenerator
    fun purgeDeletedTxnsUseCase(): PurgeDeletedTxnsUseCase
    fun databaseCrypto(): DatabaseCrypto
}

/**
 * 每日维护任务（约 00:10 触发，`ExistingPeriodicWorkPolicy.KEEP`）：
 * 1. 周期补记（方案 6.9：追平到今天且幂等）；
 * 2. 回收站过期清理（方案 6.10：物理删除软删除超过 30 天的流水并删除收据文件）。
 * 启动时的补记 / 过期清理 / 孤儿收据清理仍是主路径；系统延迟执行不影响结果，重跑幂等。
 */
class DailyMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            MaintenanceWorkerEntryPoint::class.java,
        )
        // 数据库加密切换待收尾（等下次启动替换文件）时跳过本轮，避免写入即将被替换的旧库；
        // 加密库但密钥不可用（恢复页状态）时不触碰数据库，直接跳过
        val crypto = runCatching { entryPoint.databaseCrypto() }.getOrNull()
        if (crypto != null) {
            if (runCatching { crypto.isRekeyPending() }.getOrDefault(false)) return Result.success()
            val mode = runCatching { crypto.ensurePrepared() }.getOrNull()
            if (mode == DbCryptoMode.UNRECOVERABLE) return Result.success()
        }
        return runCatching {
            // 先补记周期流水，再清理过期回收站（顺序与启动维护一致）
            entryPoint.recurringGenerator().generate()
            entryPoint.purgeDeletedTxnsUseCase().purgeExpired()
        }.fold(
            onSuccess = { Result.success() },
            onFailure = { error ->
                // 加密库但密钥不可用：下次打开应用会进入恢复流程，后台任务直接跳过、不再重试
                if (error is DatabaseUnavailableException) Result.success() else Result.retry()
            },
        )
    }
}

/** 每日维护 WorkManager 调度（应用启动时调用一次；KEEP 策略保证不重复入队）。 */
object MaintenanceScheduler {
    const val UNIQUE_NAME = "daily_maintenance"
    const val RUN_HOUR = 0
    const val RUN_MINUTE = 10

    fun schedule(context: Context) {
        val delay = initialDelayMillis(ZonedDateTime.now())
        val request = PeriodicWorkRequestBuilder<DailyMaintenanceWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    /** 距下一次 00:10 的毫秒数（当前已过则顺延到次日）。 */
    fun initialDelayMillis(now: ZonedDateTime): Long {
        var next = now.withHour(RUN_HOUR).withMinute(RUN_MINUTE).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next).toMillis().coerceAtLeast(0L)
    }
}
