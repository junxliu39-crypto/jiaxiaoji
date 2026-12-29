package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 解析流水草稿引用的账本 / 账户 / 分类（新增与编辑共用）：
 * - 当前账本必须存在；
 * - 账户与转入账户必须属于当前账本且未归档；
 * - 非转账必选分类，且分类存在、未归档、类型与流水类型一致（退款按支出分类校验）。
 */
@Singleton
class TxnRefResolver @Inject constructor(
    private val ledgerRepository: CurrentLedgerRepository,
    private val accountDao: AccountDao,
    private val categoryDao: CategoryDao,
) {
    sealed interface Result {
        data class Resolved(
            val ledgerId: Long,
            val categoryId: Long?,
            val toAccountId: Long?,
        ) : Result

        data class Invalid(val error: TxnValidationError) : Result
    }

    suspend fun resolve(draft: TxnDraft): Result {
        val ledgerId = ledgerRepository.currentId()
            ?: return Result.Invalid(TxnValidationError.NO_LEDGER)

        val accountId = draft.accountId ?: return Result.Invalid(TxnValidationError.ACCOUNT_REQUIRED)
        val account = accountDao.getById(accountId)
        if (account == null || account.archived || account.ledgerId != ledgerId) {
            return Result.Invalid(TxnValidationError.ACCOUNT_REQUIRED)
        }

        val isTransfer = draft.type == TxnType.TRANSFER
        var toAccountId: Long? = null
        if (isTransfer) {
            val toId = draft.toAccountId ?: return Result.Invalid(TxnValidationError.ACCOUNT_REQUIRED)
            val toAccount = accountDao.getById(toId)
            if (toAccount == null || toAccount.archived || toAccount.ledgerId != ledgerId) {
                return Result.Invalid(TxnValidationError.ACCOUNT_REQUIRED)
            }
            toAccountId = toId
        }

        var categoryId: Long? = null
        if (!isTransfer) {
            val cid = draft.categoryId ?: return Result.Invalid(TxnValidationError.CATEGORY_REQUIRED)
            val category = categoryDao.getById(cid)
            if (category == null || category.archived) {
                return Result.Invalid(TxnValidationError.CATEGORY_REQUIRED)
            }
            val expected = if (draft.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            if (category.type != expected) {
                return Result.Invalid(TxnValidationError.CATEGORY_TYPE_MISMATCH)
            }
            categoryId = cid
        }
        return Result.Resolved(ledgerId = ledgerId, categoryId = categoryId, toAccountId = toAccountId)
    }
}
