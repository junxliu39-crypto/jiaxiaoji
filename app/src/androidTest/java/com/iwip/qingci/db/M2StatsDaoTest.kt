package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

/**
 * M2 统计数据层测试（设备 / 模拟器）：
 * 每日 / 分类聚合的退款冲减与转账排除、软删除排除、下钻按口径 / 分类 / 区间过滤、账本隔离。
 */
@RunWith(AndroidJUnit4::class)
class M2StatsDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var refs: Refs

    private class Refs(
        val expenseCat1: Long,
        val expenseCat2: Long,
        val incomeCat: Long,
        val account1: Long,
        val account2: Long,
    )

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        val categories = db.categoryDao().observeAll().first()
        val expense = categories.filter { it.type == CategoryType.EXPENSE }
        val income = categories.first { it.type == CategoryType.INCOME }
        val accounts = db.accountDao().observeActive(1L).first().map { it.id }
        refs = Refs(
            expenseCat1 = expense[0].id,
            expenseCat2 = expense[1].id,
            incomeCat = income.id,
            account1 = accounts[0],
            account2 = accounts[1],
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun insertTxn(
        type: TxnType,
        amount: Long,
        day: Long,
        categoryId: Long? = null,
        accountId: Long = refs.account1,
        toAccountId: Long? = null,
        deletedAt: Long? = null,
        ledgerId: Long = 1L,
    ): Long = db.txnDao().insert(
        TxnEntity(
            ledgerId = ledgerId,
            type = type,
            amount = amount,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = toAccountId,
            occurredOn = day,
            createdAt = 100L,
            updatedAt = 100L,
            deletedAt = deletedAt,
        ),
    )

    @Test
    fun dailyAndCategoryAggregates_applyRefundOffset_andExcludeDeletedAndTransfer() = runBlocking {
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay()
        val dec15 = LocalDate.of(2026, 12, 15).toEpochDay()
        val dec20 = LocalDate.of(2026, 12, 20).toEpochDay()
        val range = DateUtil.monthRange(YearMonth.of(2026, 12))

        insertTxn(TxnType.EXPENSE, 10000, dec1, refs.expenseCat1)
        insertTxn(TxnType.REFUND, 2500, dec1, refs.expenseCat1)
        insertTxn(TxnType.EXPENSE, 5000, dec1, refs.expenseCat2)
        insertTxn(TxnType.INCOME, 30000, dec1, refs.incomeCat)
        insertTxn(TxnType.TRANSFER, 7000, dec1, categoryId = null, toAccountId = refs.account2)
        insertTxn(TxnType.EXPENSE, 9999, dec20, refs.expenseCat1, deletedAt = 500L)
        insertTxn(TxnType.REFUND, 100, dec20, refs.expenseCat1, deletedAt = 500L)
        insertTxn(TxnType.EXPENSE, 2000, dec15, refs.expenseCat1)

        val daily = db.txnDao().observeStatsDaily(1L, range.first, range.last).first()
        assertEquals(2, daily.size)
        assertEquals(dec1, daily[0].epochDay)
        // 支出 = 10000 − 2500 + 5000；转账不计入
        assertEquals(12500L, daily[0].expenseAmount)
        assertEquals(30000L, daily[0].incomeAmount)
        assertEquals(3, daily[0].expenseCount)
        assertEquals(1, daily[0].incomeCount)
        assertEquals(dec15, daily[1].epochDay)
        assertEquals(2000L, daily[1].expenseAmount)
        assertEquals(1, daily[1].expenseCount)
        assertEquals(0, daily[1].incomeCount)
        // 12 月 20 日只有回收站流水 → 不出现
        assertTrue(daily.none { it.epochDay == dec20 })

        val categories = db.txnDao().observeStatsCategories(1L, range.first, range.last).first()
        // 转账流水（category_id 为 null 且口径为 0）被 HAVING 排除
        assertTrue(categories.none { it.categoryId == null })
        val byId = categories.associateBy { it.categoryId }
        val cat1 = byId.getValue(refs.expenseCat1)
        assertEquals(9500L, cat1.expenseAmount)
        assertEquals(0L, cat1.incomeAmount)
        assertEquals(3, cat1.expenseCount)
        assertEquals(0, cat1.incomeCount)
        val cat2 = byId.getValue(refs.expenseCat2)
        assertEquals(5000L, cat2.expenseAmount)
        assertEquals(1, cat2.expenseCount)
        val income = byId.getValue(refs.incomeCat)
        assertEquals(0L, income.expenseAmount)
        assertEquals(30000L, income.incomeAmount)
        assertEquals(0, income.expenseCount)
        assertEquals(1, income.incomeCount)
    }

    @Test
    fun drill_filtersByMetricCategoryAndRange() = runBlocking {
        val nov30 = LocalDate.of(2026, 11, 30).toEpochDay()
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay()
        val dec15 = LocalDate.of(2026, 12, 15).toEpochDay()
        val dec20 = LocalDate.of(2026, 12, 20).toEpochDay()
        val jan1 = LocalDate.of(2027, 1, 1).toEpochDay()
        val range = DateUtil.monthRange(YearMonth.of(2026, 12))

        val outNov = insertTxn(TxnType.EXPENSE, 1111, nov30, refs.expenseCat1)
        val decExpense1 = insertTxn(TxnType.EXPENSE, 10000, dec1, refs.expenseCat1)
        val decRefund1 = insertTxn(TxnType.REFUND, 2500, dec1, refs.expenseCat1)
        val decIncome = insertTxn(TxnType.INCOME, 30000, dec1, refs.incomeCat)
        val decTransfer = insertTxn(TxnType.TRANSFER, 7000, dec1, categoryId = null, toAccountId = refs.account2)
        val decExpense2 = insertTxn(TxnType.EXPENSE, 5000, dec15, refs.expenseCat2)
        val decDeleted = insertTxn(TxnType.EXPENSE, 9999, dec20, refs.expenseCat1, deletedAt = 500L)
        val outJan = insertTxn(TxnType.EXPENSE, 2222, jan1, refs.expenseCat1)

        val expenseAll = db.txnDao().observeStatsDrill(1L, range.first, range.last, "expense", null).first()
        assertEquals(
            setOf(decExpense1, decRefund1, decExpense2),
            expenseAll.map { it.txn.id }.toSet(),
        )
        // 明细排序：日期倒序（12-15 在前）
        assertEquals(decExpense2, expenseAll.first().txn.id)
        // 联查字段可用（分类名来自分类表）
        assertEquals(
            db.categoryDao().getById(refs.expenseCat1)!!.name,
            expenseAll.first { it.txn.id == decExpense1 }.categoryName,
        )
        assertTrue(expenseAll.none { it.txn.id == decTransfer || it.txn.id == decIncome || it.txn.id == decDeleted })
        assertTrue(expenseAll.none { it.txn.id == outNov || it.txn.id == outJan })

        val cat1Expense = db.txnDao().observeStatsDrill(1L, range.first, range.last, "expense", refs.expenseCat1).first()
        assertEquals(setOf(decExpense1, decRefund1), cat1Expense.map { it.txn.id }.toSet())

        val incomeOnly = db.txnDao().observeStatsDrill(1L, range.first, range.last, "income", null).first()
        assertEquals(listOf(decIncome), incomeOnly.map { it.txn.id })
        assertEquals(TxnType.INCOME, incomeOnly.single().txn.type)

        val incomeWrongCat = db.txnDao().observeStatsDrill(1L, range.first, range.last, "income", refs.expenseCat1).first()
        assertTrue(incomeWrongCat.isEmpty())

        val cat2Expense = db.txnDao().observeStatsDrill(1L, range.first, range.last, "expense", refs.expenseCat2).first()
        assertEquals(listOf(decExpense2), cat2Expense.map { it.txn.id })
    }

    @Test
    fun statsQueries_respectYearRangeAndLedgerIsolation() = runBlocking {
        val year = DateUtil.yearRange(2026)
        val dec31Prev = LocalDate.of(2025, 12, 31).toEpochDay()
        val jan1 = LocalDate.of(2026, 1, 1).toEpochDay()
        val jun1 = LocalDate.of(2026, 6, 1).toEpochDay()
        val dec31 = LocalDate.of(2026, 12, 31).toEpochDay()
        val jan1Next = LocalDate.of(2027, 1, 1).toEpochDay()

        insertTxn(TxnType.EXPENSE, 1000, jan1, refs.expenseCat1)
        insertTxn(TxnType.EXPENSE, 2000, dec31, refs.expenseCat1)
        insertTxn(TxnType.EXPENSE, 3000, dec31Prev, refs.expenseCat1)
        insertTxn(TxnType.EXPENSE, 4000, jan1Next, refs.expenseCat1)

        val otherLedgerId = db.ledgerDao().insert(LedgerEntity(name = "备用账本", createdAt = 1L))
        val otherAccountId = db.accountDao().insert(
            db.accountDao().getById(refs.account1)!!.copy(id = 0, ledgerId = otherLedgerId, name = "备用现金"),
        )
        insertTxn(
            TxnType.EXPENSE,
            5000,
            jun1,
            categoryId = refs.expenseCat1,
            accountId = otherAccountId,
            ledgerId = otherLedgerId,
        )

        val daily = db.txnDao().observeStatsDaily(1L, year.first, year.last).first()
        assertEquals(listOf(jan1, dec31), daily.map { it.epochDay })
        assertEquals(3000L, daily.sumOf { it.expenseAmount })
        assertEquals(2, daily.sumOf { it.expenseCount })

        val categories = db.txnDao().observeStatsCategories(1L, year.first, year.last).first()
        assertEquals(1, categories.size)
        assertEquals(3000L, categories.single().expenseAmount)
        assertEquals(2, categories.single().expenseCount)

        val otherDaily = db.txnDao().observeStatsDaily(otherLedgerId, year.first, year.last).first()
        assertEquals(listOf(jun1), otherDaily.map { it.epochDay })
        assertEquals(5000L, otherDaily.single().expenseAmount)

        val otherDrill = db.txnDao().observeStatsDrill(otherLedgerId, year.first, year.last, "expense", null).first()
        assertEquals(1, otherDrill.size)
        assertEquals(5000L, otherDrill.single().txn.amount)
    }
}
