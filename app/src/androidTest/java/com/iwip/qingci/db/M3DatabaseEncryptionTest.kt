package com.iwip.qingci.db

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iwip.qingci.core.security.DbKeyProtectionException
import com.iwip.qingci.core.security.PinHasher
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseFiles
import com.iwip.qingci.data.db.DatabaseRekeyer
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.receipt.ReceiptPaths
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.data.security.AppLockManager
import com.iwip.qingci.data.security.DatabaseCrypto
import com.iwip.qingci.data.security.DatabaseEncryptionManager
import com.iwip.qingci.data.security.DbEncryptionOutcome
import com.iwip.qingci.data.security.KeystoreDbKeyProtector
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.ClearAllDataResult
import com.iwip.qingci.domain.model.DbCryptoMode
import com.iwip.qingci.domain.model.DbEncryptionRules
import com.iwip.qingci.domain.model.DbFileFormat
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.ClearAllDataUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Provider

/**
 * M3 数据库加密设备测试（设备 / 模拟器，方案 6.13）：
 * - SQLCipher 导出 / 行数校验 / 错误口令失败 / 文件替换，以及 `SupportOpenHelperFactory` 打开加密 Room 库；
 * - Android Keystore 封装 / 解封与篡改记录拒绝；
 * - [DatabaseCrypto] 收尾待切换的开启 / 关闭（启动替换）、自愈开关与文件不一致；
 * - [DatabaseEncryptionManager] 开启 / 关闭（PIN 校验、导出校验、写待收尾标记）；
 * - 加密态「清空全部数据」不打开数据库、删除库文件与收据并重置设置。
 * 设置页开关、PIN 弹窗、不可取消重启提示与恢复页界面需真机手工验收。
 */
@RunWith(AndroidJUnit4::class)
class M3DatabaseEncryptionTest {

    private lateinit var context: Context
    private lateinit var scope: CoroutineScope
    private lateinit var prefsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var keyProtector: KeystoreDbKeyProtector
    private lateinit var rekeyer: DatabaseRekeyer
    private lateinit var dbFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        prefsFile = File(context.cacheDir, "db-crypto-test-${UUID.randomUUID()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { prefsFile }
        settingsRepository = SettingsRepository(dataStore)
        keyProtector = KeystoreDbKeyProtector()
        rekeyer = DatabaseRekeyer()
        dbFile = context.getDatabasePath(AppDatabase.NAME)
        DatabaseFiles.deleteDatabaseAndTemp(dbFile)
    }

    @After
    fun tearDown() {
        DatabaseFiles.deleteDatabaseAndTemp(dbFile)
        scope.cancel()
        prefsFile.delete()
    }

    private fun newDatabaseCrypto(): DatabaseCrypto = DatabaseCrypto(
        context = context,
        dataStore = dataStore,
        settingsRepository = settingsRepository,
        keyProtector = keyProtector,
        rekeyer = rekeyer,
    )

    private fun randomPassphrase(): String =
        DbEncryptionRules.passphraseOf(ByteArray(DbEncryptionRules.KEY_BYTES).also { SecureRandom().nextBytes(it) })

