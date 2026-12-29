package com.iwip.qingci.db

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.data.backup.BackupCipher
import com.iwip.qingci.data.backup.BackupDocument
import com.iwip.qingci.data.backup.BackupError
import com.iwip.qingci.data.backup.BackupInspection
import com.iwip.qingci.data.backup.ExportScope
import com.iwip.qingci.data.backup.JsonBackupManager
import com.iwip.qingci.data.backup.RestoreOutcome
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * M2 JSON 备份与恢复测试（设备 / 模拟器）：
 * - 加密 `.qingci` 导出 → 解密 → 校验 → 覆盖恢复 7 张表（保留原 id / 软删除标记 / 退款关联，收据路径置空）；
 * - 明文 JSON 导出、当前账本范围过滤（分类与语音别名全局全量）；
 * - 非法文件 / 版本过高 / 篡改密文 / 结构错误的拦截；
 * - 写库失败时单事务回滚、原有数据与收据文件保持不变。
 */
@RunWith(AndroidJUnit4::class)
class M2BackupRestoreTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var receiptStore: ReceiptStore
    private lateinit var manager: JsonBackupManager

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    private data class Seeded(
        val expenseId: Long,
        val refundId: Long,
        val deletedId: Long,
        val travelLedgerId: Long,
    )

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        file = File(context.cacheDir, "backup-restore-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { file }
        settingsRepository = SettingsRepository(dataStore)
        receiptStore = ReceiptStore(context)
        manager = JsonBackupManager(db, receiptStore, settingsRepository)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
        db.close()
    }

    /** 两个账本共 6 笔流水（含 1 笔软删除、1 笔退款关联、2 笔带收据），另有预算 / 周期规则 / 语音别名。 */
    private suspend fun seed(): Seeded {
        val categories = db.categoryDao().observeAll().first()
        val food = categories.first { it.type == CategoryType.EXPENSE && it.name == "餐饮" }.id
        val salary = categories.first { it.type == CategoryType.INCOME }.id
        val accounts = db.accountDao().observeActive(1L).first().associate { it.name to it.id }
        val wechat = accounts.getValue("微信钱包")
        val debit = accounts.getValue("储蓄卡")

        val expenseId = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1L,
                type = TxnType.EXPENSE,
                amount = 3_550L,
                categoryId = food,
                accountId = wechat,
                occurredOn = 20_000L,
                note = "午饭, 含饮料",
                receiptPath = "receipts/2026-12/a.webp",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        val refundId = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1L,
                type = TxnType.REFUND,
                amount = 500L,
                categoryId = food,
                accountId = wechat,
                occurredOn = 20_000L,
                note = "退饮料",
                refundOfTxnId = expenseId,
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        db.txnDao().insert(
            TxnEntity(
                ledgerId = 1L,
                type = TxnType.INCOME,
                amount = 300_000L,
                categoryId = salary,
                accountId = wechat,
                occurredOn = 20_001L,
                note = "工资",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        db.txnDao().insert(
            TxnEntity(
                ledgerId = 1L,
                type = TxnType.TRANSFER,
                amount = 10_000L,
                accountId = wechat,
                toAccountId = debit,
                occurredOn = 20_002L,
                note = "还款",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        val deletedId = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1L,
                type = TxnType.EXPENSE,
                amount = 9_900L,
                categoryId = food,
                accountId = wechat,
                occurredOn = 20_003L,
                note = "已删流水",
                receiptPath = "receipts/2026-12/deleted.webp",
                createdAt = 100L,
                updatedAt = 100L,
                deletedAt = 200L,
            ),
        )

        val travelLedger = db.ledgerDao().insert(
            LedgerEntity(name = "旅行", icon = "plane", sortOrder = 1, createdAt = 100L),
        )
        val travelAccount = db.accountDao().insert(
            AccountEntity(ledgerId = travelLedger, name = "旅行现金", type = AccountType.CASH, sortOrder = 0),
        )
        db.txnDao().insert(
            TxnEntity(
                ledgerId = travelLedger,
                type = TxnType.EXPENSE,
                amount = 800L,
                categoryId = food,
                accountId = travelAccount,
                occurredOn = 20_004L,
                note = "车票",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )

        db.budgetDao().insert(BudgetEntity(ledgerId = 1L, categoryId = null, amount = 500_000L, effectiveFrom = 20_000L))
        db.budgetDao().insert(BudgetEntity(ledgerId = 1L, categoryId = food, amount = 80_000L, effectiveFrom = 20_000L))
        db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = 1L,
                type = TxnType.EXPENSE,
                amount = 2_000L,
                categoryId = food,
                accountId = wechat,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 20_000L,
                nextRunOn = 20_000L,
            ),
        )
        db.voiceAliasDao().insert(VoiceAliasEntity(keyword = "买菜", categoryId = food, updatedAt = 100L))

        receiptStore.resolve("receipts/2026-12/a.webp").apply {
            parentFile?.mkdirs()
            writeText("fake-webp")
        }
        return Seeded(expenseId, refundId, deletedId, travelLedger)
    }

    @Test
    fun encryptedBackup_inspectAndRestore_restoresAllTablesAndClearsReceipts() = runBlocking {
        val seeded = seed()
        val out = ByteArrayOutputStream()
        val summary = manager.exportTo(ExportScope.ALL_LEDGERS, null, "pass-1234".toCharArray(), out)
        assertEquals(2, summary.ledgerCount)
        assertEquals(6, summary.txnCount)
        assertTrue(summary.encrypted)
        val bytes = out.toByteArray()
        assertTrue(BackupCipher.isEncrypted(bytes))
        assertEquals("QCBK", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
        assertNotNull(settingsRepository.settings.first().lastBackupAt)

        // 未提供密码 / 密码错误 / 密文被篡改
        assertEquals(BackupInspection.NeedsPassword, manager.inspect(bytes, null))
        assertEquals(BackupInspection.Failed(BackupError.WRONG_PASSWORD), manager.inspect(bytes, "bad".toCharArray()))
        val tampered = bytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
        assertEquals(BackupInspection.Failed(BackupError.WRONG_PASSWORD), manager.inspect(tampered, "pass-1234".toCharArray()))

        val ready = manager.inspect(bytes, "pass-1234".toCharArray())
        assertTrue(ready is BackupInspection.Ready)
        ready as BackupInspection.Ready
        assertEquals(2, ready.preview.ledgerCount)
        assertEquals(6, ready.preview.txnCount)
        assertEquals(2, ready.preview.receiptCount)
        assertEquals(2, ready.preview.budgetCount)
        assertEquals(1, ready.preview.ruleCount)
        assertEquals(21, ready.preview.categoryCount)

        // 改库：清空全部表，再把备份提醒时间设为标记值（恢复不应改写它）
        db.withTransaction {
            db.txnDao().deleteAll()
            db.budgetDao().deleteAll()
            db.recurringRuleDao().deleteAll()
            db.voiceAliasDao().deleteAll()
            db.accountDao().deleteAll()
            db.categoryDao().deleteAll()
            db.ledgerDao().deleteAll()
        }
        settingsRepository.setLastBackupAt(999L)

        assertEquals(RestoreOutcome.Success, manager.restore(ready.document))

        // 7 张表恢复
        assertEquals(2, db.ledgerDao().count())
        assertEquals(6, db.accountDao().count())
        assertEquals(21, db.categoryDao().count())
        assertEquals(6, db.txnDao().count())
        assertEquals(2, db.budgetDao().count())
        assertEquals(1, db.recurringRuleDao().count())
        assertEquals(1, db.voiceAliasDao().count())

        // 原 id、字段、退款关联与软删除标记保留；收据路径一律置空
        val expense = db.txnDao().getById(seeded.expenseId)!!
        assertEquals(3_550L, expense.amount)
        assertEquals("午饭, 含饮料", expense.note)
        assertNull(expense.receiptPath)
        val refund = db.txnDao().getById(seeded.refundId)!!
        assertEquals(TxnType.REFUND, refund.type)
        assertEquals(seeded.expenseId, refund.refundOfTxnId)
        assertNotNull(db.txnDao().getById(seeded.deletedId)!!.deletedAt)
        assertNull(db.txnDao().getById(seeded.deletedId)!!.receiptPath)
        assertEquals(0, db.txnDao().getAllRows().count { it.receiptPath != null })
        assertEquals(1, db.txnDao().getAllRows().count { it.ledgerId == seeded.travelLedgerId && it.note == "车票" })

        // 恢复不算备份：不改写上次备份时间
        assertEquals(999L, settingsRepository.settings.first().lastBackupAt)
        // 旧收据文件被清理（原流水已被覆盖）
        assertFalse(receiptStore.resolve("receipts/2026-12/a.webp").exists())
    }

    @Test
    fun plainBackup_isReadableJson_andCurrentScopeOnlyExportsThatLedger() = runBlocking {
        val seeded = seed()

        // 当前账本（ledger 1）明文
        val currentOut = ByteArrayOutputStream()
        val currentSummary = manager.exportTo(ExportScope.CURRENT_LEDGER, 1L, null, currentOut)
        assertEquals(1, currentSummary.ledgerCount)
        assertEquals(5, currentSummary.txnCount)
        assertFalse(currentSummary.encrypted)
        val currentBytes = currentOut.toByteArray()
        assertFalse(BackupCipher.isEncrypted(currentBytes))
        assertEquals('{'.code.toByte(), currentBytes[0].toInt())

        val currentReady = manager.inspect(currentBytes, null) as BackupInspection.Ready
        assertEquals(1, currentReady.preview.ledgerCount)
        assertEquals(5, currentReady.preview.txnCount)
        assertEquals(2, currentReady.preview.receiptCount)
        assertEquals(1L, currentReady.document.ledgers.single().id)
        assertTrue(currentReady.document.accounts.all { it.ledgerId == 1L })
        assertTrue(currentReady.document.txns.all { it.ledgerId == 1L })
        // 分类与语音别名全局共享，始终全量导出
        assertEquals(21, currentReady.document.categories.size)
        assertEquals(1, currentReady.document.voiceAliases.size)
        assertEquals(ExportScope.CURRENT_LEDGER.key, currentReady.document.scope)

        // 全部账本明文
        val allOut = ByteArrayOutputStream()
        assertEquals(2, manager.exportTo(ExportScope.ALL_LEDGERS, null, null, allOut).ledgerCount)
        val allReady = manager.inspect(allOut.toByteArray(), null) as BackupInspection.Ready
        assertEquals(6, allReady.preview.txnCount)
        assertEquals(2, allReady.document.ledgers.size)
        assertTrue(allReady.document.txns.any { it.ledgerId == seeded.travelLedgerId && it.note == "车票" })

        // 用「当前账本」备份恢复：覆盖后只剩 1 个账本，旅行账本消失
        assertEquals(RestoreOutcome.Success, manager.restore(currentReady.document))
        assertEquals(1, db.ledgerDao().count())
        assertEquals(5, db.txnDao().count())
        assertEquals(5, db.accountDao().count())
        assertEquals(21, db.categoryDao().count())
        assertNull(db.txnDao().getById(seeded.expenseId)!!.receiptPath)
    }

    @Test
    fun inspect_rejectsMalformedNewerAndStructurallyBrokenFiles() = runBlocking {
        seed()

        // 非法 JSON / 空文件 / 缺少 schemaVersion
        assertEquals(BackupInspection.Failed(BackupError.INVALID_FILE), manager.inspect("{oops".toByteArray(), null))
        assertEquals(BackupInspection.Failed(BackupError.INVALID_FILE), manager.inspect(ByteArray(0), null))
        assertEquals(BackupInspection.Failed(BackupError.INVALID_FILE), manager.inspect("{\"ledgers\":[]}".toByteArray(), null))

        // schemaVersion 高于当前 → 提示升级；非法版本 → 无效文件
        val newer = """{"schemaVersion":99,"ledgers":[],"accounts":[],"categories":[],"txns":[],"budgets":[],"recurringRules":[],"voiceAliases":[]}"""
        assertEquals(BackupInspection.Failed(BackupError.VERSION_TOO_NEW), manager.inspect(newer.toByteArray(), null))
        assertEquals(BackupInspection.Failed(BackupError.INVALID_FILE), manager.inspect("{\"schemaVersion\":0}".toByteArray(), null))

        // 结构错误：合法备份中的一笔流水改成引用不存在的账户
        val out = ByteArrayOutputStream()
        manager.exportTo(ExportScope.ALL_LEDGERS, null, null, out)
        val doc = (manager.inspect(out.toByteArray(), null) as BackupInspection.Ready).document
        val broken = doc.copy(txns = doc.txns.mapIndexed { index, txn -> if (index == 0) txn.copy(accountId = 99_999L) else txn })
        val brokenBytes = json.encodeToString(BackupDocument.serializer(), broken).toByteArray(Charsets.UTF_8)
        assertEquals(BackupInspection.Failed(BackupError.INVALID_STRUCTURE), manager.inspect(brokenBytes, null))

        // 带 UTF-8 BOM 的明文备份仍可识别（用户用编辑器另存过的情况）
        val plainOut = ByteArrayOutputStream()
        manager.exportTo(ExportScope.ALL_LEDGERS, null, null, plainOut)
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + plainOut.toByteArray()
        assertTrue(manager.inspect(bom, null) is BackupInspection.Ready)
    }

    @Test
    fun restore_whenWriteFails_rollsBackAndKeepsExistingData() = runBlocking {
        val seeded = seed()
        val out = ByteArrayOutputStream()
        manager.exportTo(ExportScope.ALL_LEDGERS, null, null, out)
        val doc = (manager.inspect(out.toByteArray(), null) as BackupInspection.Ready).document

        // 绕过结构校验直接写库：一笔流水引用不存在的周期规则 → 外键约束失败
        val broken = doc.copy(txns = doc.txns.mapIndexed { index, txn -> if (index == 0) txn.copy(recurringRuleId = 99_999L) else txn })
        assertEquals(RestoreOutcome.Failure, manager.restore(broken))

        // 回滚后原有数据一条不少，收据路径与文件保持原样
        assertEquals(2, db.ledgerDao().count())
        assertEquals(6, db.txnDao().count())
        assertEquals(2, db.budgetDao().count())
        assertEquals(1, db.recurringRuleDao().count())
        assertEquals(1, db.voiceAliasDao().count())
        val expense = db.txnDao().getById(seeded.expenseId)!!
        assertEquals("午饭, 含饮料", expense.note)
        assertEquals("receipts/2026-12/a.webp", expense.receiptPath)
        assertTrue(receiptStore.resolve("receipts/2026-12/a.webp").exists())

        // 重复主键的文档（两条同 id 普通流水）→ 同样回滚
        val duplicate = doc.copy(txns = doc.txns + doc.txns.first().copy())
        assertEquals(RestoreOutcome.Failure, manager.restore(duplicate))
        assertEquals(6, db.txnDao().count())
        assertEquals(2, db.ledgerDao().count())
    }
}
