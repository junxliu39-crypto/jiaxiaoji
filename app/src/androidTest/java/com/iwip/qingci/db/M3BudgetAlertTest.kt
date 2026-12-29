package com.iwip.qingci.db

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.notify.BudgetAlertNotifier
import com.iwip.qingci.domain.model.BudgetAlertRules
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M3 第六批设备测试（预算超支本地通知，方案 6.8）：
 * - 开关默认关闭时保存流水不通知、不写提醒记录；
 * - 开启后（Android 13+ 先授予 POST_NOTIFICATIONS）总预算首次跨过 80% 发一条提醒、达到 100% 发一条「已达上限」，
 *   重复检查不重复推送，每预算每月最多两条；
 * - 通知走「预算提醒」渠道，正文只含百分比与通用文案、不含金额；锁屏公共版本只含通用文案（无百分比 / 金额 / 分类名）；
 * - 分类预算用分类名做标题，恰好 100% 文案为「预算已用完」，并顺带裁剪非当月的已提醒记录；
 * - 退款冲减已用金额（支出 900 − 退款 200 = 700 < 80%）时不触发提醒。
 * 注：设备通知总开关被系统关闭时相关用例自动跳过。
 */
@RunWith(AndroidJUnit4::class)
class M3BudgetAlertTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv
    private lateinit var notifier: BudgetAlertNotifier

    private var expenseCat: Long = 0
    private var account: Long = 0
    private var clock: Long = 10_000L
    private var permissionGranted = false

    private val ledgerId = 1L
    private val today: Long = DateUtil.today()
    private val monthRange = DateUtil.monthRange(DateUtil.currentMonthOf(today))
    private val monthKey = BudgetAlertRules.monthKey(DateUtil.currentMonthOf(today))

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        settingsEnv = TestSettingsEnv(context, db.ledgerDao())
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        val expenseCats = db.categoryDao().observeAll().first()
            .filter { it.type == CategoryType.EXPENSE }
            .sortedBy { it.sortOrder }
        expenseCat = expenseCats[0].id
        account = db.accountDao().observeActive(ledgerId).first().sortedBy { it.sortOrder }.first().id
        notifier = BudgetAlertNotifier(
            context = context,
            budgetDao = db.budgetDao(),
            txnDao = db.txnDao(),
            categoryDao = db.categoryDao(),
            ledgerRepository = settingsEnv.ledgerRepository,
            settingsRepository = settingsEnv.settingsRepository,
        )
        NotificationManagerCompat.from(context).cancelAll()
    }

    @After
    fun tearDown() {
        NotificationManagerCompat.from(context).cancelAll()
        if (permissionGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                InstrumentationRegistry.getInstrumentation().uiAutomation
                    .revokeRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        settingsEnv.close()
        db.close()
    }

    private fun grantNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
            permissionGranted = true
        }
    }

    private fun notificationManager(): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun assumeNotificationsUsable() {
        assumeTrue("设备通知总开关未开启，跳过通知断言", notificationManager().areNotificationsEnabled())
    }

    private fun activeBudgetNotifications() = notificationManager().activeNotifications
        .toList()
        .filter { it.tag?.startsWith(BudgetAlertNotifier.TAG_PREFIX) == true }

    private suspend fun addBudget(categoryId: Long?, amount: Long) {
        db.budgetDao().insert(
            BudgetEntity(
                ledgerId = ledgerId,
                categoryId = categoryId,
                amount = amount,
                effectiveFrom = monthRange.first,
                enabled = true,
            ),
        )
    }

    private suspend fun addTxn(
        amount: Long,
        type: TxnType = TxnType.EXPENSE,
        categoryId: Long = expenseCat,
        refundOfTxnId: Long? = null,
    ): Long {
        val created = clock++
        return db.txnDao().insert(
            TxnEntity(
                ledgerId = ledgerId,
                type = type,
                amount = amount,
                categoryId = categoryId,
                accountId = account,
                occurredOn = today,
                refundOfTxnId = refundOfTxnId,
                createdAt = created,
                updatedAt = created,
            ),
        )
    }

    private fun Notification.title(): String =
        extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

    private fun Notification.text(): String =
        extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

    @Test
    fun disabledByDefault_sendsNothing() = runBlocking {
        addBudget(categoryId = null, amount = 100_000L)
        addTxn(amount = 90_000L)
        notifier.checkAfterTxnSaved()
        assertTrue(activeBudgetNotifications().isEmpty())
        assertTrue(settingsEnv.settingsRepository.budgetAlertNotified().isEmpty())
    }

    @Test
    fun enabled_notifiesAt80And100OnceWithAmountHidden() = runBlocking {
        grantNotificationPermissionIfNeeded()
        assumeNotificationsUsable()
        settingsEnv.settingsRepository.setBudgetAlertEnabled(true)
        addBudget(categoryId = null, amount = 100_000L)

        // 85% → 首次跨过 80%，发一条 warning
        addTxn(amount = 85_000L)
        notifier.checkAfterTxnSaved()
        val warning = activeBudgetNotifications()
        assertEquals(1, warning.size)
        val warningRow = warning.single()
        assertEquals("budget:total:warning", warningRow.tag)
        assertEquals(BudgetAlertNotifier.CHANNEL_ID, warningRow.notification.channelId)
        assertEquals("本月预算即将用完", warningRow.notification.title())
        assertTrue(warningRow.notification.text().contains("85%"))
        assertFalse(warningRow.notification.title().contains("¥"))
        assertFalse(warningRow.notification.text().contains("¥"))
        // 锁屏公共版本：只有通用文案，不含百分比 / 金额 / 分类
        val publicVersion = warningRow.notification.publicVersion
        assertNotNull(publicVersion)
        assertEquals("本月预算即将用完", publicVersion.text())
        assertFalse(publicVersion.text().contains("%"))
        assertFalse(publicVersion.text().contains("¥"))

        // 再检查一次不重复推送
        notifier.checkAfterTxnSaved()
        assertEquals(1, activeBudgetNotifications().size)

        // 105% → 首次达到 / 超过 100%，追加一条 exceeded（与 warning 各一条，共两条）
        addTxn(amount = 20_000L)
        notifier.checkAfterTxnSaved()
        val both = activeBudgetNotifications()
        assertEquals(
            setOf("budget:total:warning", "budget:total:exceeded"),
            both.mapNotNull { it.tag }.toSet(),
        )
        val exceeded = both.first { it.tag == "budget:total:exceeded" }
        assertEquals("本月预算已达上限", exceeded.notification.title())
        assertTrue(exceeded.notification.text().contains("105%"))
        assertTrue(exceeded.notification.text().contains("已超出预算"))
        assertEquals("本月预算已达上限", exceeded.notification.publicVersion.text())

        // 第三次检查不再新增
        notifier.checkAfterTxnSaved()
        assertEquals(2, activeBudgetNotifications().size)

        assertEquals(
            setOf("1:total:$monthKey:warning", "1:total:$monthKey:exceeded"),
            settingsEnv.settingsRepository.budgetAlertNotified(),
        )
    }

    @Test
    fun categoryBudget_exactlyFullUsesCategoryNameAndPrunesOldEntries() = runBlocking {
        grantNotificationPermissionIfNeeded()
        assumeNotificationsUsable()
        settingsEnv.settingsRepository.setBudgetAlertEnabled(true)
        val categoryName = db.categoryDao().getById(expenseCat)!!.name
        addBudget(categoryId = expenseCat, amount = 50_000L)
        // 预置一条非当月记录：触发写入时应被裁剪
        settingsEnv.settingsRepository.setBudgetAlertNotified(setOf("1:total:2020-01:warning"))

        addTxn(amount = 50_000L) // 恰好 100%
        notifier.checkAfterTxnSaved()
        val row = activeBudgetNotifications().single()
        assertEquals("budget:$expenseCat:exceeded", row.tag)
        assertTrue(row.notification.title().contains(categoryName))
        assertTrue(row.notification.title().contains("已达上限"))
        assertTrue(row.notification.text().contains("100%"))
        assertTrue(row.notification.text().contains("预算已用完"))
        assertFalse(row.notification.text().contains("超出预算"))
        assertEquals(
            setOf("1:$expenseCat:$monthKey:warning", "1:$expenseCat:$monthKey:exceeded"),
            settingsEnv.settingsRepository.budgetAlertNotified(),
        )
    }

    @Test
    fun refundReducesUsage_belowThresholdDoesNotNotify() = runBlocking {
        grantNotificationPermissionIfNeeded()
        assumeNotificationsUsable()
        settingsEnv.settingsRepository.setBudgetAlertEnabled(true)
        addBudget(categoryId = null, amount = 100_000L)
        val expense = addTxn(amount = 90_000L)
        // 已用 = 900 − 200 = 700（70%），低于 80% 阈值
        addTxn(amount = 20_000L, type = TxnType.REFUND, refundOfTxnId = expense)
        notifier.checkAfterTxnSaved()
        assertTrue(activeBudgetNotifications().isEmpty())
        assertTrue(settingsEnv.settingsRepository.budgetAlertNotified().isEmpty())
    }
}
