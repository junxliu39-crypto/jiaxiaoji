package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.receipt.ReceiptPaths
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.ArchiveLedgerResult
import com.iwip.qingci.domain.usecase.ArchiveLedgerUseCase
import com.iwip.qingci.domain.usecase.DeleteLedgerResult
import com.iwip.qingci.domain.usecase.DeleteLedgerUseCase
import com.iwip.qingci.domain.usecase.ReorderLedgersUseCase
import com.iwip.qingci.domain.usecase.RestoreLedgerResult
import com.iwip.qingci.domain.usecase.RestoreLedgerUseCase
import com.iwip.qingci.domain.usecase.SaveLedgerResult
import com.iwip.qingci.domain.usecase.SaveLedgerUseCase
import com.iwip.qingci.domain.usecase.SelectLedgerUseCase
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
import java.io.File
import java.time.YearMonth

/**
 * M3 账本管理数据层测试（设备 / 模拟器）：
 * 新建 / 编辑校验（≤10 字、未归档不重名、已归档不参与）、当前账本解析与切换、
 * 至少保留一个未归档账本、归档自动切换、恢复排末尾、彻底删除级联五表并清理收据文件、
 * 拖拽排序持久化与集合不一致忽略、引用统计口径。
 */
@RunWith(AndroidJUnit4::class)
class M3LedgerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv
    private lateinit var receiptStore: ReceiptStore

    private lateinit var saveLedger: SaveLedgerUseCase
    private lateinit var selectLedger: SelectLedgerUseCase
    private lateinit var archiveLedger: ArchiveLedgerUseCase
    private lateinit var restoreLedger: RestoreLedgerUseCase
    private lateinit var deleteLedger: DeleteLedgerUseCase
    private lateinit var reorderLedgers: ReorderLedgersUseCase

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        settingsEnv = TestSettingsEnv(context, db.ledgerDao())
        receiptStore = ReceiptStore(context)
        assertTrue(DatabaseSeeder(db).completeOnboarding(emptySet()))
        saveLedger = SaveLedgerUseCase(db)
        selectLedger = SelectLedgerUseCase(db.ledgerDao(), settingsEnv.settingsRepository)
        archiveLedger = ArchiveLedgerUseCase(db, settingsEnv.settingsRepository)
        restoreLedger = RestoreLedgerUseCase(db)
        deleteLedger = DeleteLedgerUseCase(db, receiptStore, settingsEnv.settingsRepository)
        reorderLedgers = ReorderLedgersUseCase(db)
    }

    @After
    fun tearDown() {
        receiptStore.clearAll()
        settingsEnv.close()
        db.close()
    }

    private suspend fun activeNames(): List<String> =
        db.ledgerDao().getAllRows()
            .filter { !it.archived }
            .sortedWith(compareBy({ it.sortOrder }, { it.id }))
            .map { it.name }

    private suspend fun createLedger(name: String, icon: String = "book"): Long {
        val result = saveLedger(null, name, icon)
        assertTrue("新建账本失败：$result", result is SaveLedgerResult.Saved)
        return (result as SaveLedgerResult.Saved).id
    }

    @Test
    fun saveLedger_validatesName_andRejectsActiveDuplicates() = runBlocking {
        assertEquals(
            SaveLedgerResult.Error.EMPTY_NAME,
            (saveLedger(null, "   ", "book") as SaveLedgerResult.Invalid).error,
        )
        assertEquals(
            SaveLedgerResult.Error.NAME_TOO_LONG,
            (saveLedger(null, "一二三四五六七八九十一", "book") as SaveLedgerResult.Invalid).error,
        )
        // 归一化（去空白 + 大小写不敏感）后与种子账本重名
        assertEquals(
            SaveLedgerResult.Error.DUPLICATE_NAME,
            (saveLedger(null, " 日常 账本 ", "book") as SaveLedgerResult.Invalid).error,
        )

        // 恰好 10 字（按码点计）可创建：默认排到未归档末尾，非 is_default
        val created = saveLedger(null, "一二三四五六七八九十", "plane") as SaveLedgerResult.Saved
        assertTrue(created.created)
        val row = db.ledgerDao().getById(created.id)!!
        assertEquals("一二三四五六七八九十", row.name)
        assertEquals("plane", row.icon)
        assertFalse(row.isDefault)
        assertFalse(row.archived)
        assertEquals(1, row.sortOrder)

        // 重名带首尾空格同样拦截
        assertEquals(
            SaveLedgerResult.Error.DUPLICATE_NAME,
            (saveLedger(null, "一二三四五六七八九十 ", "book") as SaveLedgerResult.Invalid).error,
        )

        // 图标留空回落默认图标，名称归一化入库
        val second = saveLedger(null, " Trip 2026 ", " ") as SaveLedgerResult.Saved
        val secondRow = db.ledgerDao().getById(second.id)!!
        assertEquals("trip2026", secondRow.name)
        assertEquals("book", secondRow.icon)
        assertEquals(2, secondRow.sortOrder)

        // 编辑排除自身：保留原名只改图标
        val renamed = saveLedger(created.id, "一二三四五六七八九十", "wallet")
        assertEquals(SaveLedgerResult.Saved(created.id, created = false), renamed)
        val edited = db.ledgerDao().getById(created.id)!!
        assertEquals("wallet", edited.icon)
        assertEquals(1, edited.sortOrder)
        assertFalse(edited.isDefault)

        // 编辑改成其他未归档账本的名称 → 重名
        assertEquals(
            SaveLedgerResult.Error.DUPLICATE_NAME,
            (saveLedger(created.id, SeedData.DEFAULT_LEDGER_NAME, "wallet") as SaveLedgerResult.Invalid).error,
        )
        assertEquals(
            SaveLedgerResult.Error.NOT_FOUND,
            (saveLedger(99999L, "不存在", "book") as SaveLedgerResult.Invalid).error,
        )
    }

    @Test
    fun saveLedger_archivedNamesDoNotParticipate_andRestoreRejectsDuplicate() = runBlocking {
        val tripId = createLedger("旅行账本", "plane")
        assertTrue(archiveLedger(tripId) is ArchiveLedgerResult.Archived)

        // 已归档账本不参与重名校验：可新建同名未归档账本
        val newTripId = createLedger("旅行账本", "gift")
        val tripRows = db.ledgerDao().getAllRows().filter { it.name == "旅行账本" }
        assertEquals(2, tripRows.size)

        // 恢复时与现有未归档账本重名 → 拒绝，数据保持已归档
        val conflict = restoreLedger(tripId)
        assertTrue(conflict is RestoreLedgerResult.Failed)
        assertEquals(RestoreLedgerResult.Error.DUPLICATE_NAME, (conflict as RestoreLedgerResult.Failed).error)
        assertTrue(db.ledgerDao().getById(tripId)!!.archived)

        // 先给未归档账本改名，再恢复即可成功并排到未归档末尾
        assertTrue(saveLedger(newTripId, "新旅行", "gift") is SaveLedgerResult.Saved)
        val restored = restoreLedger(tripId)
        assertEquals(RestoreLedgerResult.Restored("旅行账本"), restored)
        assertEquals(
            listOf(SeedData.DEFAULT_LEDGER_NAME, "新旅行", "旅行账本"),
            activeNames(),
        )
    }

    @Test
    fun currentLedger_resolvesSelectionAndFallsBackToFirstActive() = runBlocking {
        val repo = settingsEnv.ledgerRepository
        val seedId = db.ledgerDao().getAllRows().single().id
        assertEquals(seedId, repo.observeCurrent().first()?.id)

        val tripId = createLedger("旅行账本", "plane")
        assertTrue(selectLedger(tripId))
        assertEquals(tripId, repo.observeCurrent().first()?.id)
        assertEquals(tripId, settingsEnv.settingsRepository.settings.first().currentLedgerId)
        assertFalse(selectLedger(99999L))

        // 归档当前账本：自动切换到下一个未归档账本
        val archived = archiveLedger(tripId)
        assertEquals(
            ArchiveLedgerResult.Archived("旅行账本", SeedData.DEFAULT_LEDGER_NAME),
            archived,
        )
        assertEquals(seedId, repo.observeCurrent().first()?.id)
        assertEquals(seedId, settingsEnv.settingsRepository.settings.first().currentLedgerId)
        assertFalse(selectLedger(tripId))

        // 选中值指向已归档 / 不存在的账本时，解析回退到排序最前的未归档账本
        settingsEnv.settingsRepository.setCurrentLedgerId(tripId)
        assertEquals(seedId, repo.observeCurrent().first()?.id)
        settingsEnv.settingsRepository.setCurrentLedgerId(99999L)
        assertEquals(seedId, repo.observeCurrent().first()?.id)
        assertEquals(seedId, repo.currentId())
    }

    @Test
    fun archiveLedger_requiresAtLeastOneActive_andNormalizesOrder() = runBlocking {
        val seedId = db.ledgerDao().getAllRows().single().id
        val first = createLedger("账本一")
        val second = createLedger("账本二")
        assertEquals(listOf(SeedData.DEFAULT_LEDGER_NAME, "账本一", "账本二"), activeNames())

        // 当前是种子账本：归档非当前账本不切换当前
        assertEquals(ArchiveLedgerResult.Archived("账本一", null), archiveLedger(first))
        assertTrue(db.ledgerDao().getById(first)!!.archived)
        val orderedRows = db.ledgerDao().getAllRows().sortedBy { it.sortOrder }
        assertEquals(listOf(seedId, second, first), orderedRows.map { it.id })
        assertEquals(listOf(0, 1, 2), orderedRows.map { it.sortOrder })

        assertEquals(
            ArchiveLedgerResult.Failed(ArchiveLedgerResult.Error.ALREADY_ARCHIVED),
            archiveLedger(first),
        )
        assertEquals(
            ArchiveLedgerResult.Failed(ArchiveLedgerResult.Error.NOT_FOUND),
            archiveLedger(99999L),
        )

        // 归档当前账本：自动切换到下一个未归档账本
        assertTrue(selectLedger(second))
        assertEquals(
            ArchiveLedgerResult.Archived("账本二", SeedData.DEFAULT_LEDGER_NAME),
            archiveLedger(second),
        )
        assertEquals(seedId, settingsEnv.settingsRepository.settings.first().currentLedgerId)

        // 至少保留一个未归档账本
        assertEquals(
            ArchiveLedgerResult.Failed(ArchiveLedgerResult.Error.LAST_ACTIVE),
            archiveLedger(seedId),
        )
        assertEquals(listOf(SeedData.DEFAULT_LEDGER_NAME), activeNames())
    }

    @Test
    fun restoreLedger_restoresOnlyArchived_toActiveEnd() = runBlocking {
        val first = createLedger("账本一")
        assertTrue(archiveLedger(first) is ArchiveLedgerResult.Archived)

        assertEquals(RestoreLedgerResult.Restored("账本一"), restoreLedger(first))
        assertFalse(db.ledgerDao().getById(first)!!.archived)
        assertEquals(
            listOf(SeedData.DEFAULT_LEDGER_NAME, "账本一"),
            activeNames(),
        )
        assertEquals(
            RestoreLedgerResult.Failed(RestoreLedgerResult.Error.NOT_ARCHIVED),
            restoreLedger(first),
        )
        assertEquals(
            RestoreLedgerResult.Failed(RestoreLedgerResult.Error.NOT_FOUND),
            restoreLedger(99999L),
        )
    }

    @Test
    fun deleteLedger_requiresArchived_andCascadesFiveTablesAndReceipts() = runBlocking {
        val seedId = db.ledgerDao().getAllRows().single().id
        val seedAccountCount = db.accountDao().countActive(seedId)
        val categoryCountBefore = db.categoryDao().count()
        assertTrue(seedAccountCount > 0)

        val ledgerId = createLedger("旅行账本", "plane")
        val accountId = db.accountDao().insert(
            AccountEntity(ledgerId = ledgerId, name = "旅行钱包", type = AccountType.CASH),
        )
        val archivedAccountId = db.accountDao().insert(
            AccountEntity(ledgerId = ledgerId, name = "旧卡", type = AccountType.DEBIT, archived = true),
        )
        val rel1 = ReceiptPaths.relativePath(YearMonth.of(2026, 12), "ledger-r1")
        val rel2 = ReceiptPaths.relativePath(YearMonth.of(2026, 12), "ledger-r2")
        listOf(rel1, rel2).forEach { rel ->
            val file = File(context.filesDir, rel)
            file.parentFile?.mkdirs()
            file.writeText("x")
        }
        val categoryId = db.categoryDao().getAllRows().first().id
        db.txnDao().insert(
            TxnEntity(
                ledgerId = ledgerId,
                type = TxnType.EXPENSE,
                amount = 100,
                categoryId = categoryId,
                accountId = accountId,
                occurredOn = 100L,
                receiptPath = rel1,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        val deletedTxnId = db.txnDao().insert(
            TxnEntity(
                ledgerId = ledgerId,
                type = TxnType.EXPENSE,
                amount = 200,
                categoryId = categoryId,
                accountId = accountId,
                occurredOn = 101L,
                receiptPath = rel2,
                createdAt = 1L,
                updatedAt = 1L,
                deletedAt = 2L,
            ),
        )
        db.budgetDao().insert(
            BudgetEntity(ledgerId = ledgerId, categoryId = null, amount = 100_000, effectiveFrom = 1L),
        )
        db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = ledgerId,
                type = TxnType.EXPENSE,
                amount = 500,
                categoryId = categoryId,
                accountId = accountId,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 1L,
                nextRunOn = 1L,
            ),
        )
        assertEquals(1, db.budgetDao().count())
        assertEquals(1, db.recurringRuleDao().count())

        // 未归档账本不可彻底删除
        assertEquals(
            DeleteLedgerResult.Invalid(DeleteLedgerResult.Error.NOT_ARCHIVED),
            deleteLedger(ledgerId),
        )
        assertTrue(archiveLedger(ledgerId) is ArchiveLedgerResult.Archived)
        // 模拟 DataStore 中当前账本残留指向该已归档账本
        settingsEnv.settingsRepository.setCurrentLedgerId(ledgerId)

        assertEquals(DeleteLedgerResult.Deleted("旅行账本"), deleteLedger(ledgerId))

        assertNull(db.ledgerDao().getById(ledgerId))
        assertTrue(db.txnDao().getAllRows().none { it.ledgerId == ledgerId })
        assertNull(db.txnDao().getById(deletedTxnId))
        assertTrue(db.accountDao().getAllRows().none { it.ledgerId == ledgerId })
        assertNull(db.accountDao().getById(archivedAccountId))
        assertTrue(db.budgetDao().getAllRows().none { it.ledgerId == ledgerId })
        assertTrue(db.recurringRuleDao().getAllRows().none { it.ledgerId == ledgerId })
        assertFalse(File(context.filesDir, rel1).exists())
        assertFalse(File(context.filesDir, rel2).exists())
        // 其他账本与全局分类不受影响
        assertEquals(seedAccountCount, db.accountDao().countActive(seedId))
        assertEquals(categoryCountBefore, db.categoryDao().count())
        assertNull(settingsEnv.settingsRepository.settings.first().currentLedgerId)

        assertEquals(
            DeleteLedgerResult.Invalid(DeleteLedgerResult.Error.NOT_FOUND),
            deleteLedger(ledgerId),
        )
        assertEquals(
            DeleteLedgerResult.Invalid(DeleteLedgerResult.Error.NOT_ARCHIVED),
            deleteLedger(seedId),
        )
    }

    @Test
    fun reorderLedgers_persistsActiveOrder_andIgnoresMismatch() = runBlocking {
        val seedId = db.ledgerDao().getAllRows().single().id
        val first = createLedger("账本一")
        val second = createLedger("账本二")

        reorderLedgers(listOf(second, seedId, first))
        assertEquals(
            listOf("账本二", SeedData.DEFAULT_LEDGER_NAME, "账本一"),
            activeNames(),
        )
        // 未显式选中过：当前账本回退到排序最前的未归档账本
        assertEquals(second, settingsEnv.ledgerRepository.observeCurrent().first()?.id)

        // 集合大小 / 成员不一致（并发变更）时忽略
        reorderLedgers(listOf(seedId, first))
        reorderLedgers(listOf(seedId, first, 99999L))
        assertEquals(
            listOf("账本二", SeedData.DEFAULT_LEDGER_NAME, "账本一"),
            activeNames(),
        )

        // 含已归档账本的集合同样忽略
        assertTrue(archiveLedger(first) is ArchiveLedgerResult.Archived)
        reorderLedgers(listOf(first, second, seedId))
        assertEquals(listOf("账本二", SeedData.DEFAULT_LEDGER_NAME), activeNames())
    }

    @Test
    fun ledgerUsage_countsRowsForListAndDeleteConfirm() = runBlocking {
        val seedId = db.ledgerDao().getAllRows().single().id
        val ledgerId = createLedger("旅行账本", "plane")
        val accountId = db.accountDao().insert(
            AccountEntity(ledgerId = ledgerId, name = "钱包", type = AccountType.CASH),
        )
        db.accountDao().insert(
            AccountEntity(ledgerId = ledgerId, name = "旧卡", type = AccountType.DEBIT, archived = true),
        )
        val categoryId = db.categoryDao().getAllRows().first().id
        db.txnDao().insert(
            TxnEntity(
                ledgerId = ledgerId,
                type = TxnType.EXPENSE,
                amount = 100,
                categoryId = categoryId,
                accountId = accountId,
                occurredOn = 100L,
                receiptPath = "receipts/2026-12/usage.webp",
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        db.txnDao().insert(
            TxnEntity(
                ledgerId = ledgerId,
                type = TxnType.EXPENSE,
                amount = 200,
                categoryId = categoryId,
                accountId = accountId,
                occurredOn = 101L,
                createdAt = 1L,
                updatedAt = 1L,
                deletedAt = 2L,
            ),
        )
        db.budgetDao().insert(
            BudgetEntity(ledgerId = ledgerId, categoryId = null, amount = 100_000, effectiveFrom = 1L),
        )
        db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = ledgerId,
                type = TxnType.EXPENSE,
                amount = 500,
                categoryId = categoryId,
                accountId = accountId,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 1L,
                nextRunOn = 1L,
            ),
        )

        val usages = db.ledgerDao().observeUsages().first()
        val usage = usages.first { it.ledgerId == ledgerId }
        assertEquals(2, usage.txnCount)
        assertEquals(1, usage.accountCount)
        assertEquals(1, usage.budgetCount)
        assertEquals(1, usage.ruleCount)
        assertEquals(1, usage.receiptCount)

        val seedUsage = usages.first { it.ledgerId == seedId }
        assertEquals(0, seedUsage.txnCount)
        assertEquals(db.accountDao().countActive(seedId), seedUsage.accountCount)
    }
}
