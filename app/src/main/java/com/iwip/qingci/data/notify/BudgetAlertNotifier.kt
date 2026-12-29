package com.iwip.qingci.data.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.iwip.qingci.MainActivity
import com.iwip.qingci.R
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.dao.BudgetDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.BudgetAlert
import com.iwip.qingci.domain.model.BudgetAlertLevel
import com.iwip.qingci.domain.model.BudgetAlertRules
import com.iwip.qingci.domain.model.BudgetAlertTarget
import com.iwip.qingci.domain.model.BudgetCalculator
import com.iwip.qingci.domain.model.BudgetCategoryInfo
import com.iwip.qingci.domain.model.BudgetRecord
import com.iwip.qingci.domain.model.StatsCategoryAmount
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 预算超支本地通知（方案 6.8，v1.1）：
 * - 纯本地判断：保存 / 恢复流水后调用 [checkAfterTxnSaved]，读取当前账本当月预算与「支出 − 退款」已用金额，
 *   复用 [BudgetCalculator.compute] 的启用 / 归档过滤口径，得到总预算与分类预算两个层面的目标；
 * - 经 [BudgetAlertRules.evaluate] 判断本次新达到的阈值（80% 提醒 / 100% 已达上限），
 *   已发送记录存 DataStore（`budget_alert_notified`，只保留当月条目），每项预算每月最多两条；
 * - 通知渠道「预算提醒」低重要度、无声、不显示角标；通知内容只含百分比与通用文案，不含任何金额，
 *   并通过 `setPublicVersion` 让锁屏只显示「本月预算即将用完 / 已达上限」；
 * - 仅在设置开关开启且（Android 13+）已授予 `POST_NOTIFICATIONS` 时发送；点击通知回到应用（不深链到预算页）；
 * - 用全局 [Mutex] 串行化检查，避免连续保存流水时重复发送；内部吞掉异常，绝不影响记账结果。
 */
@Singleton
class BudgetAlertNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val budgetDao: BudgetDao,
    private val txnDao: TxnDao,
    private val categoryDao: CategoryDao,
    private val ledgerRepository: CurrentLedgerRepository,
    private val settingsRepository: SettingsRepository,
) {
    private val mutex = Mutex()

    /** 保存 / 编辑 / 恢复流水后调用：按当前账本当月预算检查阈值并发送本地通知；任何异常不影响主流程。 */
    suspend fun checkAfterTxnSaved() {
        runCatching { checkInternal() }
    }

    private suspend fun checkInternal() {
        mutex.withLock {
            val settings = settingsRepository.settings.first()
            if (!settings.budgetAlertEnabled) return@withLock
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return@withLock
            }
            val ledger = ledgerRepository.observeCurrent().first() ?: return@withLock
            val month = DateUtil.currentMonthOf(DateUtil.today())
            val range = DateUtil.monthRange(month)
            val monthKey = BudgetAlertRules.monthKey(month)

            val budgets = budgetDao.observeByLedger(ledger.id).first()
            val usageRows = txnDao.observeStatsCategories(ledger.id, range.first, range.last).first()
            val categories = categoryDao.observeAll().first()
            val summary = BudgetCalculator.compute(
                budgets = budgets.map {
                    BudgetRecord(
                        id = it.id,
                        categoryId = it.categoryId,
                        amount = it.amount,
                        enabled = it.enabled,
                    )
                },
                usage = usageRows.map {
                    StatsCategoryAmount(
                        categoryId = it.categoryId,
                        expenseAmount = it.expenseAmount,
                        incomeAmount = it.incomeAmount,
                        expenseCount = it.expenseCount,
                        incomeCount = it.incomeCount,
                    )
                },
                categories = categories.map {
                    BudgetCategoryInfo(
                        id = it.id,
                        name = it.name,
                        icon = it.icon,
                        color = it.color,
                        type = it.type,
                        archived = it.archived,
                        sortOrder = it.sortOrder,
                    )
                },
            )
            val targets = buildList {
                summary.total?.let { item ->
                    add(
                        BudgetAlertTarget(
                            categoryId = null,
                            name = null,
                            budget = item.progress.budget,
                            used = item.progress.used,
                        ),
                    )
                }
                summary.categories.forEach { item ->
                    add(
                        BudgetAlertTarget(
                            categoryId = item.categoryId,
                            name = item.name,
                            budget = item.progress.budget,
                            used = item.progress.used,
                        ),
                    )
                }
            }
            if (targets.isEmpty()) return@withLock

            val notified = settingsRepository.budgetAlertNotified()
            val evaluation = BudgetAlertRules.evaluate(ledger.id, monthKey, targets, notified)
            if (evaluation.addedEntries.isNotEmpty()) {
                val kept = BudgetAlertRules.pruneOtherMonths(notified, monthKey)
                settingsRepository.setBudgetAlertNotified(kept + evaluation.addedEntries)
            }
            if (evaluation.alerts.isNotEmpty()) {
                ensureChannel()
                evaluation.alerts.forEach { post(it) }
            }
        }
    }

    private fun ensureChannel() {
        // minSdk 26：通知渠道 API 始终可用
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.budget_alert_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.budget_alert_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(channel)
        }
    }

    @SuppressLint("MissingPermission") // checkInternal 已检查 POST_NOTIFICATIONS（Android 13+）
    private fun post(alert: BudgetAlert) {
        val title = when {
            alert.categoryId == null && alert.level == BudgetAlertLevel.WARNING ->
                context.getString(R.string.budget_alert_title_total_warning)
            alert.categoryId == null ->
                context.getString(R.string.budget_alert_title_total_exceeded)
            alert.level == BudgetAlertLevel.WARNING ->
                context.getString(R.string.budget_alert_title_category_warning, alert.name.orEmpty())
            else ->
                context.getString(R.string.budget_alert_title_category_exceeded, alert.name.orEmpty())
        }
        val body = when {
            alert.level == BudgetAlertLevel.WARNING ->
                context.getString(R.string.budget_alert_body_warning, alert.percent)
            alert.used > alert.budget ->
                context.getString(R.string.budget_alert_body_overspent, alert.percent)
            else ->
                context.getString(R.string.budget_alert_body_full, alert.percent)
        }
        // 锁屏 / 公共版本：只保留通用文案，不含分类名与任何金额、百分比
        val publicText = if (alert.level == BudgetAlertLevel.WARNING) {
            context.getString(R.string.budget_alert_public_warning)
        } else {
            context.getString(R.string.budget_alert_public_exceeded)
        }
        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_budget)
            .setContentTitle(context.getString(R.string.budget_alert_public_title))
            .setContentText(publicText)
            .build()

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_budget)
            .setContentTitle(title)
            .setContentText(body)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val tag = "budget:${alert.categoryId ?: "total"}:${alert.level.key}"
        NotificationManagerCompat.from(context).notify(tag, NOTIFICATION_ID, notification)
    }

    companion object {
        /** 通知渠道 id：预算提醒（低重要度、无声） */
        const val CHANNEL_ID = "budget_alerts"

        /** 通知 id（同 tag 覆盖更新；tag 区分账本作用域内的总预算 / 分类预算与级别） */
        private const val NOTIFICATION_ID = 7_100

        /** 通知 tag 前缀（设备测试断言用）：`budget:<categoryId|total>:<warning|exceeded>` */
        const val TAG_PREFIX = "budget:"
    }
}
