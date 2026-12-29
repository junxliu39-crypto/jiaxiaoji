package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.RecurringRules
import com.iwip.qingci.domain.model.TxnType
import javax.inject.Inject
import javax.inject.Singleton

/** 保存周期规则的结果。 */
sealed interface SaveRecurringResult {
    /** [created] 为 true 表示新建；[generated] 为保存后立即补记的流水笔数（未到期为 0）。 */
    data class Saved(val id: Long, val created: Boolean, val generated: Int) : SaveRecurringResult
    data class Invalid(val error: RecurringRuleError) : SaveRecurringResult
}

/**
 * 新建 / 编辑周期规则（方案 6.9）：
 * - 校验草稿（[RecurringRuleDraftValidator]）→ 解析引用（当前账本存在；账户 / 转入账户属当前账本且未归档；
 *   非转账分类存在、未归档且类型一致）；
 * - 新建：以 `start_on` 为锚点求第一个出现日作为 `next_run_on`（开始日期可晚于今天，晚于今天则保存后不生成）；
 * - 编辑：只影响 `next_run_on` 及之后的日期，已生成流水保持独立；备注 / 金额 / 分类 / 账户等修改不改变计划，
 *   只有 `freq / interval_n / weekday / day_of_month / month_of_year` 变化时，按新规则重算
 *   「≥ 原 next_run_on 的第一个匹配日」作为新 `next_run_on`，不回溯补生成；`start_on` 与启用状态保持不变；
 * - 保存后若规则启用且 `next_run_on <= 今天`，立即调用 [RecurringGenerator] 补记（跨期 / 补记历史当场生效）。
 */
@Singleton
class SaveRecurringRuleUseCase @Inject constructor(
    private val database: AppDatabase,
    private val ledgerRepository: CurrentLedgerRepository,
    private val recurringGenerator: RecurringGenerator,
) {
    suspend operator fun invoke(
        ruleId: Long?,
        draft: RecurringRuleDraft,
        today: Long = DateUtil.today(),
    ): SaveRecurringResult {
        RecurringRuleDraftValidator.validate(draft)?.let { return SaveRecurringResult.Invalid(it) }
        val ledgerId = ledgerRepository.currentId()
            ?: return SaveRecurringResult.Invalid(RecurringRuleError.NO_LEDGER)

        val account = draft.accountId?.let { database.accountDao().getById(it) }
        if (account == null || account.archived || account.ledgerId != ledgerId) {
            return SaveRecurringResult.Invalid(RecurringRuleError.ACCOUNT_INVALID)
        }
        val accountId = account.id
        val isTransfer = draft.type == TxnType.TRANSFER
        if (isTransfer) {
            val to = draft.toAccountId?.let { database.accountDao().getById(it) }
            if (to == null || to.archived || to.ledgerId != ledgerId || to.id == account.id) {
                return SaveRecurringResult.Invalid(RecurringRuleError.ACCOUNT_INVALID)
            }
        } else {
            val category = draft.categoryId?.let { database.categoryDao().getById(it) }
            val expected = if (draft.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            if (category == null || category.archived || category.type != expected) {
                return SaveRecurringResult.Invalid(RecurringRuleError.CATEGORY_INVALID)
            }
        }

        val weekday = if (draft.freq == RecurrenceFreq.WEEKLY) draft.weekday else null
        val dayOfMonth = if (draft.freq == RecurrenceFreq.MONTHLY || draft.freq == RecurrenceFreq.YEARLY) {
            draft.dayOfMonth
        } else {
            null
        }
        val monthOfYear = if (draft.freq == RecurrenceFreq.YEARLY) draft.monthOfYear else null

        val outcome = runCatching {
            database.withTransaction {
                val ruleDao = database.recurringRuleDao()
                if (ruleId != null) {
                    val existing = ruleDao.getById(ruleId)
                    if (existing == null || existing.ledgerId != ledgerId) {
                        return@withTransaction SaveOutcome.Invalid(RecurringRuleError.NOT_FOUND)
                    }
                    val edited = existing.copy(
                        type = draft.type,
                        amount = draft.amountCents,
                        categoryId = if (isTransfer) null else draft.categoryId,
                        accountId = accountId,
                        toAccountId = if (isTransfer) draft.toAccountId else null,
                        note = draft.note.trim(),
                        freq = draft.freq,
                        intervalN = draft.intervalN,
                        weekday = weekday,
                        dayOfMonth = dayOfMonth,
                        monthOfYear = monthOfYear,
                        endOn = draft.endOn,
                    )
                    val scheduleChanged = existing.freq != edited.freq ||
                        existing.intervalN != edited.intervalN ||
                        existing.weekday != edited.weekday ||
                        existing.dayOfMonth != edited.dayOfMonth ||
                        existing.monthOfYear != edited.monthOfYear
                    val nextRunOn = if (scheduleChanged) {
                        RecurringRules.firstOnOrAfter(RecurringRules.scheduleOf(edited), existing.nextRunOn)
                    } else {
                        existing.nextRunOn
                    }
                    val finalRule = edited.copy(nextRunOn = nextRunOn)
                    val rows = ruleDao.update(finalRule)
                    if (rows <= 0) {
                        SaveOutcome.Invalid(RecurringRuleError.NOT_FOUND)
                    } else {
                        SaveOutcome.Saved(
                            id = ruleId,
                            created = false,
                            shouldGenerate = finalRule.enabled && finalRule.nextRunOn <= today,
                        )
                    }
                } else {
                    val base = RecurringRuleEntity(
                        ledgerId = ledgerId,
                        type = draft.type,
                        amount = draft.amountCents,
                        categoryId = if (isTransfer) null else draft.categoryId,
                        accountId = accountId,
                        toAccountId = if (isTransfer) draft.toAccountId else null,
                        note = draft.note.trim(),
                        freq = draft.freq,
                        intervalN = draft.intervalN,
                        weekday = weekday,
                        dayOfMonth = dayOfMonth,
                        monthOfYear = monthOfYear,
                        startOn = draft.startOn,
                        endOn = draft.endOn,
                        nextRunOn = draft.startOn,
                        lastGeneratedOn = null,
                        enabled = true,
                    )
                    val first = RecurringRules.firstOnOrAfter(RecurringRules.scheduleOf(base), draft.startOn)
                    val inserted = base.copy(nextRunOn = first)
                    val id = ruleDao.insert(inserted)
                    SaveOutcome.Saved(
                        id = id,
                        created = true,
                        shouldGenerate = inserted.enabled && inserted.nextRunOn <= today,
                    )
                }
            }
        }.getOrElse { SaveOutcome.Invalid(RecurringRuleError.FAILED) }

        return when (outcome) {
            is SaveOutcome.Invalid -> SaveRecurringResult.Invalid(outcome.error)
            is SaveOutcome.Saved -> {
                val generated = if (outcome.shouldGenerate) {
                    runCatching { recurringGenerator.generate(today).generated }.getOrDefault(0)
                } else {
                    0
                }
                SaveRecurringResult.Saved(id = outcome.id, created = outcome.created, generated = generated)
            }
        }
    }

    private sealed interface SaveOutcome {
        data class Saved(val id: Long, val created: Boolean, val shouldGenerate: Boolean) : SaveOutcome
        data class Invalid(val error: RecurringRuleError) : SaveOutcome
    }
}
