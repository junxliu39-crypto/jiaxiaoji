package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.BudgetCalculator
import com.iwip.qingci.domain.model.BudgetCategoryInfo
import com.iwip.qingci.domain.model.BudgetLevel
import com.iwip.qingci.domain.model.BudgetRecord
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.StatsCategoryAmount
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.ArchiveCategoryResult
import com.iwip.qingci.domain.usecase.ArchiveCategoryUseCase
import com.iwip.qingci.domain.usecase.DeleteBudgetResult
import com.iwip.qingci.domain.usecase.DeleteBudgetUseCase
import com.iwip.qingci.domain.usecase.RestoreCategoryUseCase
import com.iwip.qingci.domain.usecase.SaveBudgetResult
import com.iwip.qingci.domain.usecase.SaveBudgetUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

/**
 * M2 预算数据层测试（设备 / 模拟器）：
 * 保存预算的金额 / 分类校验、同一作用域唯一行复用与停用行重新启用、修改与删除、
 * 以及与统计同一口径（支出 − 退款、排除上月 / 收入 / 转账 / 软删除）联调计算预算进度。
 */
@RunWith(AndroidJUnit4::class)
class M2BudgetTest {

    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        settingsEnv = TestSettingsEnv(context, db.ledgerDao())
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
    }

    @After
    fun tearDown() {
        settingsEnv.close()
        db.close()
    }

    private suspend fun insertTxn(
        type: TxnType,
        amount: Long,
        day: Long,
        categoryId: Long?,
        accountId: Long,
        toAccountId: Long? = null,
    ): Long = db.txnDao().insert(
        TxnEntity(
            ledgerId = 1L,
            type = type,
            amount = amount,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = toAccountId,
            occurredOn = day,
            createdAt = 100L,
            updatedAt = 100L,
        ),
    )

    @Test
    fun saveBudget_validatesAmountAndScope_andReusesUniqueRow() = runBlocking {
        val save = SaveBudgetUseCase(db, settingsEnv.ledgerRepository)
        val monthStart = DateUtil.monthRange(YearMonth.of(2026, 12)).first
        val categories = db.categoryDao().observeAll().first()
        val expense = categories.filter { it.type == CategoryType.EXPENSE }
        val income = categories.first { it.type == CategoryType.INCOME }

        // 额度校验：0 / 负数 / 超上限
        assertEquals(SaveBudgetResult.Invalid(SaveBudgetResult.Error.INVALID_AMOUNT), save(null, null, 0L, monthStart))
        assertEquals(SaveBudgetResult.Invalid(SaveBudgetResult.Error.INVALID_AMOUNT), save(null, null, -100L, monthStart))
        assertEquals(
            SaveBudgetResult.Invalid(SaveBudgetResult.Error.INVALID_AMOUNT),
            save(null, null, Money.MAX_CENTS + 1, monthStart),
        )

        // 分类校验：收入分类 / 不存在的分类
        assertEquals(
            SaveBudgetResult.Invalid(SaveBudgetResult.Error.CATEGORY_INVALID),
            save(null, income.id, 10_000L, monthStart),
        )
        assertEquals(
            SaveBudgetResult.Invalid(SaveBudgetResult.Error.CATEGORY_INVALID),
            save(null, 999_999L, 10_000L, monthStart),
        )

        // 新建总预算
        val totalId = (save(null, null, 400_000L, monthStart) as SaveBudgetResult.Saved).id
        val total = db.budgetDao().getById(totalId)!!
        assertEquals(1L, total.ledgerId)
        assertNull(total.categoryId)
        assertEquals("monthly", total.period)
        assertEquals(400_000L, total.amount)
        assertEquals(monthStart, total.effectiveFrom)
        assertTrue(total.enabled)

        // 同一作用域再次保存（不传 budgetId）：复用同一行，只改额度，不新增行
        val again = save(null, null, 350_000L, monthStart) as SaveBudgetResult.Saved
        assertEquals(totalId, again.id)
        assertEquals(1, db.budgetDao().count())
        assertEquals(350_000L, db.budgetDao().getById(totalId)!!.amount)

        // 通过 budgetId 修改额度：保持 effectiveFrom 与作用域
        val edited = save(totalId, null, 500_000L, monthStart + 15) as SaveBudgetResult.Saved
        assertEquals(totalId, edited.id)
        val afterEdit = db.budgetDao().getById(totalId)!!
        assertEquals(500_000L, afterEdit.amount)
        assertEquals(monthStart, afterEdit.effectiveFrom)

        // 修改不存在的预算
        assertEquals(
            SaveBudgetResult.Invalid(SaveBudgetResult.Error.NOT_FOUND),
            save(987_654L, null, 10_000L, monthStart),
        )

        // 分类预算（未归档支出分类）
        val foodId = expense[0].id
        val categoryBudgetId = (save(null, foodId, 80_000L, monthStart) as SaveBudgetResult.Saved).id
        assertEquals(foodId, db.budgetDao().getById(categoryBudgetId)!!.categoryId)
        assertEquals(2, db.budgetDao().count())

        // 已归档分类不可新设预算
        val archivedCategoryId = expense[1].id
        assertTrue(ArchiveCategoryUseCase(db)(archivedCategoryId) is ArchiveCategoryResult.Archived)
        assertEquals(
            SaveBudgetResult.Invalid(SaveBudgetResult.Error.CATEGORY_INVALID),
            save(null, archivedCategoryId, 30_000L, monthStart),
        )
        assertEquals(2, db.budgetDao().count())
    }

    @Test
    fun disabledBudget_afterCategoryArchive_isReEnabledByReAddingAfterRestore() = runBlocking {
        val save = SaveBudgetUseCase(db, settingsEnv.ledgerRepository)
        val monthStart = DateUtil.monthRange(YearMonth.of(2026, 12)).first
        val food = db.categoryDao().observeAll().first().first { it.type == CategoryType.EXPENSE }
        val id = (save(null, food.id, 50_000L, monthStart) as SaveBudgetResult.Saved).id

        // 归档分类 → 自动停用预算
        assertTrue(ArchiveCategoryUseCase(db)(food.id) is ArchiveCategoryResult.Archived)
        assertFalse(db.budgetDao().getById(id)!!.enabled)
        // 归档期间不能重设（分类不可用）
        assertEquals(
            SaveBudgetResult.Invalid(SaveBudgetResult.Error.CATEGORY_INVALID),
            save(null, food.id, 60_000L, monthStart + 20),
        )

        // 恢复分类后预算仍停用；重新设置时复用原行、重新启用并把生效起始日重置到当月
        assertTrue(RestoreCategoryUseCase(db)(food.id))
        val reAdded = save(null, food.id, 60_000L, monthStart + 20) as SaveBudgetResult.Saved
        assertEquals(id, reAdded.id)
        val reset = db.budgetDao().getById(id)!!
        assertTrue(reset.enabled)
        assertEquals(60_000L, reset.amount)
        assertEquals(monthStart + 20, reset.effectiveFrom)
        assertEquals(1, db.budgetDao().count())
    }

    @Test
    fun deleteBudget_removesRow_andSecondDeleteReportsNotFound() = runBlocking {
        val save = SaveBudgetUseCase(db, settingsEnv.ledgerRepository)
        val monthStart = DateUtil.monthRange(YearMonth.of(2026, 12)).first
        val id = (save(null, null, 100_000L, monthStart) as SaveBudgetResult.Saved).id
        val delete = DeleteBudgetUseCase(db.budgetDao())

        assertEquals(DeleteBudgetResult.Deleted, delete(id))
        assertNull(db.budgetDao().getById(id))
        assertEquals(0, db.budgetDao().count())
        assertEquals(DeleteBudgetResult.Invalid(DeleteBudgetResult.Error.NOT_FOUND), delete(id))
        assertEquals(DeleteBudgetResult.Invalid(DeleteBudgetResult.Error.NOT_FOUND), delete(424_242L))
    }

    @Test
    fun budgetProgress_matchesMonthExpenseNetOfRefunds_andExcludesOtherMonthsIncomeAndTransfer() = runBlocking {
        val categories = db.categoryDao().observeAll().first()
        val expenseCats = categories.filter { it.type == CategoryType.EXPENSE }
        val incomeCat = categories.first { it.type == CategoryType.INCOME }
        val accounts = db.accountDao().observeActive(1L).first().map { it.id }
        val range = DateUtil.monthRange(YearMonth.of(2026, 12))
        val monthStart = range.first
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay()
        val dec20 = LocalDate.of(2026, 12, 20).toEpochDay()
        val nov30 = LocalDate.of(2026, 11, 30).toEpochDay()

        // 本月：餐饮 100 − 退款 25，交通 50；上月餐饮 70 / 收入 300 / 转账均不计入预算
        insertTxn(TxnType.EXPENSE, 10_000L, dec1, expenseCats[0].id, accounts[0])
        insertTxn(TxnType.REFUND, 2_500L, dec1, expenseCats[0].id, accounts[0])
        insertTxn(TxnType.EXPENSE, 5_000L, dec20, expenseCats[1].id, accounts[0])
        insertTxn(TxnType.INCOME, 30_000L, dec1, incomeCat.id, accounts[0])
        insertTxn(TxnType.EXPENSE, 7_000L, nov30, expenseCats[0].id, accounts[0])
        insertTxn(TxnType.TRANSFER, 1_000L, dec1, null, accounts[0], toAccountId = accounts[1])

        val save = SaveBudgetUseCase(db, settingsEnv.ledgerRepository)
        assertTrue(save(null, null, 50_000L, monthStart) is SaveBudgetResult.Saved)
        assertTrue(save(null, expenseCats[0].id, 8_000L, monthStart) is SaveBudgetResult.Saved)
        assertTrue(save(null, expenseCats[1].id, 3_000L, monthStart) is SaveBudgetResult.Saved)

        val budgets = db.budgetDao().observeByLedger(1L).first()
        val usage = db.txnDao().observeStatsCategories(1L, range.first, range.last).first()
        val summary = BudgetCalculator.compute(
            budgets = budgets.map { BudgetRecord(it.id, it.categoryId, it.amount, it.enabled) },
            usage = usage.map {
                StatsCategoryAmount(it.categoryId, it.expenseAmount, it.incomeAmount, it.expenseCount, it.incomeCount)
            },
            categories = categories.map {
                BudgetCategoryInfo(it.id, it.name, it.icon, it.color, it.type, it.archived, it.sortOrder)
            },
        )

        // 总预算：本月支出合计 125 元，独立于分类预算
        assertEquals(12_500L, summary.totalUsed)
        val total = summary.total!!
        assertEquals(12_500L, total.progress.used)
        assertEquals(50_000L, total.progress.budget)
        assertEquals(BudgetLevel.OK, total.progress.level)
        assertEquals(37_500L, total.progress.remaining)
        assertEquals(250, total.progress.percentTenths)

        // 餐饮 75 / 80 = 93.75% → WARN（四舍五入 94%），日均可用 = 500 / 4 = 125 分
        val food = summary.categories.first { it.categoryId == expenseCats[0].id }
        assertEquals(7_500L, food.progress.used)
        assertEquals(BudgetLevel.WARN, food.progress.level)
        assertEquals(940, food.progress.percentTenths)
        assertFalse(food.progress.isOverspent)
        assertEquals(125L, food.progress.dailyAvailable(4))

        // 交通 50 / 30 → 超支 20 元，166.7% → 超 167%
        val bus = summary.categories.first { it.categoryId == expenseCats[1].id }
        assertTrue(bus.progress.isOverspent)
        assertEquals(-2_000L, bus.progress.remaining)
        assertEquals(1670, bus.progress.percentTenths)
        assertTrue(summary.hasOverspent)

        // 可添加分类 = 其余未归档支出分类（餐饮 / 交通已有预算）
        assertEquals(expenseCats.size - 2, summary.addableCategories.size)
        assertTrue(summary.addableCategories.none { it.id == expenseCats[0].id || it.id == expenseCats[1].id })
    }
}
