package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.repository.TxnRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.AddTxnUseCase
import com.iwip.qingci.domain.usecase.TxnDraft
import com.iwip.qingci.domain.usecase.TxnRefResolver
import com.iwip.qingci.domain.usecase.TxnRefundChecker
import com.iwip.qingci.domain.usecase.TxnValidationError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M1 记一笔补齐数据层测试（设备 / 模拟器）：
 * 最近备注词条聚合、时间与收据随新增 / 编辑持久化、已归档账户与分类的查询口径。
 */
@RunWith(AndroidJUnit4::class)
class M1TxnExtrasTest {

    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        settingsEnv = TestSettingsEnv(context, db.ledgerDao())
    }

    @After
    fun tearDown() {
        settingsEnv.close()
        db.close()
    }

    private class Refs(val expenseCat: Long, val incomeCat: Long, val accounts: List<Long>)

    private suspend fun seedAndFetchRefs(): Refs {
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        val categories = db.categoryDao().observeAll().first()
        val expenseCat = categories.first { it.type == CategoryType.EXPENSE }.id
        val incomeCat = categories.first { it.type == CategoryType.INCOME }.id
        val accounts = db.accountDao().observeActive(1L).first().map { it.id }
        return Refs(expenseCat, incomeCat, accounts)
    }

    private fun addUseCase() = AddTxnUseCase(
        TxnRepository(db.txnDao()),
        TxnRefResolver(settingsEnv.ledgerRepository, db.accountDao(), db.categoryDao()),
        TxnRefundChecker(db.txnDao()),
    )

    private fun draft(
        refs: Refs,
        occurredOn: Long,
        note: String = "",
        occurredTime: Int? = null,
        receiptPath: String? = null,
        currentMinuteOfDay: Int = Int.MAX_VALUE,
        today: Long = occurredOn,
    ) = TxnDraft(
        type = TxnType.EXPENSE,
        amountCents = 3200,
        categoryId = refs.expenseCat,
        categoryType = CategoryType.EXPENSE,
        accountId = refs.accounts[0],
        toAccountId = null,
        occurredOn = occurredOn,
        note = note,
        today = today,
        occurredTime = occurredTime,
        receiptPath = receiptPath,
        currentMinuteOfDay = currentMinuteOfDay,
    )

    @Test
    fun observeRecentNotes_ordersByFrequencyThenRecency_excludesBlankDeletedAndOtherLedger() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_800L
        fun txn(
            note: String,
            ledgerId: Long = 1L,
            accountId: Long = refs.accounts[0],
            updatedAt: Long = 10L,
            deletedAt: Long? = null,
        ) = TxnEntity(
            ledgerId = ledgerId,
            type = TxnType.EXPENSE,
            amount = 1000,
            categoryId = refs.expenseCat,
            accountId = accountId,
            occurredOn = day,
            note = note,
            createdAt = updatedAt,
            updatedAt = updatedAt,
            deletedAt = deletedAt,
        )

        db.txnDao().insert(txn("午饭", updatedAt = 10))
        db.txnDao().insert(txn("午饭", updatedAt = 20))
        db.txnDao().insert(txn("打车", updatedAt = 30))
        db.txnDao().insert(txn("地铁", updatedAt = 40))
        db.txnDao().insert(txn("   "))
        db.txnDao().insert(txn("已删除", updatedAt = 100, deletedAt = 999))
        db.txnDao().insert(txn("已删除", updatedAt = 100, deletedAt = 999))

        // 另一个账本的高频备注不应出现在当前账本
        val otherLedgerId = db.ledgerDao().insert(LedgerEntity(name = "备用账本", createdAt = 1L))
        val otherAccount = db.accountDao().getById(refs.accounts[0])!!.copy(
            id = 0,
            ledgerId = otherLedgerId,
            name = "备用现金",
        )
        val otherAccountId = db.accountDao().insert(otherAccount)
        repeat(3) {
            db.txnDao().insert(
                txn("其他账本备注", ledgerId = otherLedgerId, accountId = otherAccountId, updatedAt = 200),
            )
        }

        val rows = db.txnDao().observeRecentNotes(1L, 6).first()
        assertEquals(listOf("午饭", "地铁", "打车"), rows.map { it.note })
        assertEquals(listOf(2, 1, 1), rows.map { it.useCount })
        // 同频次时较近使用的在前（地铁 40 > 打车 30）
        assertTrue(rows[1].lastUsedAt > rows[2].lastUsedAt)
        // limit 生效
        assertEquals(2, db.txnDao().observeRecentNotes(1L, 2).first().size)
    }

    @Test
    fun addTxn_persistsOccurredTimeAndReceipt() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_900L
        val result = addUseCase()(
            draft(
                refs = refs,
                occurredOn = day,
                note = " 午饭 ",
                occurredTime = 735,
                receiptPath = "receipts/2026-12/r1.webp",
                currentMinuteOfDay = 1440,
            ),
        )
        assertTrue(result is AddTxnUseCase.Result.Success)
        val txn = db.txnDao().getById((result as AddTxnUseCase.Result.Success).txnId)!!
        assertEquals(735, txn.occurredTime)
        assertEquals("receipts/2026-12/r1.webp", txn.receiptPath)
        assertEquals("午饭", txn.note)
    }

    @Test
    fun addTxn_rejectsOutOfRangeAndFutureTime() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_900L
        val add = addUseCase()

        fun errorOf(result: AddTxnUseCase.Result): TxnValidationError =
            (result as AddTxnUseCase.Result.Invalid).error

        assertEquals(
            TxnValidationError.TIME_RANGE,
            errorOf(add(draft(refs, occurredOn = day - 1, occurredTime = 1440))),
        )
        assertEquals(
            TxnValidationError.FUTURE_TIME,
            errorOf(add(draft(refs, occurredOn = day, occurredTime = 601, currentMinuteOfDay = 600))),
        )
        // 今天此刻（600）与昨天 23:59 均合法
        assertTrue(
            add(draft(refs, occurredOn = day, occurredTime = 600, currentMinuteOfDay = 600))
                is AddTxnUseCase.Result.Success,
        )
        assertTrue(
            add(draft(refs, occurredOn = day - 1, occurredTime = 1439, currentMinuteOfDay = 0))
                is AddTxnUseCase.Result.Success,
        )
    }

    @Test
    fun archivedAccountAndCategory_areExcludedFromActiveLists_butStillLookupById() = runBlocking {
        val refs = seedAndFetchRefs()
        assertTrue(db.accountDao().setArchived(refs.accounts[0], true) == 1)
        assertTrue(db.categoryDao().setArchived(refs.expenseCat, true) == 1)

        // 编辑器据此显示「已归档」提示：活跃列表不含它们，但按 id 仍能查到名称
        assertTrue(db.accountDao().observeActive(1L).first().none { it.id == refs.accounts[0] })
        assertTrue(db.categoryDao().observeAll().first().none { it.id == refs.expenseCat && !it.archived })
        assertEquals(true, db.accountDao().getById(refs.accounts[0])?.archived)
        assertEquals(true, db.categoryDao().getById(refs.expenseCat)?.archived)
    }
}
