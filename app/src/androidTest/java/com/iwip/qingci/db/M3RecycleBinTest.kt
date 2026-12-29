package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.data.repository.TxnRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.RecycleBinPolicy
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.CleanupOrphanReceiptsUseCase
import com.iwip.qingci.domain.usecase.PurgeDeletedTxnsUseCase
import com.iwip.qingci.domain.usecase.PurgeOneResult
import com.iwip.qingci.domain.usecase.RestoreTxnResult
import com.iwip.qingci.domain.usecase.RestoreTxnUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.time.LocalDate

/**
 * M3 回收站与收据物理清理数据层测试（设备 / 模拟器）：
 * 30 天到期清理边界与收据删除、单条彻底删除 / 清空回收站共用删除逻辑（退款引用置空、收据删除、仅当前账本）、
 * 周期流水恢复同日冲突（部分唯一索引拦截）、启动孤儿收据清理（保留正常与回收站引用）。
 */
@RunWith(AndroidJUnit4::class)
class M3RecycleBinTest {

    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv
    private lateinit var receiptStore: ReceiptStore
    private lateinit var purge: PurgeDeletedTxnsUseCase
    private lateinit var cleanupReceipts: CleanupOrphanReceiptsUseCase
    private lateinit var restore: RestoreTxnUseCase

    private var expenseCat: Long = 0
    private var incomeCat: Long = 0
    private val accountIds = mutableListOf<Long>()

