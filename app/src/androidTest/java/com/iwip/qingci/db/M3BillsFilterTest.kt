package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.dao.TxnWithRefs
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.BillGrouper
import com.iwip.qingci.domain.model.BillItem
import com.iwip.qingci.domain.model.BillSearchSummaryCalculator
import com.iwip.qingci.domain.model.BillsFilter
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

/**
 * M3 第五批设备测试（明细搜索与高级筛选，方案 6.2 / 6.11）：
 * - `TxnDao.observeFiltered` 跨月查询当前账本未删除流水，排序与月度明细一致；
 * - 关键词备注模糊匹配（ASCII 大小写不敏感）、`%` `_` 通配符被转义；
 * - 类型 / 分类 / 账户（同时命中转出与转入）/ 日期区间 / 金额区间（均闭区间）单选与组合条件；
 * - 回收站软删除流水与其他账本流水不进入结果；
 * - 结果列表经 `BillGrouper` 与 `BillSearchSummaryCalculator` 汇总：共 N 笔、支出扣退款、收入只算收入、转账不计。
 */
@RunWith(AndroidJUnit4::class)
class M3BillsFilterTest {

    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv

    private var expenseCat: Long = 0
    private var expenseCat2: Long = 0
    private var incomeCat: Long = 0
    private var account: Long = 0
    private var account2: Long = 0
    private var account2Name: String = ""

