package com.iwip.qingci.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.TestSettingsEnv
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.DeleteRecurringRuleResult
import com.iwip.qingci.domain.usecase.DeleteRecurringRuleUseCase
import com.iwip.qingci.domain.usecase.RecurringGenerationSummary
import com.iwip.qingci.domain.usecase.RecurringGenerator
import com.iwip.qingci.domain.usecase.RecurringRuleDraft
import com.iwip.qingci.domain.usecase.RecurringRuleError
import com.iwip.qingci.domain.usecase.SaveRecurringResult
import com.iwip.qingci.domain.usecase.SaveRecurringRuleUseCase
import com.iwip.qingci.domain.usecase.SetRecurringEnabledResult
import com.iwip.qingci.domain.usecase.SetRecurringEnabledUseCase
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
import java.time.LocalDate

/**
 * M3 周期记账数据层测试（设备 / 模拟器）：
 * 规则保存校验与首次出现日、编辑重算（不回溯）、生成器首次与跨期补记、删除后同日不补回、
 * 部分唯一索引冲突忽略、暂停不推进与恢复两种方式、end_on 终止、归档账本跳过、归档账户 / 分类自动停用、
 * 删除规则保留已生成流水并置空引用。
 */
@RunWith(AndroidJUnit4::class)
class M3RecurringTest {

    private lateinit var db: AppDatabase
    private lateinit var settingsEnv: TestSettingsEnv
    private lateinit var generator: RecurringGenerator
    private lateinit var saveRule: SaveRecurringRuleUseCase
    private lateinit var setEnabled: SetRecurringEnabledUseCase
    private lateinit var deleteRule: DeleteRecurringRuleUseCase

    private var expenseCat: Long = 0
    private var incomeCat: Long = 0
    private val accountIds = mutableListOf<Long>()

