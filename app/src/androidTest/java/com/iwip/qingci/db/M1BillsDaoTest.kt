package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.repository.TxnRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.DeleteTxnUseCase
import com.iwip.qingci.domain.usecase.RestoreTxnResult
import com.iwip.qingci.domain.usecase.RestoreTxnUseCase
import com.iwip.qingci.domain.usecase.TxnDraft
import com.iwip.qingci.domain.usecase.TxnRefResolver
import com.iwip.qingci.domain.usecase.TxnRefundChecker
import com.iwip.qingci.domain.usecase.TxnValidationError
import com.iwip.qingci.domain.usecase.UpdateTxnUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M1 明细闭环数据层测试（设备 / 模拟器上运行）：
 * 月流水联查投影与排序、编辑用例（保留审计字段 / 类型切换 / 非法输入）、软删除与恢复用例。
 */
@RunWith(AndroidJUnit4::class)
class M1BillsDaoTest {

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

    private fun resolver() = TxnRefResolver(settingsEnv.ledgerRepository, db.accountDao(), db.categoryDao())

    @Test
    fun observeMonthTxns_joinsNames_excludesDeletedAndOtherMonths_ordersWithinDay() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_800L
        val now = 1_000L
        fun txn(
            type: TxnType,
            amount: Long,
            categoryId: Long?,
            accountId: Long,
            occurredOn: Long,
            occurredTime: Int? = null,
            createdAt: Long = now,
            deletedAt: Long? = null,
            toAccountId: Long? = null,
            note: String = "",
        ) = TxnEntity(
            ledgerId = 1,
            type = type,
            amount = amount,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = toAccountId,
            occurredOn = occurredOn,
            occurredTime = occurredTime,
            note = note,
            createdAt = createdAt,
            updatedAt = createdAt,
            deletedAt = deletedAt,
        )

        val idNoTime = db.txnDao().insert(txn(TxnType.EXPENSE, 1000, refs.expenseCat, refs.accounts[0], day, occurredTime = null, createdAt = 100))
        val idMorning = db.txnDao().insert(txn(TxnType.EXPENSE, 2000, refs.expenseCat, refs.accounts[1], day, occurredTime = 600, createdAt = 50, note = "早饭"))
        val idEvening = db.txnDao().insert(txn(TxnType.INCOME, 9000, refs.incomeCat, refs.accounts[0], day, occurredTime = 1200, createdAt = 20))
        val idTransfer = db.txnDao().insert(txn(TxnType.TRANSFER, 5000, null, refs.accounts[0], day - 1, occurredTime = 100, createdAt = 80, toAccountId = refs.accounts[1], note = "还卡"))
        // 软删除：不进列表
        db.txnDao().insert(txn(TxnType.EXPENSE, 700, refs.expenseCat, refs.accounts[0], day, occurredTime = 700, createdAt = 90, deletedAt = 999))
        // 区间外：不进列表
        db.txnDao().insert(txn(TxnType.EXPENSE, 800, refs.expenseCat, refs.accounts[0], day + 40, createdAt = 90))

        val rows = db.txnDao().observeMonthTxns(1L, day - 5, day + 20).first()
        assertEquals(listOf(idEvening, idMorning, idNoTime, idTransfer), rows.map { it.txn.id })

        val categories = db.categoryDao().observeAll().first().associateBy { it.id }
        val accounts = db.accountDao().observeActive(1L).first().associateBy { it.id }

        val expenseRow = rows.first { it.txn.id == idMorning }
        val expenseCat = categories.getValue(refs.expenseCat)
        assertEquals(expenseCat.name, expenseRow.categoryName)
        assertEquals(expenseCat.icon, expenseRow.categoryIcon)
        assertEquals(expenseCat.color, expenseRow.categoryColor)
        assertEquals(accounts.getValue(refs.accounts[1]).name, expenseRow.accountName)
        assertNull(expenseRow.toAccountName)