    private val ledgerId: Long = 1L
    private var clock: Long = 10_000L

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
        val expenseCats = categories.filter { it.type == CategoryType.EXPENSE }.sortedBy { it.sortOrder }
        val incomeCats = categories.filter { it.type == CategoryType.INCOME }.sortedBy { it.sortOrder }
        expenseCat = expenseCats[0].id
        expenseCat2 = expenseCats[1].id
        incomeCat = incomeCats[0].id
        val accounts = db.accountDao().observeActive(ledgerId).first().sortedBy { it.sortOrder }
        account = accounts[0].id
        account2 = accounts[1].id
        account2Name = accounts[1].name
    }

    @After
    fun tearDown() {
        settingsEnv.close()
        db.close()
    }

    private suspend fun insertTxn(
        type: TxnType = TxnType.EXPENSE,
        amount: Long = 1_000L,
        categoryId: Long? = expenseCat,
        accountId: Long = account,
        toAccountId: Long? = null,
        occurredOn: Long = 20_000L,
        occurredTime: Int? = null,
        note: String = "",
        ledger: Long = ledgerId,
        deletedAt: Long? = null,
        refundOfTxnId: Long? = null,
    ): Long {
        val created = clock++
        return db.txnDao().insert(
            TxnEntity(
                ledgerId = ledger,
                type = type,
                amount = amount,
                categoryId = categoryId,
                accountId = accountId,
                toAccountId = toAccountId,
                occurredOn = occurredOn,
                occurredTime = occurredTime,
                note = note,
                refundOfTxnId = refundOfTxnId,
                createdAt = created,
                updatedAt = created,
                deletedAt = deletedAt,
            ),
        )
    }

    private fun query(
        keyword: String = "",
        type: TxnType? = null,
        categoryId: Long? = null,
        accountId: Long? = null,
        startDay: Long? = null,
        endDay: Long? = null,
        minAmount: Long? = null,
        maxAmount: Long? = null,
        ledger: Long = ledgerId,
    ): List<TxnWithRefs> = runBlocking {
        db.txnDao().observeFiltered(
            ledgerId = ledger,
            keywordPattern = BillsFilter.likePattern(keyword),
            type = type?.key,
            categoryId = categoryId,
            accountId = accountId,
            startDay = startDay,
            endDay = endDay,
            minAmount = minAmount,
            maxAmount = maxAmount,
        ).first()
    }

    @Test
    fun noFilter_returnsActiveLedgerTxnsSortedByDayTimeCreatedDesc() = runBlocking {
        val a = insertTxn(occurredOn = 20_020L, occurredTime = null)
        val b = insertTxn(occurredOn = 20_020L, occurredTime = 500)
        val c = insertTxn(occurredOn = 20_020L, occurredTime = 700)
        val d = insertTxn(occurredOn = 20_010L, occurredTime = 900)
        // 回收站软删除与其他账本流水不返回
        insertTxn(occurredOn = 20_025L, deletedAt = 1L, note = "已删除")
        val otherLedger = db.ledgerDao().insert(LedgerEntity(name = "二号账本", sortOrder = 1, createdAt = 1L))
        insertTxn(occurredOn = 20_030L, ledger = otherLedger, note = "别的账本")

        val rows = query()
        assertEquals(listOf(c, b, a, d), rows.map { it.txn.id })
        // 跨月：不传任何日期条件也能查到所有月份的流水
        assertEquals(4, rows.size)
    }

    @Test
    fun keyword_matchesNoteCaseInsensitivelyAndEscapesWildcards() = runBlocking {
        insertTxn(note = "Lunch 午饭")
        insertTxn(note = "LUNCH with tea")
        insertTxn(note = "晚餐")
        insertTxn(note = "100% pure")
        insertTxn(note = "1000 pure")
        insertTxn(note = "a_b")
        insertTxn(note = "axb")

        assertEquals(2, query(keyword = " lunch ").size)
        assertEquals(1, query(keyword = "午饭").size)
        // % 与 _ 被转义，不作为通配符匹配
        val percent = query(keyword = "100%")
        assertEquals(1, percent.size)
        assertEquals("100% pure", percent.first().txn.note)
        val underscore = query(keyword = "a_b")
        assertEquals(1, underscore.size)
        assertEquals("a_b", underscore.first().txn.note)
        // 纯空白关键词不生效
        assertEquals(7, query(keyword = "   ").size)
        // 未命中
        assertTrue(query(keyword = "不存在").isEmpty())
    }

    @Test
    fun typeCategoryAndAccountFilters_selectMatchingTxns() = runBlocking {
        val expense = insertTxn(type = TxnType.EXPENSE, amount = 3_000L, categoryId = expenseCat, accountId = account)
        val expenseOtherCat = insertTxn(type = TxnType.EXPENSE, amount = 800L, categoryId = expenseCat2, accountId = account)
        val income = insertTxn(type = TxnType.INCOME, amount = 50_000L, categoryId = incomeCat, accountId = account2)
        val transfer = insertTxn(
            type = TxnType.TRANSFER,
            amount = 10_000L,
            categoryId = null,
            accountId = account,
            toAccountId = account2,
        )
        val refund = insertTxn(
            type = TxnType.REFUND,
            amount = 1_000L,
            categoryId = expenseCat,
            accountId = account,
            refundOfTxnId = expense,
        )
        insertTxn(type = TxnType.EXPENSE, amount = 999L, categoryId = expenseCat, accountId = account, deletedAt = 1L)

        assertEquals(listOf(expense), query(type = TxnType.EXPENSE, categoryId = expenseCat, accountId = account).map { it.txn.id })
        assertEquals(listOf(income), query(type = TxnType.INCOME).map { it.txn.id })
        assertEquals(listOf(transfer), query(type = TxnType.TRANSFER).map { it.txn.id })
        assertEquals(listOf(refund), query(type = TxnType.REFUND).map { it.txn.id })
        // 分类条件：支出分类 1 命中支出与同分类退款，不含另外分类的支出与转账（无分类）
        assertEquals(setOf(expense, refund), query(categoryId = expenseCat).map { it.txn.id }.toSet())
        assertEquals(listOf(expenseOtherCat), query(categoryId = expenseCat2).map { it.txn.id })
        // 账户条件同时命中转出与转入账户：
        // account：支出、跨分类支出、转账（转出）、退款 = 4；account2：收入、转账（转入）= 2
        assertEquals(
            setOf(expense, expenseOtherCat, transfer, refund),
            query(accountId = account).map { it.txn.id }.toSet(),
        )
        assertEquals(setOf(income, transfer), query(accountId = account2).map { it.txn.id }.toSet())
        // 结果联查分类与账户名称
        val refundRow = query(type = TxnType.REFUND).first()
        assertEquals(expenseCat, refundRow.txn.categoryId)
        assertEquals(account2Name, query(accountId = account2, type = TxnType.INCOME).first().accountName)
    }

    @Test
    fun dateAndAmountRanges_areInclusiveAndCombinable() = runBlocking {
        val old = insertTxn(occurredOn = 20_010L, amount = 100L)
        val mid = insertTxn(occurredOn = 20_015L, amount = 500L)
        val recent = insertTxn(occurredOn = 20_020L, amount = 2_000L)

        // 日期闭区间（含边界）
        assertEquals(setOf(mid, recent), query(startDay = 20_015L, endDay = 20_020L).map { it.txn.id }.toSet())
        assertEquals(setOf(old, mid), query(endDay = 20_015L).map { it.txn.id }.toSet())
        assertEquals(listOf(recent), query(startDay = 20_020L).map { it.txn.id })
        // 金额闭区间（含边界）
        assertEquals(setOf(mid, recent), query(minAmount = 500L, maxAmount = 2_000L).map { it.txn.id }.toSet())
        assertEquals(listOf(recent), query(minAmount = 2_000L).map { it.txn.id })
        assertEquals(listOf(old), query(maxAmount = 100L).map { it.txn.id })
        // 日期 + 金额组合
        assertEquals(setOf(mid), query(startDay = 20_010L, endDay = 20_015L, minAmount = 500L).map { it.txn.id }.toSet())
        assertEquals(emptyList<Long>(), query(startDay = 20_015L, endDay = 20_020L, maxAmount = 100L).map { it.txn.id })
        assertEquals(3, query().size)
    }

    @Test
    fun combinedConditions_narrowResults() = runBlocking {
        val target = insertTxn(
            occurredOn = 20_015L,
            amount = 2_500L,
            categoryId = expenseCat,
            accountId = account,
            note = "午饭 公司楼下",
        )
        insertTxn(occurredOn = 20_015L, amount = 2_500L, categoryId = expenseCat, accountId = account, note = "晚饭")
        insertTxn(occurredOn = 20_015L, amount = 2_500L, categoryId = expenseCat2, accountId = account, note = "午饭 外卖")
        insertTxn(occurredOn = 20_015L, amount = 2_500L, categoryId = expenseCat, accountId = account2, note = "午饭 请客")
        insertTxn(occurredOn = 20_001L, amount = 2_500L, categoryId = expenseCat, accountId = account, note = "午饭 上月")
        insertTxn(occurredOn = 20_015L, amount = 9_900L, categoryId = expenseCat, accountId = account, note = "午饭 大餐")

        val rows = query(
            keyword = "午饭",
            type = TxnType.EXPENSE,
            categoryId = expenseCat,
            accountId = account,
            startDay = 20_010L,
            endDay = 20_020L,
            minAmount = 1_000L,
            maxAmount = 5_000L,
        )
        assertEquals(listOf(target), rows.map { it.txn.id })

        // 放宽任一条件都会多出结果
        assertEquals(2, query(keyword = "午饭", categoryId = expenseCat, accountId = account, startDay = 20_010L, endDay = 20_020L).size)
        assertEquals(3, query(keyword = "午饭", accountId = account, startDay = 20_010L, endDay = 20_020L, maxAmount = 5_000L).size)
    }

    @Test
    fun filteredRows_summarizeWithRefundOffsettingExpense() = runBlocking {
        val expense = insertTxn(
            type = TxnType.EXPENSE,
            amount = 3_000L,
            categoryId = expenseCat,
            accountId = account,
            occurredOn = 20_015L,
            occurredTime = 600,
            note = "午饭",
        )
        insertTxn(
            type = TxnType.REFUND,
            amount = 1_000L,
            categoryId = expenseCat,
            accountId = account,
            occurredOn = 20_015L,
            occurredTime = 700,
            refundOfTxnId = expense,
            note = "退款",
        )
        insertTxn(
            type = TxnType.INCOME,
            amount = 50_000L,
            categoryId = incomeCat,
            accountId = account2,
            occurredOn = 20_020L,
            note = "午饭补贴",
        )
        insertTxn(
            type = TxnType.TRANSFER,
            amount = 2_000L,
            categoryId = null,
            accountId = account,
            toAccountId = account2,
            occurredOn = 20_020L,
            note = "午饭转账",
        )

        val rows = query(keyword = "午饭")
        assertEquals(4, rows.size)
        val items = rows.map { row ->
            BillItem(
                id = row.txn.id,
                type = row.txn.type,
                amount = row.txn.amount,
                categoryName = row.categoryName,
                categoryIcon = row.categoryIcon,
                categoryColor = row.categoryColor,
                accountName = row.accountName,
                toAccountName = row.toAccountName,
                occurredOn = row.txn.occurredOn,
                occurredTime = row.txn.occurredTime,
                note = row.txn.note,
            )
        }
        val groups = BillGrouper.group(items)
        // 按日倒序：20_020 在前（收入 + 转账），20_015 在后（支出 + 退款）
        assertEquals(listOf(20_020L, 20_015L), groups.map { it.epochDay })
        assertEquals(50_000L, groups[0].incomeTotal)
        assertEquals(0L, groups[0].expenseTotal)
        // 支出 - 退款 = 3000 - 1000 = 2000；退款不进收入
        assertEquals(2_000L, groups[1].expenseTotal)
        assertEquals(0L, groups[1].incomeTotal)

        val summary = BillSearchSummaryCalculator.fromGroups(groups)
        assertEquals(4, summary.count)
        assertEquals(2_000L, summary.expenseTotal)
        assertEquals(50_000L, summary.incomeTotal)
        assertEquals(48_000L, summary.balance)

        // 无匹配结果时汇总为 0
        val emptySummary = BillSearchSummaryCalculator.fromGroups(BillGrouper.group(emptyList()))
        assertEquals(0, emptySummary.count)
        assertEquals(0L, emptySummary.expenseTotal)
        assertEquals(0L, emptySummary.incomeTotal)
    }
}