    private val seedLedgerId: Long = 1L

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
        expenseCat = categories.first { it.type == CategoryType.EXPENSE }.id
        incomeCat = categories.first { it.type == CategoryType.INCOME }.id
        accountIds += db.accountDao().observeActive(seedLedgerId).first().map { it.id }
        generator = RecurringGenerator(db)
        saveRule = SaveRecurringRuleUseCase(db, settingsEnv.ledgerRepository, generator)
        setEnabled = SetRecurringEnabledUseCase(db, settingsEnv.ledgerRepository, generator)
        deleteRule = DeleteRecurringRuleUseCase(db)
    }

    @After
    fun tearDown() {
        settingsEnv.close()
        db.close()
    }

    private fun day(year: Int, month: Int, dayOfMonth: Int): Long =
        LocalDate.of(year, month, dayOfMonth).toEpochDay()

    private fun draft(
        type: TxnType = TxnType.EXPENSE,
        amountCents: Long = 300_000,
        categoryId: Long? = expenseCat,
        categoryType: CategoryType? = CategoryType.EXPENSE,
        accountId: Long? = accountIds.firstOrNull(),
        toAccountId: Long? = null,
        note: String = "房租",
        freq: RecurrenceFreq = RecurrenceFreq.MONTHLY,
        intervalN: Int = 1,
        weekday: Int? = null,
        dayOfMonth: Int? = 5,
        monthOfYear: Int? = null,
        startOn: Long,
        endOn: Long? = null,
    ): RecurringRuleDraft = RecurringRuleDraft(
        type = type,
        amountCents = amountCents,
        categoryId = categoryId,
        categoryType = categoryType,
        accountId = accountId,
        toAccountId = toAccountId,
        note = note,
        freq = freq,
        intervalN = intervalN,
        weekday = weekday,
        dayOfMonth = dayOfMonth,
        monthOfYear = monthOfYear,
        startOn = startOn,
        endOn = endOn,
    )

    private suspend fun createRule(
        today: Long,
        draft: RecurringRuleDraft,
    ): SaveRecurringResult.Saved {
        val result = saveRule(null, draft, today)
        assertTrue("保存规则失败：$result", result is SaveRecurringResult.Saved)
        return result as SaveRecurringResult.Saved
    }

    private suspend fun txnsOfRule(ruleId: Long): List<TxnEntity> =
        db.txnDao().getAllRows().filter { it.recurringRuleId == ruleId }.sortedBy { it.occurredOn }

    @Test
    fun saveRule_validatesRefs_andComputesFirstOccurrence() = runBlocking {
        // 金额非法
        assertEquals(
            SaveRecurringResult.Invalid(RecurringRuleError.AMOUNT),
            saveRule(null, draft(startOn = day(2026, 1, 1), amountCents = 0), day(2026, 1, 1)),
        )
        // 分类已归档 → CATEGORY_INVALID
        db.categoryDao().setArchived(expenseCat, true)
        assertEquals(
            SaveRecurringResult.Invalid(RecurringRuleError.CATEGORY_INVALID),
            saveRule(null, draft(startOn = day(2026, 1, 1)), day(2026, 1, 1)),
        )
        db.categoryDao().setArchived(expenseCat, false)
        // 账户已归档 → ACCOUNT_INVALID
        val archivedAccount = accountIds[1]
        db.accountDao().setArchived(archivedAccount, true)
        assertEquals(
            SaveRecurringResult.Invalid(RecurringRuleError.ACCOUNT_INVALID),
            saveRule(null, draft(startOn = day(2026, 1, 1), accountId = archivedAccount), day(2026, 1, 1)),
        )
        db.accountDao().setArchived(archivedAccount, false)

        // 每月 5 日、开始于 2026-01-20（目标日已过）：首次落在 2026-02-05，不生成
        val future = createRule(
            today = day(2026, 1, 20),
            draft = draft(startOn = day(2026, 1, 20), dayOfMonth = 5, note = "  房租  "),
        )
        assertTrue(future.created)
        assertEquals(0, future.generated)
        val saved = db.recurringRuleDao().getById(future.id)!!
        assertEquals(day(2026, 2, 5), saved.nextRunOn)
        assertEquals(day(2026, 1, 20), saved.startOn)
        assertEquals("房租", saved.note)
        assertTrue(saved.enabled)
        assertNull(saved.lastGeneratedOn)
        assertEquals(seedLedgerId, saved.ledgerId)
        assertTrue(txnsOfRule(future.id).isEmpty())

        // 开始日期今天、每月 5 日：2026-01-05 立刻补记 1 笔，next_run_on 推进到 2/5
        val due = createRule(
            today = day(2026, 1, 20),
            draft = draft(startOn = day(2026, 1, 1), dayOfMonth = 5, amountCents = 123_400, note = "房租"),
        )
        assertTrue(due.created)
        assertEquals(1, due.generated)
        val dueRule = db.recurringRuleDao().getById(due.id)!!
        assertEquals(day(2026, 2, 5), dueRule.nextRunOn)
        assertEquals(day(2026, 1, 5), dueRule.lastGeneratedOn)
        val generated = txnsOfRule(due.id)
        assertEquals(1, generated.size)
        val txn = generated.single()
        assertEquals(TxnType.EXPENSE, txn.type)
        assertEquals(123_400L, txn.amount)
        assertEquals(day(2026, 1, 5), txn.occurredOn)
        assertEquals("房租", txn.note)
        assertNull(txn.occurredTime)
        assertNull(txn.receiptPath)
        assertNull(txn.deletedAt)
        assertEquals(expenseCat, txn.categoryId)
        assertEquals(due.id, txn.recurringRuleId)

        // 每周一、开始于周三 2026-01-07：首次为 2026-01-12（未到期不生成）
        val weekly = createRule(
            today = day(2026, 1, 7),
            draft = draft(
                startOn = day(2026, 1, 7),
                freq = RecurrenceFreq.WEEKLY,
                weekday = 1,
                dayOfMonth = null,
            ),
        )
        assertEquals(day(2026, 1, 12), db.recurringRuleDao().getById(weekly.id)!!.nextRunOn)
        assertEquals(0, weekly.generated)

        // 转账规则：category_id 为空、to_account_id 写入，保存成功
        val transfer = createRule(
            today = day(2026, 1, 1),
            draft = draft(
                type = TxnType.TRANSFER,
                categoryId = null,
                categoryType = null,
                accountId = accountIds[0],
                toAccountId = accountIds[2],
                startOn = day(2026, 2, 1),
            ),
        )
        val transferRule = db.recurringRuleDao().getById(transfer.id)!!
        assertNull(transferRule.categoryId)
        assertEquals(accountIds[2], transferRule.toAccountId)

        // 列表排序：启用在前（next_run_on 升序），暂停的排后
        setEnabled(due.id, enabled = false, today = day(2026, 1, 20))
        val ordered = db.recurringRuleDao().observeByLedger(seedLedgerId).first()
        assertTrue(ordered.first { it.id == future.id }.enabled)
        assertEquals(ordered.last().id, due.id)
        assertFalse(ordered.last().enabled)
    }

    @Test
    fun editRule_keepsGeneratedTxns_andRecalculatesNextRunFromOldNext() = runBlocking {
        val created = createRule(
            today = day(2026, 1, 10),
            draft = draft(startOn = day(2026, 1, 1), dayOfMonth = 5, amountCents = 300_000, note = "房租"),
        )
        assertEquals(1, created.generated)
        assertEquals(day(2026, 2, 5), db.recurringRuleDao().getById(created.id)!!.nextRunOn)

        // 只改金额 / 备注：计划不变（next_run_on 仍为 2/5），已生成流水保持原值
        val editedText = saveRule(
            ruleId = created.id,
            draft = draft(
                startOn = day(2026, 1, 1),
                dayOfMonth = 5,
                amountCents = 350_000,
                note = "新房租",
            ),
            today = day(2026, 1, 10),
        )
        assertEquals(SaveRecurringResult.Saved(created.id, created = false, generated = 0), editedText)
        val afterText = db.recurringRuleDao().getById(created.id)!!
        assertEquals(350_000L, afterText.amount)
        assertEquals("新房租", afterText.note)
        assertEquals(day(2026, 2, 5), afterText.nextRunOn)
        val oldTxn = txnsOfRule(created.id).single()
        assertEquals(300_000L, oldTxn.amount)
        assertEquals("房租", oldTxn.note)
        assertEquals(day(2026, 1, 5), oldTxn.occurredOn)

        // 改频率字段（5 日 → 20 日）：按新规则重算「≥ 原 next_run_on（2/5）的第一个匹配日」= 2/20，不回溯
        val editedDay = saveRule(
            ruleId = created.id,
            draft = draft(
                startOn = day(2026, 1, 1),
                dayOfMonth = 20,
                amountCents = 350_000,
                note = "新房租",
            ),
            today = day(2026, 1, 25),
        )
        assertEquals(SaveRecurringResult.Saved(created.id, created = false, generated = 0), editedDay)
        val afterDay = db.recurringRuleDao().getById(created.id)!!
        assertEquals(day(2026, 2, 20), afterDay.nextRunOn)
        assertEquals(1, txnsOfRule(created.id).size)
        assertEquals(day(2026, 1, 5), txnsOfRule(created.id).single().occurredOn)

        // 改成每日：新 next_run_on = 原 next_run_on（2/20）当天的每日首项 2/20；若今天已到 2/20 立即补记
        val editedDaily = saveRule(
            ruleId = created.id,
            draft = draft(
                startOn = day(2026, 1, 1),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                amountCents = 350_000,
            ),
            today = day(2026, 2, 20),
        )
        assertEquals(SaveRecurringResult.Saved(created.id, created = false, generated = 1), editedDaily)
        val afterDaily = db.recurringRuleDao().getById(created.id)!!
        assertEquals(day(2026, 2, 21), afterDaily.nextRunOn)
        assertEquals(day(2026, 2, 20), afterDaily.lastGeneratedOn)
        assertEquals(listOf(day(2026, 1, 5), day(2026, 2, 20)), txnsOfRule(created.id).map { it.occurredOn })

        // 编辑不存在的规则
        assertEquals(
            SaveRecurringResult.Invalid(RecurringRuleError.NOT_FOUND),
            saveRule(99999L, draft(startOn = day(2026, 1, 1)), day(2026, 2, 20)),
        )
    }

    @Test
    fun generator_catchesUpAcrossPeriods_clampsMonthEnd_andIsIdempotent() = runBlocking {
        val created = createRule(
            today = day(2026, 1, 31),
            draft = draft(startOn = day(2026, 1, 31), dayOfMonth = 31, amountCents = 100_000, note = "月租"),
        )
        assertEquals(1, created.generated)
        assertEquals(day(2026, 2, 28), db.recurringRuleDao().getById(created.id)!!.nextRunOn)

        // 模拟应用多日未打开：4/30 启动 → 补记 2/28、3/31、4/30
        val summary = generator.generate(day(2026, 4, 30))
        assertEquals(3, summary.generated)
        assertEquals(0, summary.skipped)
        val rule = db.recurringRuleDao().getById(created.id)!!
        assertEquals(day(2026, 5, 31), rule.nextRunOn)
        assertEquals(day(2026, 4, 30), rule.lastGeneratedOn)
        assertEquals(
            listOf(
                day(2026, 1, 31),
                day(2026, 2, 28),
                day(2026, 3, 31),
                day(2026, 4, 30),
            ),
            txnsOfRule(created.id).map { it.occurredOn },
        )

        // 幂等：同一天再次运行无变化
        val again = generator.generate(day(2026, 4, 30))
        assertEquals(0, again.generated)
        assertEquals(4, txnsOfRule(created.id).size)

        // 暂停月度规则，避免后续跨年场景被它补记干扰
        assertTrue(setEnabled(created.id, enabled = false, today = day(2026, 4, 30)) is SetRecurringEnabledResult.Updated)

        // 跨年：每日规则从 12-30 到次年 1-02，共 4 笔
        val daily = createRule(
            today = day(2026, 12, 30),
            draft = draft(
                startOn = day(2026, 12, 30),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                note = "早餐",
            ),
        )
        assertEquals(1, daily.generated)
        val yearEnd = generator.generate(day(2027, 1, 2))
        assertEquals(3, yearEnd.generated)
        assertEquals(
            listOf(day(2026, 12, 30), day(2026, 12, 31), day(2027, 1, 1), day(2027, 1, 2)),
            txnsOfRule(daily.id).map { it.occurredOn },
        )
        assertEquals(day(2027, 1, 3), db.recurringRuleDao().getById(daily.id)!!.nextRunOn)
    }

    @Test
    fun generator_doesNotRegenerateDeletedTxn_andUniqueIndexIgnoresDuplicate() = runBlocking {
        val created = createRule(
            today = day(2026, 3, 1),
            draft = draft(
                startOn = day(2026, 3, 1),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                note = "订阅",
            ),
        )
        assertEquals(1, created.generated)
        val txn = txnsOfRule(created.id).single()

        // 用户软删除该周期流水（进回收站）
        assertEquals(1, db.txnDao().softDelete(txn.id, deletedAt = 5_000L))
        // 模拟生成器再次从同一天重跑（例如 next_run_on 被回退）：查重含已删除行 → 不补回
        val rule = db.recurringRuleDao().getById(created.id)!!
        db.recurringRuleDao().update(rule.copy(nextRunOn = day(2026, 3, 1)))
        val rerun = generator.generate(day(2026, 3, 1))
        assertEquals(0, rerun.generated)
        assertEquals(1, rerun.skipped)
        val rows = txnsOfRule(created.id)
        assertEquals(1, rows.size)
        assertNotNull(rows.single().deletedAt)
        // 仍推进 next_run_on，避免每次启动重复查重
        assertEquals(day(2026, 3, 2), db.recurringRuleDao().getById(created.id)!!.nextRunOn)

        // 部分唯一索引 idx_txn_recurring_active 兜底：同规则同日的未删除流水唯一，第二次 INSERT OR IGNORE 返回 -1
        val active = txn.copy(
            id = 0,
            occurredOn = day(2026, 3, 1),
            deletedAt = null,
            recurringRuleId = created.id,
        )
        assertTrue(db.txnDao().insertIgnore(active) > 0)
        assertEquals(-1L, db.txnDao().insertIgnore(active))
        assertEquals(2, txnsOfRule(created.id).size)
    }

    @Test
    fun pauseResume_continueOrRestart_endOnTermination() = runBlocking {
        // 每日规则 2026-02-01 起
        val created = createRule(
            today = day(2026, 2, 1),
            draft = draft(
                startOn = day(2026, 2, 1),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                amountCents = 500,
                note = "地铁",
            ),
        )
        assertEquals(1, created.generated)
        assertEquals(day(2026, 2, 2), db.recurringRuleDao().getById(created.id)!!.nextRunOn)

        // 暂停：不推进 next_run_on，也不生成流水
        val paused = setEnabled(created.id, enabled = false, today = day(2026, 2, 1))
        assertEquals(SetRecurringEnabledResult.Updated(enabled = false, generated = 0), paused)
        assertEquals(day(2026, 2, 2), db.recurringRuleDao().getById(created.id)!!.nextRunOn)
        assertFalse(db.recurringRuleDao().getById(created.id)!!.enabled)
        val duringPause = generator.generate(day(2026, 2, 5))
        assertEquals(0, duringPause.generated)
        assertEquals(1, txnsOfRule(created.id).size)

        // 恢复：从上次继续 → 补记 2/2 ~ 2/5 共 4 笔
        val resumed = setEnabled(created.id, enabled = true, restartFromToday = false, today = day(2026, 2, 5))
        assertEquals(SetRecurringEnabledResult.Updated(enabled = true, generated = 4), resumed)
        assertEquals(
            listOf(day(2026, 2, 1), day(2026, 2, 2), day(2026, 2, 3), day(2026, 2, 4), day(2026, 2, 5)),
            txnsOfRule(created.id).map { it.occurredOn },
        )
        assertEquals(day(2026, 2, 6), db.recurringRuleDao().getById(created.id)!!.nextRunOn)

        // 再暂停到 2/10，恢复时选择「从今天重新开始」：不补 2/6 ~ 2/9，next_run_on = 2/10 并补记 2/10 一笔
        setEnabled(created.id, enabled = false, today = day(2026, 2, 5))
        assertEquals(0, generator.generate(day(2026, 2, 10)).generated)
        val restarted = setEnabled(created.id, enabled = true, restartFromToday = true, today = day(2026, 2, 10))
        assertEquals(SetRecurringEnabledResult.Updated(enabled = true, generated = 1), restarted)
        assertEquals(
            listOf(
                day(2026, 2, 1),
                day(2026, 2, 2),
                day(2026, 2, 3),
                day(2026, 2, 4),
                day(2026, 2, 5),
                day(2026, 2, 10),
            ),
            txnsOfRule(created.id).map { it.occurredOn },
        )
        assertEquals(day(2026, 2, 11), db.recurringRuleDao().getById(created.id)!!.nextRunOn)

        // 暂停每日规则，避免影响 end_on 场景的补记计数
        setEnabled(created.id, enabled = false, today = day(2026, 2, 10))

        // 结束日期（end_on）终止：3/1 ~ 3/3 每日规则，3/5 启动只补 3 笔；之后运行不再生成
        val ended = createRule(
            today = day(2026, 3, 1),
            draft = draft(
                startOn = day(2026, 3, 1),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                endOn = day(2026, 3, 3),
                amountCents = 800,
                note = "定期",
            ),
        )
        assertEquals(1, ended.generated)
        val toEnd = generator.generate(day(2026, 3, 5))
        assertEquals(2, toEnd.generated)
        assertEquals(
            listOf(day(2026, 3, 1), day(2026, 3, 2), day(2026, 3, 3)),
            txnsOfRule(ended.id).map { it.occurredOn },
        )
        val endedRule = db.recurringRuleDao().getById(ended.id)!!
        assertEquals(day(2026, 3, 4), endedRule.nextRunOn)
        assertTrue(endedRule.endOn == day(2026, 3, 3))
        val afterEnd = generator.generate(day(2026, 3, 20))
        assertEquals(0, afterEnd.generated)
        assertEquals(3, txnsOfRule(ended.id).size)
        // 已过结束日期但 next_run_on 仍推进到 3/4（超过 end_on 后循环不再进入，规则保持原样）
        assertEquals(day(2026, 3, 4), db.recurringRuleDao().getById(ended.id)!!.nextRunOn)
    }

    @Test
    fun generator_skipsArchivedLedger_andAutoDisablesBrokenRefs() = runBlocking {
        // ---- 归档账本：跳过且不推进 next_run_on ----
        val ledger2Id = db.ledgerDao().insert(
            LedgerEntity(
                name = "第二账本",
                icon = "book",
                isDefault = false,
                sortOrder = 1,
                archived = true,
                createdAt = 1L,
            ),
        )
        val acc2 = db.accountDao().insert(
            AccountEntity(
                ledgerId = ledger2Id,
                name = "现金",
                type = AccountType.CASH,
                icon = "cash",
                color = "#2E7D6B",
                sortOrder = 0,
            ),
        )
        val ledger2Rule = db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ledgerId = ledger2Id,
                type = TxnType.EXPENSE,
                amount = 10_000,
                categoryId = expenseCat,
                accountId = acc2,
                note = "归档账本",
                freq = RecurrenceFreq.DAILY,
                intervalN = 1,
                startOn = day(2026, 2, 1),
                nextRunOn = day(2026, 2, 1),
                enabled = true,
            ),
        )
        val archivedSummary = generator.generate(day(2026, 2, 5))
        assertEquals(0, archivedSummary.generated)
        assertEquals(0, archivedSummary.rulesProcessed)
        assertEquals(0, archivedSummary.disabledRules)
        assertTrue(txnsOfRule(ledger2Rule).isEmpty())
        val stillRule = db.recurringRuleDao().getById(ledger2Rule)!!
        assertTrue(stillRule.enabled)
        assertEquals(day(2026, 2, 1), stillRule.nextRunOn)

        // ---- 归档账户（绕过账户归档用例直接置 archived，模拟恢复备份等场景）：生成器自动停用 ----
        val brokenAccountRule = createRule(
            today = day(2026, 3, 1),
            draft = draft(
                startOn = day(2026, 3, 5),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                accountId = accountIds[3],
                note = "失效账户",
            ),
        )
        db.accountDao().setArchived(accountIds[3], true)
        val brokenSummary = generator.generate(day(2026, 3, 10))
        assertEquals(1, brokenSummary.disabledRules)
        assertEquals(0, brokenSummary.generated)
        val disabledRule = db.recurringRuleDao().getById(brokenAccountRule.id)!!
        assertFalse(disabledRule.enabled)
        assertEquals(day(2026, 3, 5), disabledRule.nextRunOn)
        assertTrue(txnsOfRule(brokenAccountRule.id).isEmpty())
        // 恢复账户后尝试启用：需用户手动恢复规则（禁用状态下恢复用例校验引用）
        db.accountDao().setArchived(accountIds[3], false)
        val reEnabled = setEnabled(brokenAccountRule.id, enabled = true, today = day(2026, 3, 10))
        assertEquals(SetRecurringEnabledResult.Updated(enabled = true, generated = 6), reEnabled)
        assertEquals(6, txnsOfRule(brokenAccountRule.id).size) // 3/5 ~ 3/10
        // 暂停已恢复的规则，隔离后续归档分类场景
        setEnabled(brokenAccountRule.id, enabled = false, today = day(2026, 3, 10))

        // ---- 归档分类：生成器自动停用引用规则 ----
        val otherCat = db.categoryDao().observeAll().first().first { it.type == CategoryType.EXPENSE && it.id != expenseCat && !it.archived }.id
        val brokenCatRule = createRule(
            today = day(2026, 4, 1),
            draft = draft(
                startOn = day(2026, 4, 5),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                categoryId = otherCat,
                note = "失效分类",
            ),
        )
        db.categoryDao().setArchived(otherCat, true)
        val brokenCatSummary = generator.generate(day(2026, 4, 10))
        assertEquals(1, brokenCatSummary.disabledRules)
        assertEquals(0, brokenCatSummary.generated)
        assertFalse(db.recurringRuleDao().getById(brokenCatRule.id)!!.enabled)
        assertTrue(txnsOfRule(brokenCatRule.id).isEmpty())
    }

    @Test
    fun setEnabled_rejectsArchivedRefs_orMissingRule() = runBlocking {
        val created = createRule(
            today = day(2026, 5, 1),
            draft = draft(
                startOn = day(2026, 5, 5),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                accountId = accountIds[4],
            ),
        )
        // 先暂停
        assertTrue(setEnabled(created.id, enabled = false, today = day(2026, 5, 1)) is SetRecurringEnabledResult.Updated)
        // 账户归档后恢复被拒，规则保持暂停
        db.accountDao().setArchived(accountIds[4], true)
        assertEquals(
            SetRecurringEnabledResult.Invalid(SetRecurringEnabledResult.Error.ACCOUNT_INVALID),
            setEnabled(created.id, enabled = true, today = day(2026, 5, 10)),
        )
        assertFalse(db.recurringRuleDao().getById(created.id)!!.enabled)
        db.accountDao().setArchived(accountIds[4], false)

        // 不存在的规则
        assertEquals(
            SetRecurringEnabledResult.Invalid(SetRecurringEnabledResult.Error.NOT_FOUND),
            setEnabled(99999L, enabled = true, today = day(2026, 5, 10)),
        )
    }

    @Test
    fun deleteRule_detachesGeneratedTxns_andKeepsThem() = runBlocking {
        val created = createRule(
            today = day(2026, 6, 1),
            draft = draft(
                startOn = day(2026, 6, 1),
                freq = RecurrenceFreq.DAILY,
                dayOfMonth = null,
                amountCents = 2_000,
                note = "咖啡",
            ),
        )
        val generatorSummary: RecurringGenerationSummary = generator.generate(day(2026, 6, 3))
        assertEquals(2, generatorSummary.generated)
        assertEquals(3, txnsOfRule(created.id).size)

        // 软删除其中一笔，删除规则时同样清空引用
        val firstTxn = txnsOfRule(created.id).first()
        db.txnDao().softDelete(firstTxn.id, deletedAt = 9_000L)

        val result = deleteRule(created.id)
        assertEquals(DeleteRecurringRuleResult.Deleted(keptTxnCount = 3), result)
        assertNull(db.recurringRuleDao().getById(created.id))
        val rows = db.txnDao().getAllRows().filter { it.ledgerId == seedLedgerId }
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.recurringRuleId == null })
        assertTrue(rows.all { it.note == "咖啡" && it.amount == 2_000L })
        assertEquals(1, rows.count { it.deletedAt != null })

        // 再次删除 → NOT_FOUND
        assertEquals(
            DeleteRecurringRuleResult.Invalid(DeleteRecurringRuleResult.Error.NOT_FOUND),
            deleteRule(created.id),
        )
        // 生成器不再补记（规则已删）
        assertEquals(0, generator.generate(day(2026, 6, 10)).generated)
    }
}
