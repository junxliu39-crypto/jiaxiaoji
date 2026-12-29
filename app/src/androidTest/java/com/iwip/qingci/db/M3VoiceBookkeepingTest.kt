package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.data.repository.TxnRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.model.VoiceAccountRef
import com.iwip.qingci.domain.model.VoiceAliasRef
import com.iwip.qingci.domain.model.VoiceCategoryRef
import com.iwip.qingci.domain.model.VoiceCategoryTarget
import com.iwip.qingci.domain.model.VoiceCommandParser
import com.iwip.qingci.domain.model.VoiceParseContext
import com.iwip.qingci.domain.usecase.AddTxnUseCase
import com.iwip.qingci.domain.usecase.ConfirmVoiceDraftUseCase
import com.iwip.qingci.domain.usecase.CreateCategoryUseCase
import com.iwip.qingci.domain.usecase.RecordVoiceAliasUseCase
import com.iwip.qingci.domain.usecase.TxnRefResolver
import com.iwip.qingci.domain.usecase.TxnRefundChecker
import com.iwip.qingci.domain.usecase.TxnValidationError
import com.iwip.qingci.domain.usecase.UndoVoiceTxnUseCase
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
 * M3 语音记账数据层设备测试（方案 6.14）：
 * 解析上下文来自真实 DAO（分类 / 账户 / 别名）；确认写入单事务（新建分类 + 流水、复用已有分类、
 * 默认「其他」、转账无分类、失败整体回滚保留「其他」）；物理撤销（不进回收站、解除退款引用、保留空分类）；
 * 别名学习 upsert 与命中次数、归档 / 空关键词拒绝、解析时别名优先。
 */
@RunWith(AndroidJUnit4::class)
class M3VoiceBookkeepingTest {

    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv
    private lateinit var confirm: ConfirmVoiceDraftUseCase
    private lateinit var undo: UndoVoiceTxnUseCase
    private lateinit var recordAlias: RecordVoiceAliasUseCase

    private var today: Long = 0
    private var expenseCat: Long = 0
    private var expenseCat2: Long = 0
    private var transportCat: Long = 0
    private var otherExpenseCat: Long = 0
    private var incomeCat: Long = 0
    private var accountCash: Long = 0
    private var accountWechat: Long = 0
    private var accountAlipay: Long = 0
    private var accountDebit: Long = 0

    private val ledgerId: Long = 1L

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        settingsEnv = TestSettingsEnv(context, db.ledgerDao())
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        today = DateUtil.today()

        val categories = db.categoryDao().observeAll().first()
        val expenseCats = categories.filter { it.type == CategoryType.EXPENSE }.sortedBy { it.sortOrder }
        expenseCat = expenseCats[0].id
        expenseCat2 = expenseCats[1].id
        transportCat = expenseCats.first { it.name == "交通" }.id
        otherExpenseCat = expenseCats.first { it.name == "其他" }.id
        incomeCat = categories.filter { it.type == CategoryType.INCOME }.sortedBy { it.sortOrder }.first().id

        val accounts = db.accountDao().getActiveByLedger(ledgerId).sortedBy { it.sortOrder }
        accountCash = accounts[0].id
        accountWechat = accounts[1].id
        accountAlipay = accounts[2].id
        accountDebit = accounts[3].id

