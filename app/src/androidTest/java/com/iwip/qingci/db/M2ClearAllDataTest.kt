package com.iwip.qingci.db

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseRekeyer
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.receipt.ReceiptPaths
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.data.security.DatabaseCrypto
import com.iwip.qingci.data.security.KeystoreDbKeyProtector
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.ClearAllDataResult
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.SkinId
import com.iwip.qingci.domain.model.ThemeMode
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.ClearAllDataUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * M2 清空全部数据测试（设备 / 模拟器）：
 * 单事务按外键逆序清空 7 张表、删除收据目录与相机临时文件、重置 DataStore（引导标记 / 外观 / 备份时间）。
 */
@RunWith(AndroidJUnit4::class)
class M2ClearAllDataTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var receiptStore: ReceiptStore
    private lateinit var databaseCrypto: DatabaseCrypto

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        file = File(context.cacheDir, "clear-all-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { file }
        settingsRepository = SettingsRepository(dataStore)
        receiptStore = ReceiptStore(context)
        // 明文测试库：真实数据库文件不存在且无密钥 → 判定为 PLAIN（明文清表路径）
        databaseCrypto = DatabaseCrypto(
            context = context,
            dataStore = dataStore,
            settingsRepository = settingsRepository,
            keyProtector = KeystoreDbKeyProtector(),
            rekeyer = DatabaseRekeyer(),
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
        db.close()
    }

    private suspend fun seedEverything() {
        // 流水 / 预算 / 周期规则 / 语音别名（覆盖全部有外键的表）
        val categories = db.categoryDao().observeAll().first()
        val food = categories.first { it.type == CategoryType.EXPENSE }
        val accounts = db.accountDao().observeActive(1L).first().map { it.id }
        val txnId = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1L,
                type = TxnType.EXPENSE,
                amount = 1_200L,
                categoryId = food.id,
                accountId = accounts[0],
                occurredOn = 20_000L,
                note = "测试",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        assertTrue(txnId > 0)
        db.budgetDao().insert(
            BudgetEntity(ledgerId = 1L, categoryId = null, amount = 100_000L, effectiveFrom = 20_000L),
        )
        db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = 1L,
                type = TxnType.EXPENSE,
                amount = 500L,
                categoryId = food.id,
                accountId = accounts[0],
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 20_000L,
                nextRunOn = 20_000L,
            ),
        )
        db.voiceAliasDao().insert(VoiceAliasEntity(keyword = "买菜", categoryId = food.id, updatedAt = 100L))

        // 收据文件与相机临时文件
        val receipt = receiptStore.resolve("receipts/2026-12/seed.webp")
        receipt.parentFile?.mkdirs()
        receipt.writeText("fake-webp")
        val captureDir = File(context.cacheDir, ReceiptPaths.CAPTURE_DIR).apply { mkdirs() }
        File(captureDir, "capture_seed.jpg").writeText("tmp")

        // 非默认外观 + 引导完成 + 备份时间
        settingsRepository.setSkin(SkinId.OUZI)
        settingsRepository.setThemeMode(ThemeMode.DARK)
        settingsRepository.setOnboardingDone(true)
        settingsRepository.setLastBackupAt(123_456L)
    }

    @Test
    fun clearAllData_emptiesAllTables_deletesReceipts_andResetsPreferences() = runBlocking {
        seedEverything()
        assertEquals(1, db.txnDao().count())
        assertTrue(File(context.filesDir, ReceiptPaths.DIR).exists())
        assertTrue(File(context.cacheDir, ReceiptPaths.CAPTURE_DIR).exists())

        val cleared = ClearAllDataUseCase({ db }, receiptStore, settingsRepository, databaseCrypto)()
        assertEquals(ClearAllDataResult.CLEARED, cleared)

        // 全部表清空
        assertEquals(0, db.txnDao().count())
        assertEquals(0, db.budgetDao().count())
        assertEquals(0, db.recurringRuleDao().count())
        assertEquals(0, db.voiceAliasDao().count())
        assertEquals(0, db.accountDao().count())
        assertEquals(0, db.categoryDao().count())
        assertEquals(0, db.ledgerDao().count())

        // 收据目录与临时拍摄目录删除
        assertFalse(File(context.filesDir, ReceiptPaths.DIR).exists())
        assertFalse(File(context.cacheDir, ReceiptPaths.CAPTURE_DIR).exists())

        // DataStore 重置：回到初始值（清空后回到首次引导，并以默认种子重新建档）
        val settings = settingsRepository.settings.first()
        assertFalse(settings.onboardingDone)
        assertNull(settings.onboardingDoneAt)
        assertNull(settings.lastBackupAt)
        assertNull(settings.bannerDismissedAt)
        assertEquals(SkinId.DAILAN, settings.skin)
        assertEquals(ThemeMode.LIGHT, settings.themeMode)
        assertTrue(settings.backupReminder)

        // 再次完成引导可正常重建种子
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        assertEquals(1, db.ledgerDao().count())
    }

    @Test
    fun clearAllData_onEmptyDatabase_isNoOpAndSucceeds() = runBlocking {
        val empty = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        try {
            val ok = ClearAllDataUseCase({ empty }, receiptStore, settingsRepository, databaseCrypto)()
            assertEquals(ClearAllDataResult.CLEARED, ok)
            assertEquals(0, empty.ledgerDao().count())
        } finally {
            empty.close()
        }
    }
}