    private val seedLedgerId: Long = 1L
    private val dayMillis: Long = RecycleBinPolicy.MILLIS_PER_DAY

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        settingsEnv = TestSettingsEnv(context, db.ledgerDao())
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        val categories = db.categoryDao().observeAll().first()
        expenseCat = categories.first { it.type == CategoryType.EXPENSE }.id
        incomeCat = categories.first { it.type == CategoryType.INCOME }.id
        accountIds += db.accountDao().observeActive(seedLedgerId).first().map { it.id }
        receiptStore = ReceiptStore(context)
        receiptStore.clearAll()
        purge = PurgeDeletedTxnsUseCase(db, receiptStore)
        cleanupReceipts = CleanupOrphanReceiptsUseCase(db, receiptStore)
        restore = RestoreTxnUseCase(TxnRepository(db.txnDao()))
    }

    @After
    fun tearDown() {
        receiptStore.clearAll()
        settingsEnv.close()
        db.close()
    }

    private fun day(year: Int, month: Int, dayOfMonth: Int): Long =
        LocalDate.of(year, month, dayOfMonth).toEpochDay()

    private fun writeReceipt(relative: String): String {
        val file = receiptStore.resolve(relative)
        file.parentFile?.mkdirs()
        file.writeText("webp")
        return relative
    }

    private fun receiptExists(relative: String): Boolean = receiptStore.resolve(relative).exists()

    private suspend fun addTxn(
        type: TxnType = TxnType.EXPENSE,
        amount: Long = 1200,
        occurredOn: Long = day(2026, 12, 1),
        note: String = "午饭",
        receiptPath: String? = null,
        refundOfTxnId: Long? = null,
        recurringRuleId: Long? = null,
        ledgerId: Long = seedLedgerId,
        accountId: Long = accountIds.first(),
        categoryId: Long? = when (type) {
            TxnType.TRANSFER -> null
            TxnType.INCOME -> incomeCat
            else -> expenseCat
        },
    ): Long = db.txnDao().insert(
        TxnEntity(
            ledgerId = ledgerId,
            type = type,
            amount = amount,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = if (type == TxnType.TRANSFER) accountIds.first { it != accountId } else null,
            occurredOn = occurredOn,
            occurredTime = null,
            note = note,
            receiptPath = receiptPath,
            recurringRuleId = recurringRuleId,
            refundOfTxnId = refundOfTxnId,
            createdAt = 1_000L,
            updatedAt = 1_000L,
            deletedAt = null,
        ),
    )

    @Test
    fun purgeExpired_deletesOnlyTrashOlderThan30Days_andDeletesTheirReceipts() = runBlocking {
        val now = 1_800_000_000_000L
        val oldReceipt = writeReceipt("receipts/2026-11/old.webp")
        val boundaryReceipt = writeReceipt("receipts/2026-11/boundary.webp")
        val recentReceipt = writeReceipt("receipts/2026-12/recent.webp")
        val activeReceipt = writeReceipt("receipts/2026-12/active.webp")

        val old = addTxn(note = "超过 30 天", receiptPath = oldReceipt)
        val boundary = addTxn(note = "恰好 30 天", receiptPath = boundaryReceipt)
        val recent = addTxn(note = "29 天", receiptPath = recentReceipt)
        val active = addTxn(note = "正常流水", receiptPath = activeReceipt)

        assertEquals(1, db.txnDao().softDelete(old, now - 30 * dayMillis - 1))
        assertEquals(1, db.txnDao().softDelete(boundary, now - 30 * dayMillis))
        assertEquals(1, db.txnDao().softDelete(recent, now - 29 * dayMillis))

        val summary = purge.purgeExpired(now)
        assertEquals(1, summary.purged)
        assertEquals(1, summary.receiptsDeleted)

        // 仅超过 30 天的行被物理删除，收据文件同步删除
        assertNull(db.txnDao().getById(old))
        assertFalse(receiptExists(oldReceipt))
        // 恰好 30 天与 29 天的留在回收站，收据保留
        assertNotNull(db.txnDao().getById(boundary))
        assertNotNull(db.txnDao().getById(recent))
        assertTrue(receiptExists(boundaryReceipt))
        assertTrue(receiptExists(recentReceipt))
        // 正常流水不受影响
        assertNotNull(db.txnDao().getById(active))
        assertTrue(receiptExists(activeReceipt))

        // 回收站列表按删除时间倒序，含分类与备注展示字段
        val deleted = db.txnDao().observeDeleted(seedLedgerId).first()
        assertEquals(listOf(recent, boundary), deleted.map { it.id })
        assertEquals("29 天", deleted.first().note)
        assertNotNull(deleted.first().categoryName)
        assertEquals(2, db.txnDao().observeDeletedCount(seedLedgerId).first())

        // 幂等：再次清理不重复删除
        val again = purge.purgeExpired(now)
        assertEquals(0, again.purged)
        assertEquals(0, again.receiptsDeleted)
        assertEquals(2, db.txnDao().observeDeletedCount(seedLedgerId).first())
    }

    @Test
    fun purgeOne_andEmptyAll_shareDeletion_clearRefundRefs_andScopeToLedger() = runBlocking {
        val now = 1_800_000_000_000L
        val t1Receipt = writeReceipt("receipts/2026-12/t1.webp")
        val t1 = addTxn(note = "原支出", receiptPath = t1Receipt)
        val refund = addTxn(type = TxnType.REFUND, amount = 300, note = "退款", refundOfTxnId = t1)
        val active = addTxn(note = "正常流水")
        val trashReceipt = writeReceipt("receipts/2026-12/trash.webp")
        val trash = addTxn(note = "待清空", receiptPath = trashReceipt)
        db.txnDao().softDelete(t1, now - 5 * dayMillis)
        db.txnDao().softDelete(trash, now - 4 * dayMillis)

        // 正常流水不允许彻底删除
        assertEquals(PurgeOneResult.NotInTrash, purge.purgeOne(active))
        assertNotNull(db.txnDao().getById(active))

        // 单条彻底删除：物理删除 + 收款收据删除 + 退款引用置空
        val one = purge.purgeOne(t1)
        assertTrue("期望 Deleted，实际 $one", one is PurgeOneResult.Deleted)
        assertNull(db.txnDao().getById(t1))
        assertFalse(receiptExists(t1Receipt))
        val refundRow = db.txnDao().getById(refund)
        assertNotNull(refundRow)
        assertNull(refundRow!!.refundOfTxnId)
        assertEquals(PurgeOneResult.NotFound, purge.purgeOne(t1))

        // 另一个账本的回收站不受「清空当前账本回收站」影响
        val otherLedger = db.ledgerDao().insert(LedgerEntity(name = "二号账本", sortOrder = 1, createdAt = 10L))
        val otherTrash = addTxn(note = "二号回收站", ledgerId = otherLedger)
        db.txnDao().softDelete(otherTrash, now - dayMillis)

        val emptied = purge.purgeAllInTrash(seedLedgerId)
        assertEquals(1, emptied.purged)
        assertEquals(1, emptied.receiptsDeleted)
        assertNull(db.txnDao().getById(trash))
        assertFalse(receiptExists(trashReceipt))
        assertNotNull(db.txnDao().getById(active))
        assertNotNull(db.txnDao().getById(refund))
        assertNotNull(db.txnDao().getById(otherTrash))
        assertTrue(db.txnDao().observeDeleted(seedLedgerId).first().isEmpty())
        assertEquals(listOf(otherTrash), db.txnDao().observeDeleted(otherLedger).first().map { it.id })

        // 回收站已空：清空为 0 笔
        assertEquals(0, purge.purgeAllInTrash(seedLedgerId).purged)
        assertEquals(1, purge.purgeAllInTrash(otherLedger).purged)
        assertNull(db.txnDao().getById(otherTrash))
    }

    @Test
    fun restoreTxn_reportsRecurringConflict_andRestoresOtherwise() = runBlocking {
        val now = 1_800_000_000_000L
        val ruleId = db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = seedLedgerId,
                type = TxnType.EXPENSE,
                amount = 500,
                categoryId = expenseCat,
                accountId = accountIds.first(),
                note = "订阅",
                freq = RecurrenceFreq.MONTHLY,
                intervalN = 1,
                dayOfMonth = 5,
                startOn = day(2026, 12, 5),
                nextRunOn = day(2026, 12, 5),
                enabled = true,
            ),
        )
        val first = addTxn(recurringRuleId = ruleId, occurredOn = day(2026, 12, 5), note = "订阅")
        db.txnDao().softDelete(first, now - dayMillis)

        // 同日再插入另一条同规则未删除流水（软删除行不在部分唯一索引内，允许插入）
        val duplicate = addTxn(recurringRuleId = ruleId, occurredOn = day(2026, 12, 5), note = "订阅（重复）")

        // 恢复旧周期流水 → 部分唯一索引拦截，返回冲突，旧流水仍在回收站
        assertEquals(RestoreTxnResult.RecurringConflict, restore(first))
        assertNotNull(db.txnDao().getById(first)!!.deletedAt)
        assertNull(db.txnDao().getById(duplicate)!!.deletedAt)

        // 彻底删除冲突的新流水后再恢复 → 成功
        db.txnDao().softDelete(duplicate, now - dayMillis + 1)
        assertTrue(purge.purgeOne(duplicate) is PurgeOneResult.Deleted)
        assertEquals(RestoreTxnResult.Restored, restore(first))
        assertNull(db.txnDao().getById(first)!!.deletedAt)

        // 重复恢复 / 不存在的流水
        assertEquals(RestoreTxnResult.NotFound, restore(first))
        assertEquals(RestoreTxnResult.NotFound, restore(999_999L))

        // 普通流水软删除后可正常恢复
        val normal = addTxn(note = "普通")
        db.txnDao().softDelete(normal, now - dayMillis)
        assertEquals(RestoreTxnResult.Restored, restore(normal))
        assertNull(db.txnDao().getById(normal)!!.deletedAt)
    }

    @Test
    fun cleanupOrphanReceipts_keepsActiveAndTrashReferences_andClearsTemp() = runBlocking {
        val now = 1_800_000_000_000L
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activeReceipt = writeReceipt("receipts/2026-12/active.webp")
        val trashReceipt = writeReceipt("receipts/2026-12/trash.webp")
        val orphanReceipt = writeReceipt("receipts/2026-11/orphan.webp")
        addTxn(note = "正常", receiptPath = activeReceipt)
        val trashed = addTxn(note = "回收站", receiptPath = trashReceipt)
        db.txnDao().softDelete(trashed, now - dayMillis)
        val tempDir = File(context.cacheDir, "receipts_tmp").apply { mkdirs() }
        val tempFile = File(tempDir, "capture_leftover.jpg").apply { writeText("tmp") }

        val result = cleanupReceipts()
        assertEquals(1, result.deletedFiles)
        assertEquals(1, result.clearedTempFiles)
        assertTrue(receiptExists(activeReceipt))
        // 回收站流水的收据在彻底删除前仍被数据库引用，必须保留
        assertTrue(receiptExists(trashReceipt))
        assertFalse(receiptExists(orphanReceipt))
        assertFalse(tempFile.exists())

        // 彻底删除回收站流水后其收据一并删除；再次清理无残留
        assertTrue(purge.purgeOne(trashed) is PurgeOneResult.Deleted)
        assertFalse(receiptExists(trashReceipt))
        val again = cleanupReceipts()
        assertEquals(0, again.deletedFiles)
        assertEquals(0, again.clearedTempFiles)
    }
}