        val resolver = TxnRefResolver(settingsEnv.ledgerRepository, db.accountDao(), db.categoryDao())
        val addTxn = AddTxnUseCase(TxnRepository(db.txnDao()), resolver, TxnRefundChecker(db.txnDao()))
        confirm = ConfirmVoiceDraftUseCase(
            database = db,
            ledgerRepository = settingsEnv.ledgerRepository,
            createCategoryUseCase = CreateCategoryUseCase(db.categoryDao()),
            addTxnUseCase = addTxn,
        )
        undo = UndoVoiceTxnUseCase(db, ReceiptStore(context))
        recordAlias = RecordVoiceAliasUseCase(db)
    }

    @After
    fun tearDown() {
        settingsEnv.close()
        db.close()
    }

    private suspend fun context(lastAccountId: Long? = accountWechat): VoiceParseContext {
        val categories = (db.categoryDao().getAllByType(CategoryType.EXPENSE) +
            db.categoryDao().getAllByType(CategoryType.INCOME))
            .filter { !it.archived }
        val aliasRows = db.voiceAliasDao().getAllRows()
        val accounts = db.accountDao().getActiveByLedger(ledgerId)
        return VoiceParseContext(
            today = today,
            categories = categories.map { VoiceCategoryRef(it.id, it.name, it.type) },
            aliases = aliasRows.map { VoiceAliasRef(it.keyword, it.categoryId) },
            accounts = accounts.map { VoiceAccountRef(it.id, it.name, it.type) },
            lastAccountId = lastAccountId,
        )
    }

    private fun success(result: ConfirmVoiceDraftUseCase.Result): ConfirmVoiceDraftUseCase.Result.Success {
        assertTrue("期望确认成功，实际 $result", result is ConfirmVoiceDraftUseCase.Result.Success)
        return result as ConfirmVoiceDraftUseCase.Result.Success
    }

    @Test
    fun confirmNewCategoryCreatesCategoryAndTxn() = runBlocking {
        val draft = VoiceCommandParser.parse("昨天买菜花了 5 元", context())
        assertTrue(draft.ready)
        assertEquals(TxnType.EXPENSE, draft.type)
        assertEquals(500L, draft.amountCents)
        assertEquals(VoiceCategoryTarget.New("买菜", CategoryType.EXPENSE), draft.category)
        assertEquals(today - 1, draft.occurredOn)

        val beforeCount = db.txnDao().count()
        val result = success(confirm(draft))
        assertEquals(500L, result.amountCents)
        assertEquals("买菜", result.createdCategoryName)
        assertEquals("买菜", result.categoryName)
        assertNotNull(result.categoryId)

        val category = db.categoryDao().getById(result.categoryId!!)!!
        assertEquals("买菜", category.name)
        assertEquals(CategoryType.EXPENSE, category.type)
        assertEquals(CreateCategoryUseCase.DEFAULT_ICON, category.icon)
        assertFalse(category.archived)
        val allExpense = db.categoryDao().getAllByType(CategoryType.EXPENSE)
        assertEquals(category.id, allExpense.last().id)
        assertEquals(beforeCount + 1, db.txnDao().count())

        val txn = db.txnDao().getById(result.txnId)!!
        assertEquals(TxnType.EXPENSE, txn.type)
        assertEquals(500L, txn.amount)
        assertEquals(result.categoryId, txn.categoryId)
        assertEquals(accountWechat, txn.accountId)
        assertEquals(today - 1, txn.occurredOn)
        assertNull("历史日期不写发生时间", txn.occurredTime)
        assertEquals("买菜", txn.note)
        assertNull(txn.deletedAt)
    }

    @Test
    fun confirmReusesExistingCategoryWithoutDuplicate() = runBlocking {
        val categoryCount = db.categoryDao().count()
        // 已有「餐饮」：同义词「午饭」归入已有分类，不新建
        val lunch = VoiceCommandParser.parse("午饭花了二十", context())
        assertEquals(VoiceCategoryTarget.Existing(db.categoryDao().getByTypeAndName(CategoryType.EXPENSE, "餐饮")!!.id, "餐饮", CategoryType.EXPENSE), lunch.category)
        val lunchResult = success(confirm(lunch))
        assertNull(lunchResult.createdCategoryName)
        assertEquals("餐饮", lunchResult.categoryName)
        assertEquals(categoryCount, db.categoryDao().count())
        assertEquals(today, db.txnDao().getById(lunchResult.txnId)!!.occurredOn)
        assertNotNull("今天的流水记当前分钟", db.txnDao().getById(lunchResult.txnId)!!.occurredTime)

        // 精确同名已有分类「交通」：不新建
        val taxi = VoiceCommandParser.parse("交通 5元", context())
        assertEquals(VoiceCategoryTarget.Existing(transportCat, "交通", CategoryType.EXPENSE), taxi.category)
        val taxiResult = success(confirm(taxi))
        assertEquals(transportCat, taxiResult.categoryId)
        assertNull(taxiResult.createdCategoryName)
        assertEquals(categoryCount, db.categoryDao().count())
    }

    @Test
    fun confirmAmountOnlyFallsBackToOther() = runBlocking {
        val categoryCount = db.categoryDao().count()
        val draft = VoiceCommandParser.parse("五块", context())
        assertTrue(draft.ready)
        assertNull(draft.category)
        assertEquals("", draft.keyword)

        val result = success(confirm(draft))
        assertEquals(otherExpenseCat, result.categoryId)
        assertEquals("其他", result.categoryName)
        assertNull(result.createdCategoryName)
        assertEquals(categoryCount, db.categoryDao().count())
        val txn = db.txnDao().getById(result.txnId)!!
        assertEquals(otherExpenseCat, txn.categoryId)
        assertEquals("", txn.note)
    }

    @Test
    fun confirmTransferWritesNoCategory() = runBlocking {
        val draft = VoiceCommandParser.parse("从储蓄卡转 500 到支付宝", context())
        assertEquals(TxnType.TRANSFER, draft.type)
        assertEquals(accountDebit, draft.accountId)
        assertEquals(accountAlipay, draft.toAccountId)
        assertNull(draft.category)

        val result = success(confirm(draft))
        assertNull(result.categoryId)
        assertNull(result.categoryName)
        assertNull(result.createdCategoryName)
        val txn = db.txnDao().getById(result.txnId)!!
        assertEquals(TxnType.TRANSFER, txn.type)
        assertEquals(50_000L, txn.amount)
        assertNull(txn.categoryId)
        assertEquals(accountDebit, txn.accountId)
        assertEquals(accountAlipay, txn.toAccountId)
    }

    @Test
    fun confirmRollsBackNewCategoryWhenTxnInvalid() = runBlocking {
        val draft = VoiceCommandParser.parse("买菜 5元", context())
        val txnCount = db.txnDao().count()
        val categoryCount = db.categoryDao().count()

        // 账户不存在：先创建分类后写入失败，事务回滚后分类不应残留
        val badAccount = draft.copy(accountId = 999_999L)
        val accountResult = confirm(badAccount)
        assertTrue(accountResult is ConfirmVoiceDraftUseCase.Result.Invalid)
        assertEquals(TxnValidationError.ACCOUNT_REQUIRED, (accountResult as ConfirmVoiceDraftUseCase.Result.Invalid).error)
        assertNull(db.categoryDao().getByTypeAndName(CategoryType.EXPENSE, "买菜"))
        assertEquals(categoryCount, db.categoryDao().count())
        assertEquals(txnCount, db.txnDao().count())

        // 新建分类名过长：拒绝且不写入流水
        val longName = draft.copy(category = VoiceCategoryTarget.New("一个超过八个字的分类名", CategoryType.EXPENSE))
        val nameResult = confirm(longName)
        assertTrue(nameResult is ConfirmVoiceDraftUseCase.Result.CategoryUnavailable)
        assertEquals("一个超过八个字的分类名", (nameResult as ConfirmVoiceDraftUseCase.Result.CategoryUnavailable).name)
        assertEquals(categoryCount, db.categoryDao().count())
        assertEquals(txnCount, db.txnDao().count())

        // 已有分类被归档：CategoryUnavailable
        db.categoryDao().setArchived(transportCat, true)
        val archivedDraft = draft.copy(
            category = VoiceCategoryTarget.Existing(transportCat, "交通", CategoryType.EXPENSE),
        )
        val archivedResult = confirm(archivedDraft)
        assertTrue(archivedResult is ConfirmVoiceDraftUseCase.Result.CategoryUnavailable)
        assertEquals(categoryCount, db.categoryDao().count())
        assertEquals(txnCount, db.txnDao().count())

        // 金额未就绪：AMOUNT 且不建分类
        val noAmount = draft.copy(amountCents = null, amountIssue = com.iwip.qingci.domain.model.VoiceAmountIssue.NO_AMOUNT)
        val amountResult = confirm(noAmount)
        assertTrue(amountResult is ConfirmVoiceDraftUseCase.Result.Invalid)
        assertEquals(TxnValidationError.AMOUNT, (amountResult as ConfirmVoiceDraftUseCase.Result.Invalid).error)
        assertNull(db.categoryDao().getByTypeAndName(CategoryType.EXPENSE, "买菜"))
    }

    @Test
    fun confirmSameAccountTransferRejected() = runBlocking {
        val draft = VoiceCommandParser.parse("从现金转 100 到现金", context()).copy(toAccountId = accountCash)
        val result = confirm(draft)
        assertTrue(result is ConfirmVoiceDraftUseCase.Result.Invalid)
        assertEquals(TxnValidationError.TRANSFER_SAME_ACCOUNT, (result as ConfirmVoiceDraftUseCase.Result.Invalid).error)
    }

    @Test
    fun undoPhysicallyDeletesTxnClearsRefundRefsAndKeepsCategory() = runBlocking {
        val draft = VoiceCommandParser.parse("买菜 5元", context())
        val result = success(confirm(draft))
        val txnId = result.txnId
        val categoryId = result.categoryId!!

        // 构造一条退款引用该流水
        val now = System.currentTimeMillis()
        val refundId = db.txnDao().insert(
            TxnEntity(
                ledgerId = ledgerId,
                type = TxnType.REFUND,
                amount = 100L,
                categoryId = categoryId,
                accountId = accountWechat,
                toAccountId = null,
                occurredOn = today,
                occurredTime = null,
                note = "部分退款",
                receiptPath = null,
                recurringRuleId = null,
                refundOfTxnId = txnId,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            ),
        )

        assertTrue(undo(txnId))
        assertNull("物理删除：不进回收站", db.txnDao().getById(txnId))
        assertNotNull("空的新建分类保留给空分类清理", db.categoryDao().getById(categoryId))
        assertNull("退款引用被解除且退款行保留", db.txnDao().getById(refundId)!!.refundOfTxnId)
        assertFalse("重复撤销返回 false", undo(txnId))

        // 已软删除的流水不走语音物理撤销
        val softResult = success(confirm(VoiceCommandParser.parse("买菜 5元", context())))
        assertTrue(db.txnDao().softDelete(softResult.txnId, now) > 0)
        assertFalse(undo(softResult.txnId))
        assertNotNull(db.txnDao().getById(softResult.txnId))
    }

    @Test
    fun recordAliasUpsertsAndCountsHits() = runBlocking {
        assertTrue(recordAlias("买菜", transportCat))
        val first = db.voiceAliasDao().getByKeyword("买菜")!!
        assertEquals(transportCat, first.categoryId)
        assertEquals(1, first.hitCount)

        // 再次学习同一关键词：更新分类并累计次数，不新增行
        assertTrue(recordAlias(" 买 菜 ", expenseCat2))
        val second = db.voiceAliasDao().getByKeyword("买菜")!!
        assertEquals(expenseCat2, second.categoryId)
        assertEquals(2, second.hitCount)
        assertEquals(1, db.voiceAliasDao().count())
        assertTrue(second.updatedAt >= first.updatedAt)

        assertFalse("空关键词不写入", recordAlias("  ", transportCat))
        db.categoryDao().setArchived(incomeCat, true)
        assertFalse("归档分类不写入", recordAlias("工资", incomeCat))
        assertNull(db.voiceAliasDao().getByKeyword("工资"))
        assertFalse("不存在的分类不写入", recordAlias("买菜2", 999_999L))
    }

    @Test
    fun parserPrefersVoiceAliasFromRealDb() = runBlocking {
        assertTrue(recordAlias("买菜", transportCat))
        val draft = VoiceCommandParser.parse("买菜 5元", context())
        assertEquals(VoiceCategoryTarget.Existing(transportCat, "交通", CategoryType.EXPENSE), draft.category)
        val result = success(confirm(draft))
        assertEquals(transportCat, result.categoryId)
        assertNull(result.createdCategoryName)
        // 不应因别名命中而新建「买菜」分类
        assertNull(db.categoryDao().getByTypeAndName(CategoryType.EXPENSE, "买菜"))
    }

}
