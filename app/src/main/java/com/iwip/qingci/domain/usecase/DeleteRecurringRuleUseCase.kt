package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import javax.inject.Inject
import javax.inject.Singleton

/** 删除周期规则的结果。 */
sealed interface DeleteRecurringRuleResult {
    /** [keptTxnCount] 为被解除规则引用、保留为普通流水的条数 */
    data class Deleted(val keptTxnCount: Int) : DeleteRecurringRuleResult
    data class Invalid(val error: Error) : DeleteRecurringRuleResult

    enum class Error { NOT_FOUND, FAILED }
}

/**
 * 删除周期规则（方案 5.5 / 6.9）：
 * 单事务内先把已生成流水的 `recurring_rule_id` 置空（流水保留为普通流水，可照常编辑 / 删除），再删除规则本身。
 */
@Singleton
class DeleteRecurringRuleUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(ruleId: Long): DeleteRecurringRuleResult = runCatching {
        database.withTransaction {
            val ruleDao = database.recurringRuleDao()
            if (ruleDao.getById(ruleId) == null) {
                return@withTransaction DeleteRecurringRuleResult.Invalid(DeleteRecurringRuleResult.Error.NOT_FOUND)
            }
            val kept = database.txnDao().clearRecurringRule(ruleId)
            ruleDao.deleteById(ruleId)
            DeleteRecurringRuleResult.Deleted(kept)
        }
    }.getOrElse { DeleteRecurringRuleResult.Invalid(DeleteRecurringRuleResult.Error.FAILED) }
}
