package com.iwip.qingci.db

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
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

/**
 * 数据库结构测试（设备 / 模拟器上运行）：
 * 种子数据幂等、部分唯一索引（周期流水）、表达式唯一索引（预算作用域）、
 * 余额视图 / 净资产 / 退款冲减口径、外键 RESTRICT。
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {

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

    private suspend fun seed() = DatabaseSeeder(db).seedIfEmpty()

    private fun indexSql(name: String): String? =
        db.openHelper.readableDatabase
            .query("SELECT sql FROM sqlite_master WHERE type = 'index' AND name = ?", arrayOf(name))
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun assertConstraintViolation(block: () -> Unit) {
        var failed = false
        try {
            block()
        } catch (e: SQLiteConstraintException) {
            failed = true
        }
        assertTrue("应触发 SQLite 约束冲突", failed)
    }

    // ---------- 种子数据 ----------

    @Test
    fun seeder_writesDefaultLedgerAccountsAndCategories_idempotently() = runBlocking {
        seed()
        seed() // 重复调用不应重复写入

        assertEquals(1, db.ledgerDao().count())
        assertEquals(5, db.accountDao().count())
        assertEquals(21, db.categoryDao().count())

        val ledger = db.ledgerDao().getAllRows().first()
        assertNotNull(ledger)
        assertEquals("日常账本", ledger!!.name)
        assertTrue(ledger.isDefault)
        assertFalse(ledger.archived)

        val expense = db.categoryDao().observeByType(CategoryType.EXPENSE).first()
        val income = db.categoryDao().observeByType(CategoryType.INCOME).first()
        assertEquals(14, expense.size)
        assertEquals(7, income.size)
        assertEquals("餐饮", expense.first().name)
        assertEquals("工资", income.first().name)
    }

    // ---------- 特殊索引 ----------

    @Test
    fun partialAndExpressionIndexes_haveRealDefinitionsInDatabase() = runBlocking {
        seed() // 首次访问触发建库与 Callback

        val partial = indexSql(AppDatabase.INDEX_TXN_RECURRING_ACTIVE)
        assertNotNull("缺少部分唯一索引 idx_txn_recurring_active", partial)
        assertTrue(partial!!.contains("WHERE", ignoreCase = true))
        assertTrue(partial.contains("deleted_at IS NULL"))
        assertTrue(partial.contains("recurring_rule_id IS NOT NULL"))

        val scope = indexSql(AppDatabase.INDEX_BUDGET_SCOPE)
        assertNotNull("缺少表达式唯一索引 idx_budget_scope", scope)
        assertTrue(scope!!.contains("IFNULL(category_id, 0)", ignoreCase = true))

        val stats = indexSql("idx_txn_stats")
        assertNotNull("缺少复合索引 idx_txn_stats", stats)
        assertTrue(stats!!.contains("ledger_id"))

        val viewSql = db.openHelper.readableDatabase
            .query("SELECT sql FROM sqlite_master WHERE type = 'view' AND name = ?", arrayOf(AppDatabase.VIEW_ACCOUNT_BALANCE))
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        assertNotNull("缺少余额视图 v_account_balance", viewSql)
    }

    @Test
    fun partialUniqueIndex_blocksSecondActiveTxn_butAllowsSoftDeletedOnes() = runBlocking {
        seed()
        val today = 20_000L
        val now = System.currentTimeMillis()
        val ruleId = db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = 1,
                type = TxnType.EXPENSE,
                amount = 1000,
                categoryId = 1,
                accountId = 1,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = today,
                nextRunOn = today,
            ),
        )

        fun txn(deletedAt: Long? = null) = TxnEntity(
            ledgerId = 1,
            type = TxnType.EXPENSE,
            amount = 1000,
            categoryId = 1,
            accountId = 1,
            occurredOn = today,
            recurringRuleId = ruleId,
            createdAt = now,
            updatedAt = now,
            deletedAt = deletedAt,
        )

        // 第一条活跃流水
        val firstId = db.txnDao().insert(txn())

        // 活跃重复 -> 被部分唯一索引拒绝
        assertConstraintViolation { runBlocking { db.txnDao().insert(txn()) } }

        // 软删除第一条后：同规则同日允许重新生成一条活跃流水
        db.openHelper.writableDatabase.execSQL(
            "UPDATE txn SET deleted_at = ? WHERE id = ?",
            arrayOf(now, firstId),
        )
        db.txnDao().insert(txn())

        // 已删除行的重复不受约束（可并存多条软删除）
        db.txnDao().insert(txn(deletedAt = now))

        // 现在已有一条活跃 + 两条已删除；再来一条活跃仍被拒绝
        assertConstraintViolation { runBlocking { db.txnDao().insert(txn()) } }
        assertEquals(3, db.txnDao().count())

        // 非周期流水（recurring_rule_id 为空）不受该索引约束
        db.txnDao().insert(txn(deletedAt = null).copy(recurringRuleId = null))
        db.txnDao().insert(txn(deletedAt = null).copy(recurringRuleId = null))
        assertEquals(5, db.txnDao().count())
    }

    @Test
    fun budgetScopeIndex_blocksDuplicatesPerLedgerCategoryPeriod() = runBlocking {
        seed()
        val from = 20_000L

        // 同一账本：1 个总预算 + 每个分类各 1 个
        val totalId = db.budgetDao().insert(BudgetEntity(ledgerId = 1, categoryId = null, amount = 100_000, effectiveFrom = from))
        val c1 = db.budgetDao().insert(BudgetEntity(ledgerId = 1, categoryId = 1, amount = 50_000, effectiveFrom = from))
        val c2 = db.budgetDao().insert(BudgetEntity(ledgerId = 1, categoryId = 2, amount = 30_000, effectiveFrom = from))
        assertTrue(totalId != c1 && c1 != c2)

        // 重复的总预算（NULL 视作同一作用域）
        assertConstraintViolation {
            runBlocking { db.budgetDao().insert(BudgetEntity(ledgerId = 1, categoryId = null, amount = 1, effectiveFrom = from)) }
        }
        // 重复的分类预算
        assertConstraintViolation {
            runBlocking { db.budgetDao().insert(BudgetEntity(ledgerId = 1, categoryId = 1, amount = 1, effectiveFrom = from)) }
        }
        // 全部预算唯一（分类 1 预算存在时，总额预算仍可单独存在）
        assertEquals(3, db.budgetDao().count())
    }

    // ---------- 余额视图 / 净资产 / 统计口径 ----------

    @Test
    fun balanceView_netAssetsAndMonthSummary_followRefundAndTransferRules() = runBlocking {
        seed()
        val today = 20_000L
        val now = System.currentTimeMillis()
        val dbRaw = db.openHelper.writableDatabase

        // 信用卡期初欠款 2000 元（负债为负）
        dbRaw.execSQL("UPDATE account SET initial_balance = -200000 WHERE id = 5")

        // 支出 50 元（现金）；收入 8000 元（储蓄卡）；转账 1000 元（储蓄卡 -> 微信钱包）
        val expenseId = db.txnDao().insert(
            TxnEntity(ledgerId = 1, type = TxnType.EXPENSE, amount = 5000, categoryId = 1, accountId = 1, occurredOn = today, createdAt = now, updatedAt = now),
        )
        db.txnDao().insert(
            TxnEntity(ledgerId = 1, type = TxnType.INCOME, amount = 800_000, categoryId = 15, accountId = 4, occurredOn = today, createdAt = now, updatedAt = now),
        )
        db.txnDao().insert(
            TxnEntity(ledgerId = 1, type = TxnType.TRANSFER, amount = 100_000, categoryId = null, accountId = 4, toAccountId = 2, occurredOn = today, createdAt = now, updatedAt = now),
        )
        // 退款 20 元到现金（原支出餐饮）
        val refundId = db.txnDao().insert(
            TxnEntity(ledgerId = 1, type = TxnType.REFUND, amount = 2000, categoryId = 1, accountId = 1, occurredOn = today, refundOfTxnId = expenseId, createdAt = now, updatedAt = now),
        )

        // 现金：-50 + 20 = -30 元；储蓄卡：+8000 - 1000 = 7000 元；微信：+1000 元；信用卡：-2000 元
        assertEquals(-3000L, db.accountDao().observeBalance(1).first())
        assertEquals(100_000L, db.accountDao().observeBalance(2).first())
        assertEquals(700_000L, db.accountDao().observeBalance(4).first())
        assertEquals(-200_000L, db.accountDao().observeBalance(5).first())

        // 净资产 = -3000 + 100000 + 0 + 700000 - 200000 = 597000
        assertEquals(597_000L, db.accountDao().observeNetAssets(1).first())

        // 月度汇总：支出 = 50 - 20 = 30 元；收入 8000 元（退款不进收入）；4 笔
        val summary = db.txnDao().observeMonthSummary(1, today, today).first()
        assertEquals(3000L, summary.expenseTotal)
        assertEquals(800_000L, summary.incomeTotal)
        assertEquals(4, summary.txnCount)

        // 软删除退款后：支出恢复 50 元、现金 -50 元、净资产 595000、笔数 3
        dbRaw.execSQL("UPDATE txn SET deleted_at = ? WHERE id = ?", arrayOf(now, refundId))
        assertEquals(5000L, db.txnDao().observeMonthSummary(1, today, today).first().expenseTotal)
        assertEquals(-5000L, db.accountDao().observeBalance(1).first())
        assertEquals(595_000L, db.accountDao().observeNetAssets(1).first())
        assertEquals(3, db.txnDao().observeMonthSummary(1, today, today).first().txnCount)
    }

    // ---------- 外键 ----------

    @Test
    fun foreignKeys_restrictDeletingReferencedLedger() = runBlocking {
        seed()
        assertConstraintViolation {
            db.openHelper.writableDatabase.execSQL("DELETE FROM ledger WHERE id = 1")
        }
        assertEquals(1, db.ledgerDao().count())
    }
}
