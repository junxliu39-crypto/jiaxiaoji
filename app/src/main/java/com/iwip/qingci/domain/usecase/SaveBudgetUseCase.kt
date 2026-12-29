package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.CategoryType
import javax.inject.Inject
import javax.inject.Singleton

/** 保存预算（新建 / 修改额度）结果。 */
sealed interface SaveBudgetResult {
    data class Saved(val id: Long) : SaveBudgetResult
    data class Invalid(val error: Error) : SaveBudgetResult

    enum class Error {
        /** 额度必须为 0.01 ~ 99,999,999.99 */
        INVALID_AMOUNT,

        /** 分类不存在、不是支出分类或已归档（只能给启用中的支出分类设预算） */
        CATEGORY_INVALID,

        /** 修改的预算已不存在 */
        NOT_FOUND,

        NO_LEDGER,
        FAILED,
    }
}

/**
 * 新建 / 修改预算（方案 6.8）：
 * - `budgetId` 非空为修改额度：保持原作用域（总预算或某分类）与 ledgerId，只改额度，立即按新额度生效，已用不变；
 * - `budgetId` 为空为新建（或重新设置）：`categoryId` 为空表示月总预算，非空为支出分类预算（分类须存在、未归档且为支出类型）；
 * - 同一账本同一作用域只有一行（表达式唯一索引）：若已存在停用行（例如分类归档时被自动停用），复用该行并重新启用；
 * - `effectiveFrom` 取当月首日（保存时由调用方传入，按月对齐），不做结余滚存。
 */
@Singleton
class SaveBudgetUseCase @Inject constructor(
    private val database: AppDatabase,
    private val ledgerRepository: CurrentLedgerRepository,
) {
    suspend operator fun invoke(
        budgetId: Long?,
        categoryId: Long?,
        amountCents: Long,
        monthStartEpochDay: Long,
    ): SaveBudgetResult {
        if (!Money.isValidAmount(amountCents)) {
            return SaveBudgetResult.Invalid(SaveBudgetResult.Error.INVALID_AMOUNT)
        }
        val budgetDao = database.budgetDao()

        if (budgetId != null) {
            val existing = budgetDao.getById(budgetId)
                ?: return SaveBudgetResult.Invalid(SaveBudgetResult.Error.NOT_FOUND)
            val rows = runCatching {
                budgetDao.update(existing.copy(amount = amountCents, enabled = true))
            }.getOrElse {
                return SaveBudgetResult.Invalid(SaveBudgetResult.Error.FAILED)
            }
            return if (rows > 0) {
                SaveBudgetResult.Saved(budgetId)
            } else {
                SaveBudgetResult.Invalid(SaveBudgetResult.Error.NOT_FOUND)
            }
        }

        val ledgerId = ledgerRepository.currentId()
            ?: return SaveBudgetResult.Invalid(SaveBudgetResult.Error.NO_LEDGER)

        if (categoryId != null) {
            val category = database.categoryDao().getById(categoryId)
                ?: return SaveBudgetResult.Invalid(SaveBudgetResult.Error.CATEGORY_INVALID)
            if (category.type != CategoryType.EXPENSE || category.archived) {
                return SaveBudgetResult.Invalid(SaveBudgetResult.Error.CATEGORY_INVALID)
            }
        }

        return runCatching {
            database.withTransaction {
                val existing = budgetDao.getByScope(ledgerId, categoryId, PERIOD_MONTHLY)
                if (existing != null) {
                    // 已有同作用域行：启用中的只改额度；被停用的（分类归档自动停用）复用并重新启用、生效起始日重置为本月
                    val updated = if (existing.enabled) {
                        existing.copy(amount = amountCents)
                    } else {
                        existing.copy(amount = amountCents, enabled = true, effectiveFrom = monthStartEpochDay)
                    }
                    val rows = budgetDao.update(updated)
                    if (rows > 0) {
                        SaveBudgetResult.Saved(existing.id)
                    } else {
                        SaveBudgetResult.Invalid(SaveBudgetResult.Error.FAILED)
                    }
                } else {
                    val id = budgetDao.insert(
                        BudgetEntity(
                            ledgerId = ledgerId,
                            categoryId = categoryId,
                            period = PERIOD_MONTHLY,
                            amount = amountCents,
                            effectiveFrom = monthStartEpochDay,
                            enabled = true,
                        ),
                    )
                    SaveBudgetResult.Saved(id)
                }
            }
        }.getOrElse {
            SaveBudgetResult.Invalid(SaveBudgetResult.Error.FAILED)
        }
    }

    companion object {
        const val PERIOD_MONTHLY = "monthly"
    }
}
