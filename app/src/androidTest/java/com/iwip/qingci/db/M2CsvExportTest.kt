package com.iwip.qingci.db

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.data.backup.CsvExporter
import com.iwip.qingci.data.backup.ExportScope
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * M2 CSV 导出测试（设备 / 模拟器）：
 * - DAO 导出查询：排除软删除、按账本过滤 / 全部账本、按 id 游标分页不重不漏、联查名称；
 * - CsvExporter：UTF-8 BOM、表头 + 行数、金额两位小数、收据只写文件名、导出范围；
 * - 导出成功后写入上次备份时间（重置备份提醒计时）。
 */
@RunWith(AndroidJUnit4::class)
class M2CsvExportTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var settingsRepository: SettingsRepository

    private val day = LocalDate.of(2026, 12, 25).toEpochDay()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        file = File(context.cacheDir, "csv-export-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { file }
        settingsRepository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
        db.close()
    }

    private suspend fun insertTxn(
        ledgerId: Long = 1L,
        type: TxnType,
        amount: Long,
        categoryId: Long?,
        accountId: Long,
        toAccountId: Long? = null,
        occurredOn: Long = day,
        occurredTime: Int? = 485,
        note: String = "",
        receiptPath: String? = null,
    ): Long = db.txnDao().insert(
        TxnEntity(
            ledgerId = ledgerId,
            type = type,
            amount = amount,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = toAccountId,
            occurredOn = occurredOn,
            occurredTime = occurredTime,
            note = note,
            receiptPath = receiptPath,
            createdAt = 100L,
            updatedAt = 100L,
        ),
    )

    /** 两个账本共 6 笔（含 1 笔软删除）：账本 1 有支出 / 收入 / 转账 / 退款 / 已删除，账本 2 有 1 笔支出。 */
    private suspend fun seedTxns(): Pair<Long, Long> {
        val categories = db.categoryDao().observeAll().first()
        val food = categories.first { it.type == CategoryType.EXPENSE && it.name == "餐饮" }.id
        val salary = categories.first { it.type == CategoryType.INCOME }.id
        val accounts = db.accountDao().observeActive(1L).first().associate { it.name to it.id }
        val wechat = accounts.getValue("微信钱包")
        val debit = accounts.getValue("储蓄卡")

        val expenseId = insertTxn(
            type = TxnType.EXPENSE,
            amount = 3_550L,
            categoryId = food,
            accountId = wechat,
            note = "午饭, 含饮料",
            receiptPath = "receipts/2026-12/abc.webp",
        )
        insertTxn(type = TxnType.INCOME, amount = 300_000L, categoryId = salary, accountId = wechat, note = "工资")
        insertTxn(
            type = TxnType.TRANSFER,
            amount = 10_000L,
            categoryId = null,
            accountId = wechat,
            toAccountId = debit,
            note = "还款",
            occurredTime = null,
        )
        insertTxn(type = TxnType.REFUND, amount = 500L, categoryId = food, accountId = wechat, note = "退饮料")
        val deletedId = insertTxn(type = TxnType.EXPENSE, amount = 9_900L, categoryId = food, accountId = wechat, note = "已删")
        assertTrue(db.txnDao().softDelete(deletedId, 200L) > 0)

        // 第二账本 + 账户 + 一笔支出（验证「全部账本」与「当前账本」的差异）
        val ledger2 = db.ledgerDao().insert(
            LedgerEntity(name = "旅行", icon = "plane", sortOrder = 1, createdAt = 100L),
        )
        val account2 = db.accountDao().insert(
            com.iwip.qingci.data.db.entity.AccountEntity(
                ledgerId = ledger2,
                name = "旅行现金",
                type = com.iwip.qingci.domain.model.AccountType.CASH,
                sortOrder = 0,
            ),
        )
        insertTxn(
            ledgerId = ledger2,
            type = TxnType.EXPENSE,
            amount = 800L,
            categoryId = food,
            accountId = account2,
            note = "车票",
            receiptPath = null,
        )
        return expenseId to ledger2
    }

    @Test
    fun csvRows_excludeDeleted_filterByLedger_andPaginateByStableIdOrder() = runBlocking {
        val (expenseId, _) = seedTxns()

        // 当前账本（ledger 1）：4 笔未删除（支出 / 收入 / 转账 / 退款），软删除被排除
        val ledger1Rows = db.txnDao().getCsvRows(1L, 500, 0)
        assertEquals(4, ledger1Rows.size)
        assertTrue(ledger1Rows.none { it.note == "已删" })
        assertEquals(listOf(expenseId), ledger1Rows.filter { it.type == TxnType.EXPENSE }.map { it.id })

        // 名称联查与字段透传
        val expense = ledger1Rows.first { it.id == expenseId }
        assertEquals("餐饮", expense.categoryName)
        assertEquals("微信钱包", expense.accountName)
        assertEquals(null, expense.toAccountName)
        assertEquals("日常账本", expense.ledgerName)
        assertEquals(3_550L, expense.amount)
        assertEquals(485, expense.occurredTime)
        assertEquals("receipts/2026-12/abc.webp", expense.receiptPath)
        val transfer = ledger1Rows.first { it.type == TxnType.TRANSFER }
        assertEquals(null, transfer.categoryName)
        assertEquals("储蓄卡", transfer.toAccountName)
        assertEquals(null, transfer.occurredTime)

        // 全部账本：5 笔，包含第二账本流水及其账本名
        val allRows = db.txnDao().getCsvRows(null, 500, 0)
        assertEquals(5, allRows.size)
        assertEquals(1, allRows.count { it.ledgerName == "旅行" })
        assertTrue(allRows.zipWithNext().all { (a, b) -> a.id < b.id })

        // 游标分页：每批 2 行不重不漏
        val page1 = db.txnDao().getCsvRows(null, 2, 0)
        val page2 = db.txnDao().getCsvRows(null, 2, 2)
        val page3 = db.txnDao().getCsvRows(null, 2, 4)
        assertEquals(listOf(2, 2, 1), listOf(page1.size, page2.size, page3.size))
        assertEquals(allRows.map { it.id }, (page1 + page2 + page3).map { it.id })
        assertTrue(db.txnDao().getCsvRows(null, 5, 5).isEmpty())
    }

    @Test
    fun export_writesUtf8BomHeaderAndRows_andResetsBackupTimer() = runBlocking {
        seedTxns()
        val exporter = CsvExporter(db.txnDao(), settingsRepository)

        val currentOut = ByteArrayOutputStream()
        val count = exporter.export(ExportScope.CURRENT_LEDGER, 1L, currentOut)
        assertEquals(4, count)

        val bytes = currentOut.toByteArray()
        // UTF-8 BOM：EF BB BF
        assertEquals(listOf(0xEF, 0xBB, 0xBF), bytes.take(3).map { it.toInt() and 0xFF })
        val text = currentOut.toString(Charsets.UTF_8.name())
        val lines = text.trimEnd('\r', '\n').split("\r\n")
        assertEquals(1 + 4, lines.size)
        assertEquals("流水ID,日期,时间,类型,分类,账户,转入账户,金额,备注,账本,收据文件名", lines[0].removePrefix("\uFEFF"))
        assertTrue(lines.any { it.contains(",支出,餐饮,微信钱包,,35.50,") && it.endsWith(",日常账本,abc.webp") })
        assertTrue(lines.any { it.contains(",转账,,微信钱包,储蓄卡,100.00,") })
        assertTrue(lines.any { it.contains(",退款,餐饮,微信钱包,,5.00,") })
        assertFalse(text.contains("已删"))
        assertFalse(text.contains("旅行"))

        // 导出成功后写入上次备份时间
        val lastBackupAt = settingsRepository.settings.first().lastBackupAt
        assertNotNull(lastBackupAt)

        // 全部账本：5 行，包含第二账本（金额 8.00，收据为空、时间保留）
        val allOut = ByteArrayOutputStream()
        assertEquals(5, exporter.export(ExportScope.ALL_LEDGERS, 1L, allOut))
        val allText = allOut.toString(Charsets.UTF_8.name())
        assertTrue(allText.contains(",旅行,"))
        assertTrue(allText.contains(",8.00,车票,旅行,\r\n"))
    }

    @Test
    fun export_withoutCurrentLedger_isRejectedForCurrentScopeOnly() = runBlocking {
        seedTxns()
        val exporter = CsvExporter(db.txnDao(), settingsRepository)
        val failed = runCatching { exporter.export(ExportScope.CURRENT_LEDGER, null, ByteArrayOutputStream()) }
        assertTrue(failed.isFailure)
        // 全部账本不要求当前账本
        assertEquals(5, exporter.export(ExportScope.ALL_LEDGERS, null, ByteArrayOutputStream()))
    }
}
