package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurringRules
import com.iwip.qingci.domain.model.TxnType
import javax.inject.Inject
import javax.inject.Singleton

/** 暂停 / 恢复周期规则的结果。 */
sealed interface SetRecurringEnabledResult {
    /** [generated] 为恢复后立即补记的流水笔数（暂停恒为 0）。 */
    data class Updated(val enabled: Boolean, val generated: Int) : SetRecurringEnabledResult
    data class Invalid(val error: Error) : SetRecurringEnabledResult

    enum class Error {
        NOT_FOUND,
        NO_LEDGER,

        /** 规则引用的账户 / 转入账户不存在或已归档 */
        ACCOUNT_INVALID,

        /** 规则引用的分类不存在或已归档 */
        CATEGORY_INVALID,
        FAILED,
    }
}

/**
 * 暂停 / 恢复周期规则（方案 6.9）：
 * - 暂停（`enabled = false`）：不推进 `next_run_on`；
 * - 恢复：先校验引用（当前账本存在；账户 / 转入账户 / 分类未归档）才能启用：
 *   - [restartFromToday] = true：「从今天重新开始」→ `next_run_on = 不早于今天的第一个匹配日`，不补暂停期间；
 *   - [restartFromToday] = false：「从 next_run_on 继续」→ 保留原 `next_run_on`，启用后立即补记暂停期间；
 * - 启用后若 `next_run_on <= 今天` 立即调用 [RecurringGenerator] 补记。
 */
@Singleton
class SetRecurringEnabledUseCase @Inject constructor(
    private val database: AppDatabase,
    private val ledgerRepository: CurrentLedgerRepository,
    private val recurringGenerator: RecurringGenerator,
) {
    suspend operator fun invoke(
        ruleId: Long,
        enabled: Boolean,
        restartFromToday: Boolean = false,
        today: Long = DateUtil.today(),
    ): SetRecurringEnabledResult {
        val ledgerId = ledgerRepository.currentId()
            ?: return SetRecurringEnabledResult.Invalid(SetRecurringEnabledResult.Error.NO_LEDGER)

        val outcome = runCatching {
            database.withTransaction {
                val ruleDao = database.recurringRuleDao()
                val rule = ruleDao.getById(ruleId)
                if (rule == null || rule.ledgerId != ledgerId) {
                    return@withTransaction Outcome.Invalid(SetRecurringEnabledResult.Error.NOT_FOUND)
                }
                if (!enabled) {
                    if (rule.enabled) ruleDao.setEnabled(ruleId, false)
                    return@withTransaction Outcome.Updated(enabled = false, shouldGenerate = false)
                }
                val account = database.accountDao().getById(rule.accountId)
                if (account == null || account.archived || account.ledgerId != ledgerId) {
                    return@withTransaction Outcome.Invalid(SetRecurringEnabledResult.Error.ACCOUNT_INVALID)
                }
                if (rule.type == TxnType.TRANSFER) {
                    val to = rule.toAccountId?.let { database.accountDao().getById(it) }
                    if (to == null || to.archived || to.ledgerId != ledgerId || to.id == rule.accountId) {
                        return@withTransaction Outcome.Invalid(SetRecurringEnabledResult.Error.ACCOUNT_INVALID)
                    }
                } else {
                    val category = rule.categoryId?.let { database.categoryDao().getById(it) }
                    val expected = if (rule.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                    if (category == null || category.archived || category.type != expected) {
                        return@withTransaction Outcome.Invalid(SetRecurringEnabledResult.Error.CATEGORY_INVALID)
                    }
                }
                val nextRunOn = if (restartFromToday) {
                    RecurringRules.firstOnOrAfter(RecurringRules.scheduleOf(rule), today)
                } else {
                    rule.nextRunOn
                }
                val updated = rule.copy(enabled = true, nextRunOn = nextRunOn)
                if (updated != rule) ruleDao.update(updated)
                Outcome.Updated(enabled = true, shouldGenerate = updated.nextRunOn <= today)
            }
        }.getOrElse { Outcome.Invalid(SetRecurringEnabledResult.Error.FAILED) }

        return when (outcome) {
            is Outcome.Invalid -> SetRecurringEnabledResult.Invalid(outcome.error)
            is Outcome.Updated -> {
                val generated = if (outcome.shouldGenerate) {
                    runCatching { recurringGenerator.generate(today).generated }.getOrDefault(0)
                } else {
                    0
                }
                SetRecurringEnabledResult.Updated(enabled = outcome.enabled, generated = generated)
            }
        }
    }

    private sealed interface Outcome {
        data class Updated(val enabled: Boolean, val shouldGenerate: Boolean) : Outcome
        data class Invalid(val error: SetRecurringEnabledResult.Error) : Outcome
    }
}
