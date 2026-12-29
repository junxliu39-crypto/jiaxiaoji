package com.iwip.qingci.domain.model

import com.iwip.qingci.data.db.entity.BudgetEntity

/** 合并分类时，源分类与目标分类在同一账本同一周期都有预算的处理方式（方案 6.5 / 8.5）。 */
enum class BudgetMergePolicy {
    /** 保留目标额度：丢弃源预算，目标预算额度与启用状态保持不变 */
    KEEP_TARGET,

    /** 相加：源预算额度累加到目标预算，任一启用则合并后启用 */
    SUM,
}

/** 合并分类预览：受影响流水（含回收站）、周期规则、语音别名与预算冲突情况。 */
data class CategoryMergePreview(
    val sourceId: Long,
    val targetId: Long,
    val sourceName: String,
    val targetName: String,
    /** 源分类下全部流水数（含回收站软删除行，物理外键仍引用分类） */
    val txnCount: Int,
    val activeTxnCount: Int,
    val ruleCount: Int,
    val aliasCount: Int,
    val sourceBudgetCount: Int,
    val targetBudgetCount: Int,
    /** 源 / 目标在同一账本同一周期都有分类预算的组数 */
    val budgetConflictCount: Int,
) {
    val trashedTxnCount: Int get() = (txnCount - activeTxnCount).coerceAtLeast(0)
    val requiresBudgetPolicy: Boolean get() = budgetConflictCount > 0
}

/** 合并分类中的预算冲突判定与额度合并纯规则（可 JVM 单测）。 */
object CategoryMergeRules {
    /** 同账本 + 同周期的预算行视为冲突（与唯一索引 idx_budget_scope 口径一致）。 */
    fun conflictCount(sourceBudgets: List<BudgetEntity>, targetBudgets: List<BudgetEntity>): Int {
        if (sourceBudgets.isEmpty() || targetBudgets.isEmpty()) return 0
        val targetKeys = targetBudgets.map { it.ledgerId to it.period }.toSet()
        return sourceBudgets.count { (it.ledgerId to it.period) in targetKeys }
    }

    /** 冲突预算合并后的目标额度：保留目标或两者相加。 */
    fun mergedAmount(targetAmount: Long, sourceAmount: Long, policy: BudgetMergePolicy): Long = when (policy) {
        BudgetMergePolicy.KEEP_TARGET -> targetAmount
        BudgetMergePolicy.SUM -> targetAmount + sourceAmount
    }

    /** 冲突预算合并后的启用状态：保留目标不变；相加时任一启用则启用。 */
    fun mergedEnabled(targetEnabled: Boolean, sourceEnabled: Boolean, policy: BudgetMergePolicy): Boolean = when (policy) {
        BudgetMergePolicy.KEEP_TARGET -> targetEnabled
        BudgetMergePolicy.SUM -> targetEnabled || sourceEnabled
    }
}
