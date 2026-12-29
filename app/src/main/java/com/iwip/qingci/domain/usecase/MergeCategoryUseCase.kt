package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.domain.model.BudgetMergePolicy
import com.iwip.qingci.domain.model.CategoryMergePreview
import com.iwip.qingci.domain.model.CategoryMergeRules
import javax.inject.Inject
import javax.inject.Singleton

/** 合并分类的校验错误（文案映射在 UI 层）。 */
enum class CategoryMergeError {
    SOURCE_NOT_FOUND,
    TARGET_NOT_FOUND,
    SAME_CATEGORY,
    TYPE_MISMATCH,
    TARGET_ARCHIVED,
    BUDGET_POLICY_REQUIRED,
    FAILED,
}

/** 合并分类预览结果。 */
sealed interface MergeCategoryPreviewResult {
    data class Preview(val preview: CategoryMergePreview) : MergeCategoryPreviewResult
    data class Invalid(val error: CategoryMergeError) : MergeCategoryPreviewResult
}

/** 合并分类结果（失败时事务整体回滚）。 */
sealed interface MergeCategoryResult {
    data class Merged(
        val sourceName: String,
        val targetName: String,
        val movedTxns: Int,
        val movedRules: Int,
        val movedAliases: Int,
        /** 源分类独有预算迁移到目标分类的条数 */
        val migratedBudgets: Int,
        /** 同账本同周期冲突预算按「相加」合并的条数 */
        val mergedBudgets: Int,
        /** 同账本同周期冲突预算按「保留目标」丢弃源预算的条数 */
        val discardedBudgets: Int,
    ) : MergeCategoryResult

    data class Invalid(val error: CategoryMergeError) : MergeCategoryResult
}

/**
 * 合并分类（方案 6.5 / 8.5）：
 * - 仅同类型（支出↔支出、收入↔收入），源 ≠ 目标，目标必须未归档；源分类可为未归档或已归档；
 * - 预览展示受影响流水（含回收站）、周期规则、语音别名数与预算冲突组数；
 * - 确认后在单个 `withTransaction` 内：
 *   1. 迁移 `txn.category_id`（含回收站软删除行与退款流水）、`recurring_rule.category_id`、`voice_alias.category_id`；
 *   2. 预算：目标同账本同周期无预算 → 迁移源预算；若两者都有 → 必须提供 [BudgetMergePolicy]，
 *      `KEEP_TARGET` 丢弃源预算，`SUM` 把额度相加并将启用状态取或；
 *   3. 删除源分类并归一化同类型排序；
 * - 任何一步失败（含未提供预算策略）整体回滚。
 */
