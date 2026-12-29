package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M1 数据层测试（设备 / 模拟器上运行）：
 * 引导勾选账户建库、账户+余额联查、最近常用分类加权、软删除与撤销。
 */
@RunWith(AndroidJUnit4::class)
class M1DaoTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun completeOnboarding_createsOnlySelectedAccounts_withContinuousSortOrder() = runBlocking {
        val seeder = DatabaseSeeder(db)

        // 只选「现金」「支付宝」「信用卡」（下标 0, 2, 4）
        assertTrue(seeder.completeOnboarding(setOf(0, 2, 4)))
        // 幂等：第二次返回 false 且不重复写入
        assertFalse(seeder.completeOnboarding(setOf(0, 2, 4)))

        assertEquals(1, db.ledgerDao().count())
        assertEquals(21, db.categoryDao().count())
        val accounts = db.accountDao().observeActiveWithBalance(ledgerId = 1L).first()
        assertEquals(listOf("现金", "支付宝", "信用卡"), accounts.map { it.account.name })
        // sort_order 重新连续排列
        assertEquals(listOf(0, 1, 2), accounts.map { it.account.sortOrder })
        // 尚无流水：余额均为 0
        assertTrue(accounts.all { it.balance == 0L })
    }

    @Test
    fun completeOnboarding_withEmptySelection_fallsBackToAllDefaultAccounts() = runBlocking {
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        assertEquals(5, db.accountDao().count())
    }

    @Test
    fun activeAccountsWithBalance_reflectsTransactions() = runBlocking {
        DatabaseSeeder(db).completeOnboarding(setOf(0, 4))
        val today = 20_800L
        val now = System.currentTimeMillis()
        // 现金支出 30 元
        db.txnDao().insert(
            TxnEntity(ledgerId = 1, type = TxnType.EXPENSE, amount = 3000, categoryId = 1, accountId = 1, occurredOn = today, createdAt = now, updatedAt = now),
        )
        val accounts = db.accountDao().observeActiveWithBalance(1L).first()
        assertEquals(-3000L, accounts.first { it.account.name == "现金" }.balance)
        assertEquals(0L, accounts.first { it.account.name == "信用卡" }.balance)
    }

    @Test
    fun recentCategories_weightsLast30DaysHigherThanOlder_rowsSortedByScore() = runBlocking {
        DatabaseSeeder(db).completeOnboarding(emptySet())
        val today = 20_800L
        val now = System.currentTimeMillis()
        fun txn(categoryId: Long, day: Long) = TxnEntity(
            ledgerId = 1, type = TxnType.EXPENSE, amount = 1000, categoryId = categoryId,
            accountId = 1, occurredOn = day, createdAt = now, updatedAt = now,
        )
        // 分类 2：近 30 天 1 笔 → 3 分；分类 1：40 天前 2 笔 → 2 分；分类 3：近 30 天 1 笔 → 3 分（同日但更早）
        db.txnDao().insert(txn(categoryId = 2, day = today))
        db.txnDao().insert(txn(categoryId = 3, day = today - 5))
        db.txnDao().insert(txn(categoryId = 1, day = today - 40))
        db.txnDao().insert(txn(categoryId = 1, day = today - 50))
        // 超过 90 天窗口：不计入
        db.txnDao().insert(txn(categoryId = 4, day = today - 100))

        val rows = db.txnDao().observeRecentCategories(
            ledgerId = 1,
            fromDay = today - 89,
            recentFromDay = today - 29,
            toDay = today,
        ).first()
        assertEquals(3, rows.size)
        assertEquals(setOf(2L, 3L, 1L), rows.map { it.categoryId }.toSet())
        assertEquals(3, rows.first { it.categoryId == 2L }.score)
        assertEquals(3, rows.first { it.categoryId == 3L }.score)
        assertEquals(2, rows.first { it.categoryId == 1L }.score)
        // 同为 3 分时最近发生（occurred_on 更大）的排前
        assertEquals(2L, rows.first().categoryId)
    }

    @Test
    fun softDeleteAndRestore_excludeAndRecoverFromSummary() = runBlocking {
        DatabaseSeeder(db).completeOnboarding(emptySet())
        val today = 20_800L
        val now = System.currentTimeMillis()
        val id = db.txnDao().insert(
            TxnEntity(ledgerId = 1, type = TxnType.EXPENSE, amount = 2500, categoryId = 1, accountId = 1, occurredOn = today, createdAt = now, updatedAt = now),
        )
        assertEquals(1, db.txnDao().observeMonthSummary(1, today, today).first().txnCount)

        // 软删除：统计排除、余额归零；重复软删除不命中
        assertEquals(1, db.txnDao().softDelete(id, now + 1))
        assertEquals(0, db.txnDao().softDelete(id, now + 2))
        val afterDelete = db.txnDao().observeMonthSummary(1, today, today).first()
        assertEquals(0, afterDelete.txnCount)
        assertEquals(0L, afterDelete.expenseTotal)
        assertEquals(0L, db.accountDao().observeBalance(1).first())

        // 撤销（恢复）
        assertEquals(1, db.txnDao().restore(id, now + 3))
        assertEquals(0, db.txnDao().restore(id, now + 4))
        val restored = db.txnDao().observeMonthSummary(1, today, today).first()
        assertEquals(1, restored.txnCount)
        assertEquals(2500L, restored.expenseTotal)
        assertEquals(-2500L, db.accountDao().observeBalance(1).first())
    }
}
