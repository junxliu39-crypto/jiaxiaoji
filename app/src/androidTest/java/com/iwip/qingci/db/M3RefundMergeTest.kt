package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import com.iwip.qingci.data.repository.TxnRepository
import com.iwip.qingci.domain.model.BudgetMergePolicy
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.AddTxnUseCase
import com.iwip.qingci.domain.usecase.CategoryMergeError
import com.iwip.qingci.domain.usecase.MergeCategoryPreviewResult
import com.iwip.qingci.domain.usecase.MergeCategoryResult
import com.iwip.qingci.domain.usecase.MergeCategoryUseCase
import com.iwip.qingci.domain.usecase.TxnDraft
import com.iwip.qingci.domain.usecase.TxnRefResolver
import com.iwip.qingci.domain.usecase.TxnRefundChecker
import com.iwip.qingci.domain.usecase.TxnValidationError
import com.iwip.qingci.domain.usecase.UpdateTxnUseCase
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
 * M3 第四批设备测试（退款录入与合并分类数据层）：
 * - 退款：关联原支出写入 `refund_of_txn_id`、未关联允许、原支出不存在 / 非支出 / 跨账本 / 已软删（新增 vs 编辑沿用）拒绝、
 *   日期早于原支出拒绝、累计限额（含两条部分退款恰好等于原金额、编辑排除自身、软删退款不计数）、
 *   非退款编辑清空关联、退款不能关联自身；
 * - 合并分类：预览计数（含回收站流水、周期规则、语音别名、预算冲突组数）与同类型 / 归档 / 自身校验、
 *   单事务迁移 4 张表并删除源分类、排序归一化、预算冲突缺策略拒绝且不改数据、
 *   KEEP_TARGET 保留目标额度删除源预算、SUM 额度相加且启用取或、已归档源可合并、非法目标不改动数据。
 */
@RunWith(AndroidJUnit4::class)
class M3RefundMergeTest {

    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv
    private lateinit var addTxn: AddTxnUseCase
    private lateinit var updateTxn: UpdateTxnUseCase
    private lateinit var merge: MergeCategoryUseCase

    private var expenseCat: Long = 0
    private var expenseCat2: Long = 0
    private var incomeCat: Long = 0
    private var incomeCat2: Long = 0
    private var account: Long = 0
    private var account2: Long = 0

    private val ledgerId: Long = 1L
    private val day: Long = 20_800L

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
        incomeCat2 = incomeCats[1].id
        val accounts = db.accountDao().observeActive(ledgerId).first().sortedBy { it.sortOrder }.map { it.id }
        account = accounts[0]
        account2 = accounts[1]

