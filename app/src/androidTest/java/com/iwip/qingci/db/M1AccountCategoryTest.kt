package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.ArchiveAccountResult
import com.iwip.qingci.domain.usecase.ArchiveAccountUseCase
import com.iwip.qingci.domain.usecase.ArchiveCategoryResult
import com.iwip.qingci.domain.usecase.ArchiveCategoryUseCase
import com.iwip.qingci.domain.usecase.CleanEmptyCategoriesUseCase
import com.iwip.qingci.domain.usecase.DeleteAccountResult
import com.iwip.qingci.domain.usecase.DeleteAccountUseCase
import com.iwip.qingci.domain.usecase.DeleteCategoryResult
import com.iwip.qingci.domain.usecase.DeleteCategoryUseCase
import com.iwip.qingci.domain.usecase.ReorderCategoriesUseCase
import com.iwip.qingci.domain.usecase.RestoreAccountUseCase
import com.iwip.qingci.domain.usecase.RestoreCategoryUseCase
import com.iwip.qingci.domain.usecase.SaveAccountResult
import com.iwip.qingci.domain.usecase.SaveAccountUseCase
import com.iwip.qingci.domain.usecase.SaveCategoryResult
import com.iwip.qingci.domain.usecase.SaveCategoryUseCase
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

/**
 * M1 账户与分类管理数据层测试（设备 / 模拟器上运行）：
 * 新建 / 编辑校验、归档联动停用周期规则与预算、排序归一化、删除引用保护、空分类清理与拖拽排序持久化。
 */
@RunWith(AndroidJUnit4::class)
class M1AccountCategoryTest {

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

    private suspend fun seed() {
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
    }

    private fun saveAccount() = SaveAccountUseCase(db.accountDao(), settingsEnv.ledgerRepository)

    private fun saveCategory() = SaveCategoryUseCase(db.categoryDao())

    private fun archivedAccountId(result: SaveAccountResult): Long =
        (result as SaveAccountResult.Saved).id

    private fun savedCategoryId(result: SaveCategoryResult): Long =
        (result as SaveCategoryResult.Saved).id

    @Test
    fun saveAccount_createEditValidates_andArchivedNamesDoNotConflict() = runBlocking {
        seed()
        val save = saveAccount()

        val created = save(null, "  工资 卡 ", AccountType.DEBIT, 123_456, false, "card", "#5B7FD6")
        assertTrue(created is SaveAccountResult.Saved)
        val id = archivedAccountId(created)
        val saved = db.accountDao().observeAllWithBalance(1L).first().first { it.account.id == id }
        assertEquals("工资卡", saved.account.name)
        assertEquals(AccountType.DEBIT, saved.account.type)
        assertEquals(123_456L, saved.account.initialBalance)
        assertEquals(123_456L, saved.balance)
        assertFalse(saved.account.includeInNetAssets)
        assertFalse(saved.account.archived)
        assertEquals(5, saved.account.sortOrder) // 排在 5 个默认账户之后

        assertEquals(
            SaveAccountResult.Invalid(SaveAccountResult.Error.EMPTY_NAME),
            save(null, "   ", AccountType.CASH, 0, true, null, null),
        )
        assertEquals(
            SaveAccountResult.Invalid(SaveAccountResult.Error.NAME_TOO_LONG),
            save(null, "abcdefghijklm", AccountType.CASH, 0, true, null, null),
        )
        assertEquals(
            SaveAccountResult.Invalid(SaveAccountResult.Error.DUPLICATE_NAME),
            save(null, "工资卡", AccountType.CASH, 0, true, null, null),
        )
        assertEquals(
            SaveAccountResult.Invalid(SaveAccountResult.Error.INVALID_INITIAL_BALANCE),
            save(null, "超大", AccountType.CASH, Money.MAX_CENTS + 1, true, null, null),
        )
        assertEquals(
            SaveAccountResult.Invalid(SaveAccountResult.Error.INVALID_INITIAL_BALANCE),
            save(null, "超小", AccountType.CASH, -Money.MAX_CENTS - 1, true, null, null),
        )

        // 编辑自身：保留原名允许；类型 / 期初余额 / 计入净资产可改；sortOrder 与 archived 不变
        assertTrue(save(id, "工资卡", AccountType.CASH, -500, true, "cash", "#2E7D6B") is SaveAccountResult.Saved)
        val edited = db.accountDao().getById(id)!!
        assertEquals(AccountType.CASH, edited.type)
        assertEquals(-500L, edited.initialBalance)
        assertTrue(edited.includeInNetAssets)
        assertEquals("cash", edited.icon)
        assertEquals("#2E7D6B", edited.color)
        assertEquals(5, edited.sortOrder)
        assertFalse(edited.archived)
        assertEquals(
            SaveAccountResult.Invalid(SaveAccountResult.Error.DUPLICATE_NAME),
            save(id, "现金", AccountType.CASH, 0, true, null, null),
        )
        assertEquals(
            SaveAccountResult.Invalid(SaveAccountResult.Error.NOT_FOUND),
            save(9999L, "不存在", AccountType.CASH, 0, true, null, null),
        )

        // 归档后名称不参与重名校验：可再次新建同名账户
        assertTrue(ArchiveAccountUseCase(db)(id) is ArchiveAccountResult.Archived)
        assertTrue(save(null, "工资卡", AccountType.DEBIT, 0, true, null, null) is SaveAccountResult.Saved)
    }

