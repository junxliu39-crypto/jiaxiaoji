package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.dao.BudgetDao
import javax.inject.Inject
import javax.inject.Singleton

/** 删除预算结果（方案 5.5：任意预算可物理删除，当月统计不受影响）。 */
sealed interface DeleteBudgetResult {
    data object Deleted : DeleteBudgetResult
    data class Invalid(val error: Error) : DeleteBudgetResult

    enum class Error { NOT_FOUND, FAILED }
}

@Singleton
class DeleteBudgetUseCase @Inject constructor(
    private val budgetDao: BudgetDao,
) {
    suspend operator fun invoke(budgetId: Long): DeleteBudgetResult {
        val rows = runCatching { budgetDao.deleteById(budgetId) }.getOrElse {
            return DeleteBudgetResult.Invalid(DeleteBudgetResult.Error.FAILED)
        }
        return if (rows > 0) {
            DeleteBudgetResult.Deleted
        } else {
            DeleteBudgetResult.Invalid(DeleteBudgetResult.Error.NOT_FOUND)
        }
    }
}