        val resolver = TxnRefResolver(settingsEnv.ledgerRepository, db.accountDao(), db.categoryDao())
        val checker = TxnRefundChecker(db.txnDao())
        addTxn = AddTxnUseCase(TxnRepository(db.txnDao()), resolver, checker)
        updateTxn = UpdateTxnUseCase(TxnRepository(db.txnDao()), resolver, checker)
        merge = MergeCategoryUseCase(db)
    }

    @After
    fun tearDown() {
        settingsEnv.close()
        db.close()
    }

    private fun draft(
        type: TxnType,
        amount: Long,
        categoryId: Long? = if (type == TxnType.INCOME) incomeCat else expenseCat,
        occurredOn: Long = day,
        note: String = "",
        refundOfTxnId: Long? = null,
    ) = TxnDraft(
        type = type,
        amountCents = amount,
        categoryId = categoryId,
        categoryType = when (type) {
            TxnType.INCOME -> CategoryType.INCOME
            TxnType.TRANSFER -> null
            else -> CategoryType.EXPENSE
        },
        accountId = account,
        toAccountId = null,
        occurredOn = occurredOn,
        note = note,
        today = day,
        refundOfTxnId = refundOfTxnId,
    )

    private fun addedId(result: AddTxnUseCase.Result): Long {
        assertTrue("期望新增成功，实际 $result", result is AddTxnUseCase.Result.Success)
        return (result as AddTxnUseCase.Result.Success).txnId
    }

    private fun addError(result: AddTxnUseCase.Result): TxnValidationError {
        assertTrue("期望新增失败，实际 $result", result is AddTxnUseCase.Result.Invalid)
        return (result as AddTxnUseCase.Result.Invalid).error
    }

    private fun updateError(result: UpdateTxnUseCase.Result): TxnValidationError {
        assertTrue("期望编辑失败，实际 $result", result is UpdateTxnUseCase.Result.Invalid)
        return (result as UpdateTxnUseCase.Result.Invalid).error
    }

    private suspend fun assertUpdateOk(txnId: Long, draft: TxnDraft) {
        val result = updateTxn(txnId, draft)
        assertTrue("期望编辑成功，实际 $result", result is UpdateTxnUseCase.Result.Success)
    }

    private suspend fun addExpense(
        amount: Long = 10_000,
        categoryId: Long = expenseCat,
        occurredOn: Long = day - 3,
    ): Long = addedId(
        addTxn(draft(TxnType.EXPENSE, amount, categoryId = categoryId, occurredOn = occurredOn)),
    )

    private suspend fun addRefund(
        amount: Long,
        link: Long?,
        occurredOn: Long = day,
    ): AddTxnUseCase.Result = addTxn(
        draft(TxnType.REFUND, amount, occurredOn = occurredOn, refundOfTxnId = link),
    )

    private suspend fun insertBudget(
        categoryId: Long,
        amount: Long,
        enabled: Boolean = true,
        ledger: Long = ledgerId,
    ): Long = db.budgetDao().insert(
        BudgetEntity(
            ledgerId = ledger,
            categoryId = categoryId,
            period = "monthly",
            amount = amount,
            effectiveFrom = day,
            enabled = enabled,
        ),
    )

    private suspend fun insertRule(categoryId: Long): Long = db.recurringRuleDao().insert(
        RecurringRuleEntity(
            ledgerId = ledgerId,
            type = TxnType.EXPENSE,
            amount = 2_000,
            categoryId = categoryId,
            accountId = account,
            freq = RecurrenceFreq.MONTHLY,
            dayOfMonth = 1,
            startOn = day - 30,
            nextRunOn = day,
            enabled = true,
        ),
    )

    private suspend fun insertAlias(keyword: String, categoryId: Long): Long =
        db.voiceAliasDao().insert(
            VoiceAliasEntity(
                keyword = keyword,
                categoryId = categoryId,
                hitCount = 1,
                updatedAt = 1_000L,
            ),
        )

    private fun previewError(result: MergeCategoryPreviewResult): CategoryMergeError {
        assertTrue("期望预览失败，实际 $result", result is MergeCategoryPreviewResult.Invalid)
        return (result as MergeCategoryPreviewResult.Invalid).error
    }

    private fun mergeError(result: MergeCategoryResult): CategoryMergeError {
        assertTrue("期望合并失败，实际 $result", result is MergeCategoryResult.Invalid)
        return (result as MergeCategoryResult.Invalid).error
    }

    private fun merged(result: MergeCategoryResult): MergeCategoryResult.Merged {
        assertTrue("期望合并成功，实际 $result", result is MergeCategoryResult.Merged)
        return result as MergeCategoryResult.Merged
    }

    // ---------------- 退款 ----------------

    @Test
    fun addRefund_linkedUnlinked_andInvalidReferences() = runBlocking {
        val original = addExpense(amount = 10_000, occurredOn = day - 3)

        // 关联原支出：写入 refund_of_txn_id，分类按支出分类
        val linkedId = addedId(addRefund(amount = 4_000, link = original))
        val linked = db.txnDao().getById(linkedId)!!
        assertEquals(TxnType.REFUND, linked.type)
        assertEquals(original, linked.refundOfTxnId)
        assertEquals(expenseCat, linked.categoryId)
        assertEquals(4_000L, linked.amount)

        // 未关联原支出（语音直接记退款）：允许保存
        val unlinkedId = addedId(addRefund(amount = 1_500, link = null))
        assertNull(db.txnDao().getById(unlinkedId)!!.refundOfTxnId)

        // 原支出不存在
        assertEquals(
            TxnValidationError.REFUND_ORIGINAL_INVALID,
            addError(addRefund(amount = 100, link = 999_999L)),
        )

        // 原支出是收入流水
        val incomeId = addedId(addTxn(draft(TxnType.INCOME, 5_000, occurredOn = day - 2)))
        assertEquals(
            TxnValidationError.REFUND_ORIGINAL_INVALID,
            addError(addRefund(amount = 100, link = incomeId)),
        )

        // 原支出在其他账本
        val otherLedgerId = db.ledgerDao().insert(
            LedgerEntity(name = "旅行账本", icon = "plane", isDefault = false, sortOrder = 1, createdAt = 1_000L),
        )
        val otherLedgerTxn = db.txnDao().insert(
            TxnEntity(
                ledgerId = otherLedgerId,
                type = TxnType.EXPENSE,
                amount = 5_000,
                categoryId = expenseCat,
                accountId = account,
                occurredOn = day - 1,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )
        assertEquals(
            TxnValidationError.REFUND_ORIGINAL_INVALID,
            addError(addRefund(amount = 100, link = otherLedgerTxn)),
        )

        // 退款日期早于原支出
        val earlyOriginal = addExpense(amount = 6_000, occurredOn = day - 1)
        assertEquals(
            TxnValidationError.REFUND_DATE_BEFORE_ORIGINAL,
            addError(addRefund(amount = 100, link = earlyOriginal, occurredOn = day - 2)),
        )

        // 退款需要支出分类
        val wrongCategory = TxnDraft(
            type = TxnType.REFUND,
            amountCents = 100,
            categoryId = incomeCat,
            categoryType = CategoryType.INCOME,
            accountId = account,
            toAccountId = null,
            occurredOn = day,
            note = "",
            today = day,
            refundOfTxnId = original,
        )
        assertEquals(TxnValidationError.CATEGORY_TYPE_MISMATCH, addError(addTxn(wrongCategory)))
    }

    @Test
    fun refund_cumulativeLimit_andEditRules() = runBlocking {
        val original = addExpense(amount = 10_000, occurredOn = day - 3)
        val first = addedId(addRefund(amount = 6_000, link = original))

        // 超出剩余可退金额
        assertEquals(
            TxnValidationError.REFUND_EXCEEDS_ORIGINAL,
            addError(addRefund(amount = 5_000, link = original)),
        )
        // 两条部分退款累计恰好等于原金额：允许
        val second = addedId(addRefund(amount = 4_000, link = original))
        assertEquals(10_000L, db.txnDao().refundedAmountForOriginal(original, -1L))

        // 编辑退款：排除自身后仍不能超限
        assertEquals(
            TxnValidationError.REFUND_EXCEEDS_ORIGINAL,
            updateError(
                updateTxn(
                    first,
                    draft(TxnType.REFUND, 6_001, occurredOn = day, refundOfTxnId = original),
                ),
            ),
        )
        // 草稿未带原支出 id 时沿用已有链接，并排除自身后恰好等于原金额：允许
        assertUpdateOk(first, draft(TxnType.REFUND, 6_000, occurredOn = day, refundOfTxnId = null))
        assertEquals(original, db.txnDao().getById(first)!!.refundOfTxnId)
        assertEquals(
            TxnValidationError.REFUND_EXCEEDS_ORIGINAL,
            updateError(
                updateTxn(first, draft(TxnType.REFUND, 10_000, occurredOn = day, refundOfTxnId = null)),
            ),
        )

        // 回收站中的退款不占用可退金额
        db.txnDao().softDelete(second, 2_000L)
        assertUpdateOk(first, draft(TxnType.REFUND, 10_000, occurredOn = day, refundOfTxnId = original))
        assertEquals(10_000L, db.txnDao().getById(first)!!.amount)

        // 非退款编辑清空 refund_of_txn_id
        assertUpdateOk(first, draft(TxnType.EXPENSE, 10_000, categoryId = expenseCat, occurredOn = day))
        val edited = db.txnDao().getById(first)!!
        assertEquals(TxnType.EXPENSE, edited.type)
        assertNull(edited.refundOfTxnId)
    }

    @Test
    fun refund_originalInTrash_andSelfReference() = runBlocking {
        val original = addExpense(amount = 8_000, occurredOn = day - 3)
        val refundId = addedId(addRefund(amount = 3_000, link = original))
        db.txnDao().softDelete(original, 2_000L)

        // 新增关联已进回收站的原支出：拒绝
        assertEquals(
            TxnValidationError.REFUND_ORIGINAL_INVALID,
            addError(addRefund(amount = 1_000, link = original)),
        )
        // 编辑已关联退款：原链接不因原支出软删而失效
        assertUpdateOk(refundId, draft(TxnType.REFUND, 3_500, occurredOn = day, refundOfTxnId = null))
        assertEquals(original, db.txnDao().getById(refundId)!!.refundOfTxnId)
        assertEquals(3_500L, db.txnDao().getById(refundId)!!.amount)

        // 编辑时更换关联到另一条已软删的原支出：拒绝
        val deletedOriginal = addExpense(amount = 5_000, occurredOn = day - 3)
        db.txnDao().softDelete(deletedOriginal, 2_000L)
        assertEquals(
            TxnValidationError.REFUND_ORIGINAL_INVALID,
            updateError(
                updateTxn(
                    refundId,
                    draft(TxnType.REFUND, 1_000, occurredOn = day, refundOfTxnId = deletedOriginal),
                ),
            ),
        )
        // 更换为仍有效的原支出：允许
        val activeOriginal = addExpense(amount = 5_000, occurredOn = day - 3)
        assertUpdateOk(refundId, draft(TxnType.REFUND, 1_000, occurredOn = day, refundOfTxnId = activeOriginal))
        assertEquals(activeOriginal, db.txnDao().getById(refundId)!!.refundOfTxnId)

        // 退款关联自身（把某笔支出改为退款并指向自己）：拒绝
        val self = addExpense(amount = 2_000, occurredOn = day - 3)
        assertEquals(
            TxnValidationError.REFUND_ORIGINAL_INVALID,
            updateError(
                updateTxn(self, draft(TxnType.REFUND, 1_000, occurredOn = day, refundOfTxnId = self)),
            ),
        )
    }

    // ---------------- 合并分类 ----------------

    @Test
    fun mergePreview_countsReferencesAndValidates() = runBlocking {
        val active1 = addExpense(amount = 10_000, categoryId = expenseCat, occurredOn = day - 3)
        addExpense(amount = 3_000, categoryId = expenseCat, occurredOn = day - 2)
        addedId(addRefund(amount = 2_000, link = active1))
        val trashed = addExpense(amount = 1_200, categoryId = expenseCat, occurredOn = day - 1)
        db.txnDao().softDelete(trashed, 2_000L)
        addExpense(amount = 900, categoryId = expenseCat2, occurredOn = day - 1)

        insertRule(expenseCat)
        insertAlias("早饭", expenseCat)
        insertAlias("午餐", expenseCat)
        insertAlias("打车", expenseCat2)
        insertBudget(expenseCat, 30_000)
        insertBudget(expenseCat2, 50_000)

        val previewResult = merge.preview(expenseCat, expenseCat2)
        assertTrue("期望预览成功，实际 $previewResult", previewResult is MergeCategoryPreviewResult.Preview)
        val preview = (previewResult as MergeCategoryPreviewResult.Preview).preview
        assertEquals(expenseCat, preview.sourceId)
        assertEquals(expenseCat2, preview.targetId)
        assertEquals(4, preview.txnCount)
        assertEquals(3, preview.activeTxnCount)
        assertEquals(1, preview.trashedTxnCount)
        assertEquals(1, preview.ruleCount)
        assertEquals(2, preview.aliasCount)
        assertEquals(1, preview.sourceBudgetCount)
        assertEquals(1, preview.targetBudgetCount)
        assertEquals(1, preview.budgetConflictCount)
        assertTrue(preview.requiresBudgetPolicy)

        // 合并到自身
        assertEquals(CategoryMergeError.SAME_CATEGORY, previewError(merge.preview(expenseCat, expenseCat)))
        // 跨类型
        assertEquals(CategoryMergeError.TYPE_MISMATCH, previewError(merge.preview(expenseCat, incomeCat)))
        // 目标已归档
        db.categoryDao().setArchived(expenseCat2, true)
        assertEquals(CategoryMergeError.TARGET_ARCHIVED, previewError(merge.preview(expenseCat, expenseCat2)))
        db.categoryDao().setArchived(expenseCat2, false)
        // 不存在
        assertEquals(CategoryMergeError.SOURCE_NOT_FOUND, previewError(merge.preview(999_999L, expenseCat2)))
        assertEquals(CategoryMergeError.TARGET_NOT_FOUND, previewError(merge.preview(expenseCat, 999_999L)))
    }

    @Test
    fun merge_migratesAllReferences_deletesSource_andNormalizesOrder() = runBlocking {
        val active1 = addExpense(amount = 10_000, categoryId = expenseCat, occurredOn = day - 3)
        val active2 = addExpense(amount = 3_000, categoryId = expenseCat, occurredOn = day - 2)
        val trashed = addExpense(amount = 2_000, categoryId = expenseCat, occurredOn = day - 1)
        db.txnDao().softDelete(trashed, 2_000L)
        val refund = addedId(addRefund(amount = 4_000, link = active1))
        val targetTxn = addExpense(amount = 1_000, categoryId = expenseCat2, occurredOn = day - 1)
        val rule = insertRule(expenseCat)
        val alias = insertAlias("咖啡", expenseCat)
        val budget = insertBudget(expenseCat, 30_000, enabled = true)

        val source = db.categoryDao().getById(expenseCat)!!
        val target = db.categoryDao().getById(expenseCat2)!!
        val expenseCountBefore = db.categoryDao().getAllByType(CategoryType.EXPENSE).size

        val result = merged(merge(expenseCat, expenseCat2, null))
        assertEquals(source.name, result.sourceName)
        assertEquals(target.name, result.targetName)
        assertEquals(4, result.movedTxns)
        assertEquals(1, result.movedRules)
        assertEquals(1, result.movedAliases)
        assertEquals(1, result.migratedBudgets)
        assertEquals(0, result.mergedBudgets)
        assertEquals(0, result.discardedBudgets)

        // 1) 流水（含回收站与退款）全部迁到目标分类，原支出关联保持不变
        assertEquals(expenseCat2, db.txnDao().getById(active1)!!.categoryId)
        assertEquals(expenseCat2, db.txnDao().getById(active2)!!.categoryId)
        assertEquals(expenseCat2, db.txnDao().getById(trashed)!!.categoryId)
        assertNotNull(db.txnDao().getById(trashed)!!.deletedAt)
        val movedRefund = db.txnDao().getById(refund)!!
        assertEquals(expenseCat2, movedRefund.categoryId)
        assertEquals(active1, movedRefund.refundOfTxnId)
        assertEquals(expenseCat2, db.txnDao().getById(targetTxn)!!.categoryId)

        // 2) 周期规则与语音别名
        assertEquals(expenseCat2, db.recurringRuleDao().getById(rule)!!.categoryId)
        assertEquals(
            expenseCat2,
            db.voiceAliasDao().getAllRows().first { it.id == alias }.categoryId,
        )

        // 3) 唯一预算行迁移到目标分类，额度与启用状态不变
        val movedBudget = db.budgetDao().getById(budget)!!
        assertEquals(expenseCat2, movedBudget.categoryId)
        assertEquals(30_000L, movedBudget.amount)
        assertTrue(movedBudget.enabled)

        // 4) 源分类删除，同类型排序归一化为连续序号
        assertNull(db.categoryDao().getById(expenseCat))
        val expenseCats = db.categoryDao().getAllByType(CategoryType.EXPENSE)
        assertEquals(expenseCountBefore - 1, expenseCats.size)
        assertEquals((0 until expenseCats.size).toList(), expenseCats.map { it.sortOrder })
        assertFalse(expenseCat in db.categoryDao().getActiveIdsByType(CategoryType.EXPENSE))
    }

    @Test
    fun merge_budgetConflict_requiresPolicy_keepTarget_discards_deducts() = runBlocking {
        // ---- 支出：KEEP_TARGET ----
        val sourceBudget = insertBudget(expenseCat, 30_000, enabled = true)
        val targetBudget = insertBudget(expenseCat2, 50_000, enabled = false)
        val movedTxn = addExpense(amount = 5_000, categoryId = expenseCat)

        // 缺少策略：拒绝且不做任何修改
        assertEquals(
            CategoryMergeError.BUDGET_POLICY_REQUIRED,
            mergeError(merge(expenseCat, expenseCat2, null)),
        )
        assertNotNull(db.categoryDao().getById(expenseCat))
        assertEquals(expenseCat, db.budgetDao().getById(sourceBudget)!!.categoryId)
        assertEquals(50_000L, db.budgetDao().getById(targetBudget)!!.amount)
        assertEquals(expenseCat, db.txnDao().getById(movedTxn)!!.categoryId)

        // 保留目标额度：丢弃源预算，目标额度与启用状态不变
        val keep = merged(merge(expenseCat, expenseCat2, BudgetMergePolicy.KEEP_TARGET))
        assertEquals(0, keep.migratedBudgets)
        assertEquals(0, keep.mergedBudgets)
        assertEquals(1, keep.discardedBudgets)
        assertEquals(1, keep.movedTxns)
        assertNull(db.budgetDao().getById(sourceBudget))
        val targetAfter = db.budgetDao().getById(targetBudget)!!
        assertEquals(expenseCat2, targetAfter.categoryId)
        assertEquals(50_000L, targetAfter.amount)
        assertFalse(targetAfter.enabled)
        assertTrue(db.budgetDao().getAllByCategory(expenseCat).isEmpty())
        assertEquals(expenseCat2, db.txnDao().getById(movedTxn)!!.categoryId)
        assertNull(db.categoryDao().getById(expenseCat))

        // ---- 收入：SUM ----
        val incSourceBudget = insertBudget(incomeCat, 30_000, enabled = true)
        val incTargetBudget = insertBudget(incomeCat2, 50_000, enabled = false)

        val sum = merged(merge(incomeCat, incomeCat2, BudgetMergePolicy.SUM))
        assertEquals(0, sum.migratedBudgets)
        assertEquals(1, sum.mergedBudgets)
        assertEquals(0, sum.discardedBudgets)
        assertNull(db.budgetDao().getById(incSourceBudget))
        val mergedBudget = db.budgetDao().getById(incTargetBudget)!!
        assertEquals(incomeCat2, mergedBudget.categoryId)
        assertEquals(80_000L, mergedBudget.amount)
        assertTrue(mergedBudget.enabled)
        assertEquals(listOf(incTargetBudget), db.budgetDao().getAllByCategory(incomeCat2).map { it.id })
        assertNull(db.categoryDao().getById(incomeCat))
    }

    @Test
    fun merge_invalidPairsKeepData_butArchivedSourceAllowed() = runBlocking {
        val txn = addExpense(amount = 4_000, categoryId = expenseCat)
        db.categoryDao().setArchived(expenseCat, true)

        // 目标已归档
        db.categoryDao().setArchived(expenseCat2, true)
        assertEquals(CategoryMergeError.TARGET_ARCHIVED, mergeError(merge(expenseCat, expenseCat2, null)))
        db.categoryDao().setArchived(expenseCat2, false)
        // 跨类型
        assertEquals(CategoryMergeError.TYPE_MISMATCH, mergeError(merge(expenseCat, incomeCat, null)))
        // 合并到自身
        assertEquals(CategoryMergeError.SAME_CATEGORY, mergeError(merge(expenseCat, expenseCat, null)))
        // 不存在
        assertEquals(CategoryMergeError.SOURCE_NOT_FOUND, mergeError(merge(999_999L, expenseCat2, null)))
        assertEquals(CategoryMergeError.TARGET_NOT_FOUND, mergeError(merge(expenseCat, 999_999L, null)))

        // 上述失败均不修改数据
        assertNotNull(db.categoryDao().getById(expenseCat))
        assertEquals(expenseCat, db.txnDao().getById(txn)!!.categoryId)

        // 源分类已归档仍可合并到同类型未归档目标
        val ok = merged(merge(expenseCat, expenseCat2, null))
        assertEquals(1, ok.movedTxns)
        assertEquals(expenseCat2, db.txnDao().getById(txn)!!.categoryId)
        assertNull(db.categoryDao().getById(expenseCat))
    }
}