@Singleton
class MergeCategoryUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    /** 合并前预览（不修改数据）。 */
    suspend fun preview(sourceId: Long, targetId: Long): MergeCategoryPreviewResult {
        val categoryDao = database.categoryDao()
        val source = categoryDao.getById(sourceId)
            ?: return MergeCategoryPreviewResult.Invalid(CategoryMergeError.SOURCE_NOT_FOUND)
        val target = categoryDao.getById(targetId)
            ?: return MergeCategoryPreviewResult.Invalid(CategoryMergeError.TARGET_NOT_FOUND)
        validatePair(source, target)?.let { return MergeCategoryPreviewResult.Invalid(it) }
        val sourceUsage = categoryDao.getUsage(sourceId)
            ?: return MergeCategoryPreviewResult.Invalid(CategoryMergeError.SOURCE_NOT_FOUND)
        val sourceBudgets = database.budgetDao().getAllByCategory(sourceId)
        val targetBudgets = database.budgetDao().getAllByCategory(targetId)
        return MergeCategoryPreviewResult.Preview(
            CategoryMergePreview(
                sourceId = source.id,
                targetId = target.id,
                sourceName = source.name,
                targetName = target.name,
                txnCount = sourceUsage.txnCount,
                activeTxnCount = sourceUsage.activeTxnCount,
                ruleCount = sourceUsage.ruleCount,
                aliasCount = sourceUsage.aliasCount,
                sourceBudgetCount = sourceBudgets.size,
                targetBudgetCount = targetBudgets.size,
                budgetConflictCount = CategoryMergeRules.conflictCount(sourceBudgets, targetBudgets),
            ),
        )
    }

    suspend operator fun invoke(
        sourceId: Long,
        targetId: Long,
        budgetPolicy: BudgetMergePolicy? = null,
    ): MergeCategoryResult {
        val outcome = runCatching {
            database.withTransaction {
                val categoryDao = database.categoryDao()
                val source = categoryDao.getById(sourceId)
                    ?: return@withTransaction MergeOutcome.Invalid(CategoryMergeError.SOURCE_NOT_FOUND)
                val target = categoryDao.getById(targetId)
                    ?: return@withTransaction MergeOutcome.Invalid(CategoryMergeError.TARGET_NOT_FOUND)
                validatePair(source, target)?.let { return@withTransaction MergeOutcome.Invalid(it) }

                val budgetDao = database.budgetDao()
                val sourceBudgets = budgetDao.getAllByCategory(sourceId)
                val targetBudgets = budgetDao.getAllByCategory(targetId)
                val conflicts = CategoryMergeRules.conflictCount(sourceBudgets, targetBudgets)
                if (conflicts > 0 && budgetPolicy == null) {
                    return@withTransaction MergeOutcome.Invalid(CategoryMergeError.BUDGET_POLICY_REQUIRED)
                }

                // 1) 迁移流水（含回收站软删除行与退款）、周期规则与语音别名
                val movedTxns = database.txnDao().migrateCategory(sourceId, targetId)
                val movedRules = database.recurringRuleDao().migrateCategory(sourceId, targetId)
                val movedAliases = database.voiceAliasDao().migrateCategory(sourceId, targetId)

                // 2) 处理预算：无冲突迁移；有冲突按所选策略保留目标或相加
                val targetByScope = targetBudgets.associateBy { it.ledgerId to it.period }.toMutableMap()
                var migratedBudgets = 0
                var mergedBudgets = 0
                var discardedBudgets = 0
                sourceBudgets.forEach { sourceBudget ->
                    val key = sourceBudget.ledgerId to sourceBudget.period
                    val existing = targetByScope[key]
                    if (existing == null) {
                        val moved = sourceBudget.copy(categoryId = targetId)
                        budgetDao.update(moved)
                        targetByScope[key] = moved
                        migratedBudgets++
                    } else {
                        // 已有冲突时上面已保证 policy 非空；checkNotNull 仅防御异常数据
                        val policy = checkNotNull(budgetPolicy)
                        when (policy) {
                            BudgetMergePolicy.KEEP_TARGET -> {
                                budgetDao.deleteById(sourceBudget.id)
                                discardedBudgets++
                            }

                            BudgetMergePolicy.SUM -> {
                                val merged = existing.copy(
                                    amount = CategoryMergeRules.mergedAmount(existing.amount, sourceBudget.amount, policy),
                                    enabled = CategoryMergeRules.mergedEnabled(existing.enabled, sourceBudget.enabled, policy),
                                )
                                budgetDao.update(merged)
                                budgetDao.deleteById(sourceBudget.id)
                                targetByScope[key] = merged
                                mergedBudgets++
                            }
                        }
                    }
                }

                // 3) 删除源分类并归一化排序（失败抛异常 → 整个事务回滚）
                if (categoryDao.deleteById(sourceId) <= 0) {
                    error("源分类删除失败：$sourceId")
                }
                CategorySorting.normalize(categoryDao, source.type)

                MergeOutcome.Merged(
                    MergeCategoryResult.Merged(
                        sourceName = source.name,
                        targetName = target.name,
                        movedTxns = movedTxns,
                        movedRules = movedRules,
                        movedAliases = movedAliases,
                        migratedBudgets = migratedBudgets,
                        mergedBudgets = mergedBudgets,
                        discardedBudgets = discardedBudgets,
                    ),
                )
            }
        }.getOrElse { MergeOutcome.Invalid(CategoryMergeError.FAILED) }

        return when (outcome) {
            is MergeOutcome.Invalid -> MergeCategoryResult.Invalid(outcome.error)
            is MergeOutcome.Merged -> outcome.result
        }
    }

    private fun validatePair(source: CategoryEntity, target: CategoryEntity): CategoryMergeError? = when {
        source.id == target.id -> CategoryMergeError.SAME_CATEGORY
        source.type != target.type -> CategoryMergeError.TYPE_MISMATCH
        target.archived -> CategoryMergeError.TARGET_ARCHIVED
        else -> null
    }

    private sealed interface MergeOutcome {
        data class Merged(val result: MergeCategoryResult.Merged) : MergeOutcome
        data class Invalid(val error: CategoryMergeError) : MergeOutcome
    }
}