    /** 在 [AppDatabase.NAME] 建一个明文库并写入 1 条流水；返回插入的流水笔数（1）。 */
    private suspend fun seedPlainDb(): Int {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addCallback(AppDatabase.CALLBACK)
            .build()
        try {
            assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
            val categories = db.categoryDao().observeAll().first()
            val food = categories.first { it.type == CategoryType.EXPENSE }
            val accountId = db.accountDao().observeActive(1L).first().first().id
            val id = db.txnDao().insert(
                TxnEntity(
                    ledgerId = 1L,
                    type = TxnType.EXPENSE,
                    amount = 1_200L,
                    categoryId = food.id,
                    accountId = accountId,
                    occurredOn = 20_000L,
                    note = "加密测试",
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            )
            assertTrue(id > 0)
            assertEquals(1, db.txnDao().count())
            return 1
        } finally {
            db.close()
        }
    }

    /** 把明文库导出为加密临时库并写「开启数据库加密」的待收尾标记（模拟设置页开启后待重启）。 */
    private suspend fun preparePendingEnable(passphrase: String): String {
        val key = DbEncryptionRules.keyOf(passphrase)!!
        val blob = keyProtector.wrap(key)
        rekeyer.exportTo(dbFile, "", DatabaseFiles.tempFile(dbFile), passphrase)
        settingsRepository.markDbEncryptionEnabled(blob)
        return blob
    }

    @Test
    fun rekeyer_exportRoundTrip_verifiesRows_andWrongPassphraseFails() = runBlocking {
        val expected = seedPlainDb()
        val passphrase = randomPassphrase()
        val temp = DatabaseFiles.tempFile(dbFile)

        assertEquals(expected.toLong(), rekeyer.txnCount(dbFile, ""))

        rekeyer.exportTo(dbFile, "", temp, passphrase)

        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(temp))
        assertEquals(expected.toLong(), rekeyer.txnCount(temp, passphrase))
        assertTrue(runCatching { rekeyer.txnCount(temp, "") }.isFailure)
        assertTrue(runCatching { rekeyer.txnCount(temp, randomPassphrase()) }.isFailure)
        // 导出失败不改原库：原明文库仍可打开
        assertEquals(DbFileFormat.PLAIN, DatabaseFiles.detectFormat(dbFile))

        DatabaseFiles.replaceWith(temp, dbFile)
        assertFalse(temp.exists())
        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(dbFile))
        assertEquals(expected.toLong(), rekeyer.txnCount(dbFile, passphrase))
    }

    @Test
    fun room_opensEncryptedDatabaseThroughSupportOpenHelperFactory() = runBlocking {
        val expected = seedPlainDb()
        val passphrase = randomPassphrase()
        val temp = DatabaseFiles.tempFile(dbFile)
        rekeyer.exportTo(dbFile, "", temp, passphrase)
        DatabaseFiles.replaceWith(temp, dbFile)

        DatabaseRekeyer.ensureLoaded()
        val encryptedDb = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .openHelperFactory(SupportOpenHelperFactory(passphrase.toByteArray(Charsets.UTF_8)))
            .build()
        try {
            assertEquals(expected.toLong(), encryptedDb.txnDao().count().toLong())
            val categories = encryptedDb.categoryDao().observeAll().first()
            val food = categories.first { it.type == CategoryType.EXPENSE }
            val accountId = encryptedDb.accountDao().observeActive(1L).first().first().id
            val id = encryptedDb.txnDao().insert(
                TxnEntity(
                    ledgerId = 1L,
                    type = TxnType.INCOME,
                    amount = 500L,
                    categoryId = food.id,
                    accountId = accountId,
                    occurredOn = 21_000L,
                    note = "加密写入",
                    createdAt = 200L,
                    updatedAt = 200L,
                ),
            )
            assertTrue(id > 0)
            assertEquals((expected + 1).toLong(), encryptedDb.txnDao().count().toLong())
        } finally {
            encryptedDb.close()
        }
        // 加密后文件头不是明文 SQLite 头
        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(dbFile))
    }

    @Test
    fun keystoreProtector_wrapsAndUnwraps_andRejectsTamperedRecord() {
        val key = ByteArray(DbEncryptionRules.KEY_BYTES).also { SecureRandom().nextBytes(it) }

        val blob = keyProtector.wrap(key)

        assertTrue(blob.startsWith("v1:"))
        assertTrue(key.contentEquals(keyProtector.unwrap(blob)))
        // 每次封装使用随机 IV：同一密钥两次封装记录不同，但都能解封
        val second = keyProtector.wrap(key)
        assertFalse(blob == second)
        assertTrue(key.contentEquals(keyProtector.unwrap(second)))

        val tampered = blob.dropLast(2) + (if (blob.endsWith("AA")) "BB" else "AA")
        assertTrue(runCatching { keyProtector.unwrap(tampered) }.exceptionOrNull() is DbKeyProtectionException)
        assertTrue(runCatching { keyProtector.unwrap("v1:@@:@@") }.exceptionOrNull() is DbKeyProtectionException)
        assertTrue(runCatching { keyProtector.unwrap("invalid") }.exceptionOrNull() is DbKeyProtectionException)
    }

    @Test
    fun databaseCrypto_swapsPendingEnableThenPendingDisable() = runBlocking {
        val expected = seedPlainDb()
        val cryptoBefore = newDatabaseCrypto()
        assertEquals(DbCryptoMode.PLAIN, cryptoBefore.ensurePrepared())

        val passphrase = randomPassphrase()
        preparePendingEnable(passphrase)
        assertTrue(DatabaseFiles.tempFile(dbFile).isFile)
        assertTrue(settingsRepository.settings.first().databaseEncrypted)

        // 模拟退出后重启：先原子替换为新加密库，再用新密钥打开
        val cryptoAfterEnable = newDatabaseCrypto()
        assertEquals(DbCryptoMode.ENCRYPTED, cryptoAfterEnable.ensurePrepared())
        assertEquals(passphrase, cryptoAfterEnable.passphraseOrNull())
        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(dbFile))
        assertFalse(DatabaseFiles.tempFile(dbFile).exists())
        assertEquals(expected.toLong(), rekeyer.txnCount(dbFile, passphrase))
        assertFalse(prefs()[PENDING] != null)

        // 关闭：导出明文临时库并写待收尾标记
        rekeyer.exportTo(dbFile, passphrase, DatabaseFiles.tempFile(dbFile), "")
        settingsRepository.markDbEncryptionDisabled()
        assertFalse(settingsRepository.settings.first().databaseEncrypted)
        assertTrue(cryptoAfterEnable.isRekeyPending())

        // 模拟退出后重启：替换为明文库并清除全部加密元数据
        val cryptoAfterDisable = newDatabaseCrypto()
        assertEquals(DbCryptoMode.PLAIN, cryptoAfterDisable.ensurePrepared())
        assertNull(cryptoAfterDisable.passphraseOrNull())
        assertEquals(DbFileFormat.PLAIN, DatabaseFiles.detectFormat(dbFile))
        assertEquals(expected.toLong(), rekeyer.txnCount(dbFile, ""))
        assertFalse(settingsRepository.settings.first().databaseEncrypted)
        assertNull(prefs()[KEY_BLOB])
        assertNull(prefs()[PENDING])
    }

    @Test
    fun databaseCrypto_selfHealsPlainFileWithFlagOn_andEncryptedFileWithFlagOff() = runBlocking {
        // 1) 明文文件 + 开关为开但无待收尾标记（异常残留）：回写为未加密并作废密钥
        seedPlainDb()
        val passphrase = randomPassphrase()
        val blob = keyProtector.wrap(DbEncryptionRules.keyOf(passphrase)!!)
        dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("db_encrypted")] = true
            prefs[stringPreferencesKey("db_key_blob")] = blob
        }

        val cryptoPlain = newDatabaseCrypto()
        assertEquals(DbCryptoMode.PLAIN, cryptoPlain.ensurePrepared())
        assertFalse(settingsRepository.settings.first().databaseEncrypted)
        assertNull(prefs()[KEY_BLOB])
        assertNull(prefs()[PENDING])
        assertFalse(DatabaseFiles.tempFile(dbFile).exists())

        // 2) 加密文件 + 开关为关、无待收尾标记（关闭替换失败回滚残留）：恢复为开启并保留密钥
        val temp = DatabaseFiles.tempFile(dbFile)
        rekeyer.exportTo(dbFile, "", temp, passphrase)
        DatabaseFiles.replaceWith(temp, dbFile)
        val blob2 = keyProtector.wrap(DbEncryptionRules.keyOf(passphrase)!!)
        dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("db_encrypted")] = false
            prefs[stringPreferencesKey("db_key_blob")] = blob2
        }

        val cryptoEncrypted = newDatabaseCrypto()
        assertEquals(DbCryptoMode.ENCRYPTED, cryptoEncrypted.ensurePrepared())
        assertEquals(passphrase, cryptoEncrypted.passphraseOrNull())
        assertTrue(settingsRepository.settings.first().databaseEncrypted)
        assertNull(prefs()[PENDING])
        assertNotNull(prefs()[KEY_BLOB])
    }

    @Test
    fun databaseCrypto_pendingEnable_reExportsWhenLeftoverTempIsStale() = runBlocking {
        seedPlainDb()
        val passphrase = randomPassphrase()
        val blob = keyProtector.wrap(DbEncryptionRules.keyOf(passphrase)!!)
        // 残留的旧临时库只含 1 条流水
        rekeyer.exportTo(dbFile, "", DatabaseFiles.tempFile(dbFile), passphrase)
        // 之后明文库又多写 1 条（模拟开启前后继续记账 / 旧版流程在退出前写入）
        val plainDb = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addCallback(AppDatabase.CALLBACK)
            .build()
        try {
            val categories = plainDb.categoryDao().observeAll().first()
            val food = categories.first { it.type == CategoryType.EXPENSE }
            val accountId = plainDb.accountDao().observeActive(1L).first().first().id
            assertTrue(
                plainDb.txnDao().insert(
                    TxnEntity(
                        ledgerId = 1L,
                        type = TxnType.EXPENSE,
                        amount = 800L,
                        categoryId = food.id,
                        accountId = accountId,
                        occurredOn = 20_001L,
                        note = "开启后新增",
                        createdAt = 110L,
                        updatedAt = 110L,
                    ),
                ) > 0,
            )
        } finally {
            plainDb.close()
        }
        settingsRepository.markDbEncryptionEnabled(blob)

        val crypto = newDatabaseCrypto()
        assertEquals(DbCryptoMode.ENCRYPTED, crypto.ensurePrepared())
        val ready = crypto.passphraseOrNull()
        assertEquals(passphrase, ready)
        // 替换后的加密库应包含全部 2 条流水（重新导出，而不是直接替换旧临时库的 1 条）
        assertEquals(2L, rekeyer.txnCount(dbFile, ready!!))
        assertFalse(DatabaseFiles.tempFile(dbFile).exists())
        assertNull(prefs()[PENDING])
        assertNull(prefs()[stringPreferencesKey("db_rekey_notice")])
    }

    @Test
    fun databaseCrypto_encryptedFileWithoutKey_isUnrecoverable() = runBlocking {
        seedPlainDb()
        val passphrase = randomPassphrase()
        val temp = DatabaseFiles.tempFile(dbFile)
        rekeyer.exportTo(dbFile, "", temp, passphrase)
        DatabaseFiles.replaceWith(temp, dbFile)
        // 没有任何密钥记录（换机迁移 / Keystore 重置 / 记录丢失）
        settingsRepository.markDbEncryptionDisabled()

        val crypto = newDatabaseCrypto()
        assertEquals(DbCryptoMode.UNRECOVERABLE, crypto.ensurePrepared())
        assertNull(crypto.passphraseOrNull())
    }

    @Test
    fun encryptionManager_enablesAndDisablesWithPin_andRowsSurvive() = runBlocking {
        val pin = "123456"
        settingsRepository.enableAppLock(PinHasher.hash(pin, iterations = 1_000))
        val appLockManager = InstrumentationRegistry.getInstrumentation().runOnMainSyncResult {
            AppLockManager(settingsRepository)
        }
        withTimeout(5_000) { appLockManager.state.first { it.loaded && it.enabled } }

        val expected = seedPlainDb()
        val crypto = newDatabaseCrypto()
        val manager = DatabaseEncryptionManager(
            appLockManager = appLockManager,
            databaseCrypto = crypto,
            keyProtector = keyProtector,
            settingsRepository = settingsRepository,
        )

        // 错误 PIN：不改任何状态
        val wrong = manager.enable("000000")
        assertTrue(wrong is DbEncryptionOutcome.PinWrong)
        assertFalse(settingsRepository.settings.first().databaseEncrypted)
        assertFalse(crypto.isRekeyPending())

        // 开启：本进程只登记开关 / 密钥 / 待收尾标记，不导出（数据库此刻仍由 Room 以明文打开着）
        val enabled = manager.enable(pin)
        assertEquals(DbEncryptionOutcome.Success, enabled)
        assertTrue(settingsRepository.settings.first().databaseEncrypted)
        assertTrue(crypto.isRekeyPending())
        assertFalse(DatabaseFiles.tempFile(dbFile).exists())
        assertEquals(DbFileFormat.PLAIN, DatabaseFiles.detectFormat(dbFile))

        // 模拟退出后重启：数据库尚未被打开，启动准备阶段导出加密库、核对行数并原子替换
        val cryptoEncrypted = newDatabaseCrypto()
        assertEquals(DbCryptoMode.ENCRYPTED, cryptoEncrypted.ensurePrepared())
        val passphrase = cryptoEncrypted.passphraseOrNull()
        assertNotNull(passphrase)
        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(dbFile))
        assertEquals(expected.toLong(), rekeyer.txnCount(dbFile, passphrase!!))
        assertFalse(cryptoEncrypted.isRekeyPending())
        assertFalse(DatabaseFiles.tempFile(dbFile).isFile)

        // 关闭：同样只登记，退出重启后再导出明文并替换
        val managerAfterRestart = DatabaseEncryptionManager(
            appLockManager = appLockManager,
            databaseCrypto = cryptoEncrypted,
            keyProtector = keyProtector,
            settingsRepository = settingsRepository,
        )
        val wrongDisable = managerAfterRestart.disable("654321")
        assertTrue(wrongDisable is DbEncryptionOutcome.PinWrong)
        assertTrue(settingsRepository.settings.first().databaseEncrypted)
        val disabled = managerAfterRestart.disable(pin)
        assertEquals(DbEncryptionOutcome.Success, disabled)
        assertFalse(settingsRepository.settings.first().databaseEncrypted)
        assertTrue(cryptoEncrypted.isRekeyPending())
        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(dbFile))

        // 重启后按明文库打开，数据行数不变、加密元数据全部清除
        val cryptoPlain = newDatabaseCrypto()
        assertEquals(DbCryptoMode.PLAIN, cryptoPlain.ensurePrepared())
        assertEquals(DbFileFormat.PLAIN, DatabaseFiles.detectFormat(dbFile))
        assertEquals(expected.toLong(), rekeyer.txnCount(dbFile, ""))
        assertNull(prefs()[KEY_BLOB])
        assertFalse(cryptoPlain.isRekeyPending())
    }

    @Test
    fun clearAllData_onEncryptedDatabase_deletesFilesAndResetsWithoutOpeningDb() = runBlocking {
        val expected = seedPlainDb()
        val passphrase = randomPassphrase()
        preparePendingEnable(passphrase)

        val crypto = newDatabaseCrypto()
        assertEquals(DbCryptoMode.ENCRYPTED, crypto.ensurePrepared())
        assertEquals(expected.toLong(), rekeyer.txnCount(dbFile, passphrase))

        // 收据文件与相机临时文件
        val receiptStore = ReceiptStore(context)
        val receipt = receiptStore.resolve("receipts/2026-12/enc.webp")
        receipt.parentFile?.mkdirs()
        receipt.writeText("fake-webp")
        val captureDir = File(context.cacheDir, ReceiptPaths.CAPTURE_DIR).apply { mkdirs() }
        File(captureDir, "capture_enc.jpg").writeText("tmp")
        settingsRepository.setOnboardingDone(true)

        // 加密态不打开数据库：Provider 一旦被调用即失败
        val provider = Provider<AppDatabase> { error("加密态清空不应打开数据库") }
        val result = ClearAllDataUseCase(provider, receiptStore, settingsRepository, crypto)()

        assertEquals(ClearAllDataResult.CLEARED_NEED_RESTART, result)
        assertFalse(dbFile.exists())
        assertTrue(DatabaseFiles.sidecarFiles(dbFile).none { it.exists() })
        assertFalse(DatabaseFiles.tempFile(dbFile).exists())
        assertFalse(File(context.filesDir, ReceiptPaths.DIR).exists())
        assertFalse(File(context.cacheDir, ReceiptPaths.CAPTURE_DIR).exists())
        val settings = settingsRepository.settings.first()
        assertFalse(settings.onboardingDone)
        assertFalse(settings.databaseEncrypted)
        assertFalse(settings.appLockEnabled)
    }

    private fun prefs(): Preferences = runBlocking { dataStore.data.first() }

    private companion object {
        val KEY_BLOB = stringPreferencesKey("db_key_blob")
        val PENDING = stringPreferencesKey("db_rekey_pending")
    }
}

/** 在主线程执行并返回结果（AppLockManager 的 LifecycleRegistry 要求主线程注册观察者）。 */
private fun <T> android.app.Instrumentation.runOnMainSyncResult(block: () -> T): T {
    var result: Result<T>? = null
    runOnMainSync { result = runCatching(block) }
    return result!!.getOrThrow()
}