        val transferRow = rows.first { it.txn.id == idTransfer }
        assertNull(transferRow.categoryName)
        assertNull(transferRow.categoryIcon)
        assertEquals(accounts.getValue(refs.accounts[0]).name, transferRow.accountName)
        assertEquals(accounts.getValue(refs.accounts[1]).name, transferRow.toAccountName)
    }

    @Test
    fun updateTxnUseCase_updatesFields_preservesAuditFields() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_800L
        val id = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1,
                type = TxnType.EXPENSE,
                amount = 2500,
                categoryId = refs.expenseCat,
                accountId = refs.accounts[0],
                occurredOn = day,
                occurredTime = 725,
                note = "午饭",
                receiptPath = "receipts/2026-12/a.webp",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        val useCase = UpdateTxnUseCase(TxnRepository(db.txnDao()), resolver(), TxnRefundChecker(db.txnDao()))
        val draft = TxnDraft(
            type = TxnType.INCOME,
            amountCents = 8800,
            categoryId = refs.incomeCat,
            categoryType = CategoryType.INCOME,
            accountId = refs.accounts[1],
            toAccountId = null,
            occurredOn = day - 1,
            note = "  补发工资  ",
            today = day + 1,
            occurredTime = 725,
            receiptPath = "receipts/2026-12/a.webp",
        )

        val result = useCase(id, draft)
        assertTrue(result is UpdateTxnUseCase.Result.Success)
        assertEquals(id, (result as UpdateTxnUseCase.Result.Success).txnId)

        val updated = db.txnDao().getById(id)!!
        assertEquals(TxnType.INCOME, updated.type)
        assertEquals(8800L, updated.amount)
        assertEquals(refs.incomeCat, updated.categoryId)
        assertEquals(refs.accounts[1], updated.accountId)
        assertNull(updated.toAccountId)
        assertEquals(day - 1, updated.occurredOn)
        assertEquals("补发工资", updated.note)
        // 编辑不改动的审计字段原样保留（时间 / 收据由表单携带，见下个用例）
        assertEquals(725, updated.occurredTime)
        assertEquals("receipts/2026-12/a.webp", updated.receiptPath)
        assertEquals(100L, updated.createdAt)
        assertTrue(updated.updatedAt >= 100L)
        assertNull(updated.deletedAt)

        // 月度口径随类型与日期变化：原日期不再有支出，新日期计入收入
        val oldDaySummary = db.txnDao().observeMonthSummary(1L, day, day).first()
        assertEquals(0, oldDaySummary.txnCount)
        val newDaySummary = db.txnDao().observeMonthSummary(1L, day - 1, day - 1).first()
        assertEquals(1, newDaySummary.txnCount)
        assertEquals(8800L, newDaySummary.incomeTotal)
        assertEquals(0L, newDaySummary.expenseTotal)
    }

    @Test
    fun updateTxnUseCase_betweenExpenseAndTransfer_clearsOppositeRefs() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_800L
        val id = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1,
                type = TxnType.EXPENSE,
                amount = 3000,
                categoryId = refs.expenseCat,
                accountId = refs.accounts[0],
                occurredOn = day,
                createdAt = 10L,
                updatedAt = 10L,
            ),
        )
        val useCase = UpdateTxnUseCase(TxnRepository(db.txnDao()), resolver(), TxnRefundChecker(db.txnDao()))

        // 支出 → 转账：清空分类，写入转入账户
        val toTransfer = TxnDraft(
            type = TxnType.TRANSFER,
            amountCents = 3000,
            categoryId = null,
            categoryType = null,
            accountId = refs.accounts[0],
            toAccountId = refs.accounts[1],
            occurredOn = day,
            note = "",
            today = day,
        )
        assertTrue(useCase(id, toTransfer) is UpdateTxnUseCase.Result.Success)
        val transfer = db.txnDao().getById(id)!!
        assertEquals(TxnType.TRANSFER, transfer.type)
        assertNull(transfer.categoryId)
        assertEquals(refs.accounts[1], transfer.toAccountId)

        // 转账 → 收入：清空转入账户，写入分类
        val toIncome = TxnDraft(
            type = TxnType.INCOME,
            amountCents = 3000,
            categoryId = refs.incomeCat,
            categoryType = CategoryType.INCOME,
            accountId = refs.accounts[0],
            toAccountId = null,
            occurredOn = day,
            note = "",
            today = day,
        )
        assertTrue(useCase(id, toIncome) is UpdateTxnUseCase.Result.Success)
        val income = db.txnDao().getById(id)!!
        assertEquals(TxnType.INCOME, income.type)
        assertEquals(refs.incomeCat, income.categoryId)
        assertNull(income.toAccountId)
    }

    @Test
    fun updateTxnUseCase_rejectsMissingDeletedAndInvalidDrafts() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_800L
        val useCase = UpdateTxnUseCase(TxnRepository(db.txnDao()), resolver(), TxnRefundChecker(db.txnDao()))

        fun draft(
            type: TxnType = TxnType.EXPENSE,
            amount: Long = 1000L,
            categoryId: Long? = refs.expenseCat,
            categoryType: CategoryType? = CategoryType.EXPENSE,
            accountId: Long? = refs.accounts[0],
            toAccountId: Long? = null,
            note: String = "",
        ) = TxnDraft(
            type = type,
            amountCents = amount,
            categoryId = categoryId,
            categoryType = categoryType,
            accountId = accountId,
            toAccountId = toAccountId,
            occurredOn = day,
            note = note,
            today = day,
        )

        fun errorOf(result: UpdateTxnUseCase.Result): TxnValidationError =
            (result as UpdateTxnUseCase.Result.Invalid).error

        // 目标流水不存在
        assertEquals(TxnValidationError.TXN_NOT_FOUND, errorOf(useCase(9999L, draft())))

        // 目标在回收站（软删除）：不可编辑
        val deletedId = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1, type = TxnType.EXPENSE, amount = 500, categoryId = refs.expenseCat,
                accountId = refs.accounts[0], occurredOn = day, createdAt = 1L, updatedAt = 1L, deletedAt = 2L,
            ),
        )
        assertEquals(TxnValidationError.TXN_NOT_FOUND, errorOf(useCase(deletedId, draft())))

        // 恢复后用于校验各类非法草稿
        assertEquals(1, db.txnDao().restore(deletedId, 3L))
        // 转账两端相同
        assertEquals(
            TxnValidationError.TRANSFER_SAME_ACCOUNT,
            errorOf(useCase(deletedId, draft(type = TxnType.TRANSFER, categoryId = null, categoryType = null, toAccountId = refs.accounts[0]))),
        )
        // 草稿自称支出分类但库里该分类是收入分类（引用校验兜底）
        assertEquals(
            TxnValidationError.CATEGORY_TYPE_MISMATCH,
            errorOf(useCase(deletedId, draft(categoryId = refs.incomeCat, categoryType = CategoryType.EXPENSE))),
        )
        // 金额 / 备注规则
        assertEquals(TxnValidationError.AMOUNT, errorOf(useCase(deletedId, draft(amount = 0))))
        assertEquals(TxnValidationError.NOTE_TOO_LONG, errorOf(useCase(deletedId, draft(note = "长".repeat(101)))))

        // 归档账户不可选用
        db.openHelper.writableDatabase.execSQL("UPDATE account SET archived = 1 WHERE id = ${refs.accounts[2]}")
        assertEquals(TxnValidationError.ACCOUNT_REQUIRED, errorOf(useCase(deletedId, draft(accountId = refs.accounts[2]))))

        // 校验失败不写库
        val untouched = db.txnDao().getById(deletedId)!!
        assertEquals(500L, untouched.amount)
        assertEquals(TxnType.EXPENSE, untouched.type)
    }

    @Test
    fun deleteAndRestoreUseCases_toggleMonthListAndSummary() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_800L
        val id = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1, type = TxnType.EXPENSE, amount = 2500, categoryId = refs.expenseCat,
                accountId = refs.accounts[0], occurredOn = day, createdAt = 5L, updatedAt = 5L,
            ),
        )
        val delete = DeleteTxnUseCase(TxnRepository(db.txnDao()))
        val restore = RestoreTxnUseCase(TxnRepository(db.txnDao()))

        assertTrue(delete(id))
        assertTrue(db.txnDao().observeMonthTxns(1L, day, day).first().isEmpty())
        assertEquals(0, db.txnDao().observeMonthSummary(1L, day, day).first().txnCount)

        // 撤销左滑删除（恢复）
        assertEquals(RestoreTxnResult.Restored, restore(id))
        assertEquals(listOf(id), db.txnDao().observeMonthTxns(1L, day, day).first().map { it.txn.id })
        assertEquals(2500L, db.txnDao().observeMonthSummary(1L, day, day).first().expenseTotal)

        // 重复恢复不命中
        assertEquals(RestoreTxnResult.NotFound, restore(id))
    }

    @Test
    fun updateTxnUseCase_replacesTimeAndReceipt_andAllowsClearing() = runBlocking {
        val refs = seedAndFetchRefs()
        val day = 20_800L
        val id = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1, type = TxnType.EXPENSE, amount = 1200, categoryId = refs.expenseCat,
                accountId = refs.accounts[0], occurredOn = day, occurredTime = 600, note = "早饭",
                createdAt = 1L, updatedAt = 1L,
            ),
        )
        val useCase = UpdateTxnUseCase(TxnRepository(db.txnDao()), resolver(), TxnRefundChecker(db.txnDao()))

        fun draft(time: Int?, receipt: String?) = TxnDraft(
            type = TxnType.EXPENSE,
            amountCents = 1200,
            categoryId = refs.expenseCat,
            categoryType = CategoryType.EXPENSE,
            accountId = refs.accounts[0],
            toAccountId = null,
            occurredOn = day,
            note = "早饭",
            today = day + 1,
            occurredTime = time,
            receiptPath = receipt,
        )

        // 改时间并添加收据
        assertTrue(useCase(id, draft(615, "receipts/2026-12/new.webp")) is UpdateTxnUseCase.Result.Success)
        val updated = db.txnDao().getById(id)!!
        assertEquals(615, updated.occurredTime)
        assertEquals("receipts/2026-12/new.webp", updated.receiptPath)

        // 清除时间与收据（编辑表单移除收据 / 用户清空时间）
        assertTrue(useCase(id, draft(null, null)) is UpdateTxnUseCase.Result.Success)
        val cleared = db.txnDao().getById(id)!!
        assertNull(cleared.occurredTime)
        assertNull(cleared.receiptPath)
    }
}