    @Test
    fun archiveAccount_disablesEnabledRules_andDeleteRequiresNoRefs() = runBlocking {
        seed()
        val save = saveAccount()
        val accountId = archivedAccountId(save(null, "奖金卡", AccountType.DEBIT, 0, true, null, null))
        val expenseCat = db.categoryDao().observeAll().first().first { it.type == CategoryType.EXPENSE }.id

        val ruleId = db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = 1,
                type = TxnType.EXPENSE,
                amount = 100,
                categoryId = expenseCat,
                accountId = accountId,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 20_000,
                nextRunOn = 20_030,
                enabled = true,
            ),
        )
        val txnId = db.txnDao().insert(
            TxnEntity(
                ledgerId = 1,
                type = TxnType.EXPENSE,
                amount = 500,
                categoryId = expenseCat,
                accountId = accountId,
                occurredOn = 20_001,
                createdAt = 1,
                updatedAt = 1,
            ),
        )

        assertEquals(
            DeleteAccountResult.Invalid(DeleteAccountResult.Error.IN_USE_TXN),
            DeleteAccountUseCase(db)(accountId),
        )

        // 仅被周期规则引用（无流水）的账户：不可删除
        val ruleOnlyId = archivedAccountId(save(null, "规则卡", AccountType.DEBIT, 0, true, null, null))
        db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = 1,
                type = TxnType.EXPENSE,
                amount = 200,
                categoryId = expenseCat,
                accountId = ruleOnlyId,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 20_000,
                nextRunOn = 20_030,
                enabled = true,
            ),
        )
        assertEquals(
            DeleteAccountResult.Invalid(DeleteAccountResult.Error.IN_USE_RULE),
            DeleteAccountUseCase(db)(ruleOnlyId),
        )
        assertTrue(ArchiveAccountUseCase(db)(ruleOnlyId) is ArchiveAccountResult.Archived)

        // 归档：自动停用 1 条启用周期规则
        assertEquals(ArchiveAccountResult.Archived(1), ArchiveAccountUseCase(db)(accountId))
        assertTrue(db.accountDao().getById(accountId)!!.archived)
        assertFalse(db.recurringRuleDao().getEnabled().any { it.id == ruleId })
        assertEquals(
            ArchiveAccountResult.Failed(ArchiveAccountResult.Error.ALREADY_ARCHIVED),
            ArchiveAccountUseCase(db)(accountId),
        )
        assertEquals(
            DeleteAccountResult.Invalid(DeleteAccountResult.Error.IN_USE_TXN),
            DeleteAccountUseCase(db)(accountId),
        )

        // 软删除流水后仍被外键引用，依旧不可删
        db.txnDao().softDelete(txnId, 2_000L)
        assertEquals(
            DeleteAccountResult.Invalid(DeleteAccountResult.Error.IN_USE_TXN),
            DeleteAccountUseCase(db)(accountId),
        )

        // 恢复：回到未归档并排到末尾；未归档账户恢复返回 false
        assertTrue(RestoreAccountUseCase(db)(accountId))
        val restored = db.accountDao().getById(accountId)!!
        assertFalse(restored.archived)
        assertEquals(5, restored.sortOrder)
        assertFalse(RestoreAccountUseCase(db)(accountId))

        // 无任何引用的账户可直接彻底删除
        val tempId = archivedAccountId(save(null, "临时", AccountType.CASH, 0, true, null, null))
        assertEquals(DeleteAccountResult.Deleted, DeleteAccountUseCase(db)(tempId))
        assertNull(db.accountDao().getById(tempId))
        assertEquals(
            DeleteAccountResult.Invalid(DeleteAccountResult.Error.NOT_FOUND),
            DeleteAccountUseCase(db)(tempId),
        )
        assertEquals(
            ArchiveAccountResult.Failed(ArchiveAccountResult.Error.NOT_FOUND),
            ArchiveAccountUseCase(db)(9999L),
        )
    }

    @Test
    fun archiveAndDeleteAccount_keepAtLeastOneActiveAccount() = runBlocking {
        seed()
        // 默认账户 id 1..5：归档 2..5 后仅剩现金（id=1）
        listOf(2L, 3L, 4L, 5L).forEach { id ->
            assertTrue(ArchiveAccountUseCase(db)(id) is ArchiveAccountResult.Archived)
        }
        assertEquals(1, db.accountDao().countActive(1L))
        assertEquals(
            ArchiveAccountResult.Failed(ArchiveAccountResult.Error.LAST_ACTIVE),
            ArchiveAccountUseCase(db)(1L),
        )
        assertEquals(
            DeleteAccountResult.Invalid(DeleteAccountResult.Error.LAST_ACTIVE),
            DeleteAccountUseCase(db)(1L),
        )
        // 新建一个账户后即可归档唯一的旧账户
        assertTrue(saveAccount()(null, "新账户", AccountType.CASH, 0, true, null, null) is SaveAccountResult.Saved)
        assertEquals(ArchiveAccountResult.Archived(0), ArchiveAccountUseCase(db)(1L))
    }

    @Test
    fun saveCategory_createEditValidates_archivedNameBlocks() = runBlocking {
        seed()
        val save = saveCategory()

        val id = savedCategoryId(save(null, CategoryType.EXPENSE, " 买菜 ", "basket", "#2E7D6B"))
        val saved = db.categoryDao().getById(id)!!
        assertEquals("买菜", saved.name)
        assertEquals("basket", saved.icon)
        assertEquals("#2E7D6B", saved.color)
        assertEquals(CategoryType.EXPENSE, saved.type)
        assertEquals(14, saved.sortOrder) // 排在 14 个默认支出分类之后
        assertFalse(saved.archived)

        assertEquals(
            SaveCategoryResult.Invalid(SaveCategoryResult.Error.EMPTY_NAME),
            save(null, CategoryType.EXPENSE, "  ", "tag", null),
        )
        assertEquals(
            SaveCategoryResult.Invalid(SaveCategoryResult.Error.NAME_TOO_LONG),
            save(null, CategoryType.EXPENSE, "abcdefghi", "tag", null),
        )
        // 同类型重名拒绝；不同分组同名允许
        assertEquals(
            SaveCategoryResult.Invalid(SaveCategoryResult.Error.DUPLICATE_NAME),
            save(null, CategoryType.EXPENSE, "买菜", "tag", null),
        )
        assertTrue(save(null, CategoryType.INCOME, "买菜", "tag", null) is SaveCategoryResult.Saved)

        // 编辑自身：保留原名允许，可改图标 / 颜色；改成其他已有名称拒绝；排序不变
        assertTrue(save(id, CategoryType.EXPENSE, "买菜", "food", "#D98C4A") is SaveCategoryResult.Saved)
        val edited = db.categoryDao().getById(id)!!
        assertEquals("food", edited.icon)
        assertEquals("#D98C4A", edited.color)
        assertEquals(14, edited.sortOrder)
        assertEquals(
            SaveCategoryResult.Invalid(SaveCategoryResult.Error.DUPLICATE_NAME),
            save(id, CategoryType.EXPENSE, "餐饮", "tag", null),
        )

        // 已归档同类型分类占用名称（与唯一索引口径一致）
        assertTrue(ArchiveCategoryUseCase(db)(id) is ArchiveCategoryResult.Archived)
        assertEquals(
            SaveCategoryResult.Invalid(SaveCategoryResult.Error.NAME_TAKEN_BY_ARCHIVED),
            save(null, CategoryType.EXPENSE, "买菜", "tag", null),
        )
        assertEquals(
            SaveCategoryResult.Invalid(SaveCategoryResult.Error.NOT_FOUND),
            save(9999L, CategoryType.EXPENSE, "新名", "tag", null),
        )
    }

    @Test
    fun archiveCategory_disablesBudgets_andRestoreMovesToEnd() = runBlocking {
        seed()
        val save = saveCategory()
        val groceryId = savedCategoryId(save(null, CategoryType.EXPENSE, "买菜", "basket", null))
        val coffeeId = savedCategoryId(save(null, CategoryType.EXPENSE, "咖啡", "food", null))
        val groceryBudget = db.budgetDao().insert(
            BudgetEntity(ledgerId = 1, categoryId = groceryId, amount = 100_000, effectiveFrom = 20_000, enabled = true),
        )
        val coffeeBudget = db.budgetDao().insert(
            BudgetEntity(ledgerId = 1, categoryId = coffeeId, amount = 50_000, effectiveFrom = 20_000, enabled = true),
        )
        val totalBudget = db.budgetDao().insert(
            BudgetEntity(ledgerId = 1, categoryId = null, amount = 500_000, effectiveFrom = 20_000, enabled = true),
        )

        assertEquals(ArchiveCategoryResult.Archived(1), ArchiveCategoryUseCase(db)(groceryId))
        val budgets = db.budgetDao().observeByLedger(1L).first().associateBy { it.id }
        assertFalse(budgets.getValue(groceryBudget).enabled)
        assertTrue(budgets.getValue(coffeeBudget).enabled)
        assertTrue(budgets.getValue(totalBudget).enabled)

        // 归档后同类排序连续：未归档 0..n-1，已归档顺延其后
        val all = db.categoryDao().getAllByType(CategoryType.EXPENSE)
        val active = all.filter { !it.archived }
        val archived = all.filter { it.archived }
        assertEquals((0..active.lastIndex).toList(), active.map { it.sortOrder })
        assertEquals(listOf(active.size), archived.map { it.sortOrder })
        assertEquals(listOf(groceryId), archived.map { it.id })

        // 恢复：排到同类末尾并重新编号
        assertTrue(RestoreCategoryUseCase(db)(groceryId))
        val restoredIds = db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE)
        assertEquals(groceryId, restoredIds.last())
        assertEquals((0 until restoredIds.size).toList(), db.categoryDao().getAllByType(CategoryType.EXPENSE).map { it.sortOrder })
        assertFalse(RestoreCategoryUseCase(db)(groceryId))

        // 预算此前已停用：再次归档不会重复计数
        assertEquals(ArchiveCategoryResult.Archived(0), ArchiveCategoryUseCase(db)(groceryId))
        assertEquals(
            ArchiveCategoryResult.Failed(ArchiveCategoryResult.Error.NOT_FOUND),
            ArchiveCategoryUseCase(db)(9999L),
        )
    }

    @Test
    fun deleteCategory_blocksAnyReference_cleanEmptyDeletesOnlyUnused() = runBlocking {
        seed()
        val expenseCats = db.categoryDao().observeAll().first().filter { it.type == CategoryType.EXPENSE }
        val dining = expenseCats[0].id // 餐饮：正常流水
        val bus = expenseCats[1].id // 交通：仅回收站流水
        val daily = expenseCats[2].id // 日用：仅预算
        val home = expenseCats[3].id // 住房：仅语音别名
        val funCat = expenseCats[4].id // 娱乐：仅周期规则
        val study = expenseCats[5].id // 学习：无任何引用
        val cash = db.accountDao().observeActive(1L).first().first().id

        fun txn(categoryId: Long, deletedAt: Long? = null) = TxnEntity(
            ledgerId = 1,
            type = TxnType.EXPENSE,
            amount = 100,
            categoryId = categoryId,
            accountId = cash,
            occurredOn = 20_000,
            createdAt = 1,
            updatedAt = 1,
            deletedAt = deletedAt,
        )
        db.txnDao().insert(txn(dining))
        db.txnDao().insert(txn(bus, deletedAt = 999L))
        db.budgetDao().insert(BudgetEntity(ledgerId = 1, categoryId = daily, amount = 1_000, effectiveFrom = 20_000))
        db.voiceAliasDao().insert(VoiceAliasEntity(keyword = "打车", categoryId = home, updatedAt = 1))
        db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = 1,
                type = TxnType.EXPENSE,
                amount = 100,
                categoryId = funCat,
                accountId = cash,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 20_000,
                nextRunOn = 20_030,
            ),
        )
        val emptyId = savedCategoryId(saveCategory()(null, CategoryType.EXPENSE, "空分类", "tag", null))

        assertEquals(
            DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.IN_USE),
            DeleteCategoryUseCase(db)(dining),
        )
        assertEquals(
            DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.IN_USE),
            DeleteCategoryUseCase(db)(bus),
        )
        assertEquals(
            DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.IN_USE),
            DeleteCategoryUseCase(db)(daily),
        )
        assertEquals(
            DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.IN_USE),
            DeleteCategoryUseCase(db)(home),
        )
        assertEquals(
            DeleteCategoryResult.Invalid(DeleteCategoryResult.Error.IN_USE),
            DeleteCategoryUseCase(db)(funCat),
        )

        // 无引用：可单个删除
        assertEquals(DeleteCategoryResult.Deleted, DeleteCategoryUseCase(db)(study))
        assertNull(db.categoryDao().getById(study))

        // 批量清理：只删空分类；被引用 / 不存在的跳过
        val result = CleanEmptyCategoriesUseCase(db)(listOf(emptyId, dining, daily, 9999L))
        assertEquals(1, result.deleted)
        assertEquals(3, result.skipped)
        assertNull(db.categoryDao().getById(emptyId))
        assertNotNull(db.categoryDao().getById(dining))

        // 删除后同类未归档排序仍连续
        val activeIds = db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE)
        val orders = activeIds.map { db.categoryDao().getById(it)!!.sortOrder }
        assertEquals((0 until activeIds.size).toList(), orders)
    }

    @Test
    fun reorderCategories_persistsOrder_andIgnoresMismatchedIds() = runBlocking {
        seed()
        val before = db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE)
        assertEquals(14, before.size)

        val reordered = listOf(before[2], before[0], before[1]) + before.drop(3)
        ReorderCategoriesUseCase(db)(CategoryType.EXPENSE, reordered)
        assertEquals(reordered, db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE))
        assertEquals(
            (0 until reordered.size).toList(),
            reordered.map { db.categoryDao().getById(it)!!.sortOrder },
        )

        // 与库中当前未归档集合不一致（少传 / 多传 / 重复）→ 整体忽略
        ReorderCategoriesUseCase(db)(CategoryType.EXPENSE, reordered.dropLast(1))
        ReorderCategoriesUseCase(db)(CategoryType.EXPENSE, reordered + 9999L)
        ReorderCategoriesUseCase(db)(CategoryType.EXPENSE, listOf(reordered.first()) + reordered.dropLast(1))
        assertEquals(reordered, db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE))

        // 归档一个后再排序：已归档顺延到未归档之后，整体排序仍连续
        val archivedId = reordered[0]
        assertTrue(ArchiveCategoryUseCase(db)(archivedId) is ArchiveCategoryResult.Archived)
        val remaining = db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE)
        val newOrder = remaining.reversed()
        ReorderCategoriesUseCase(db)(CategoryType.EXPENSE, newOrder)
        assertEquals(newOrder, db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE))
        val all = db.categoryDao().getAllByType(CategoryType.EXPENSE)
        assertEquals(newOrder + archivedId, all.map { it.id })
        assertEquals((0 until all.size).toList(), all.map { it.sortOrder })
    }
}
