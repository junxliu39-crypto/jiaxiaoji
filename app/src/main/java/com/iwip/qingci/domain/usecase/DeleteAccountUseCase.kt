package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DeleteAccountResult {
    data object Deleted : DeleteAccountResult
    data class Invalid(val error: Error) : DeleteAccountResult

    enum class Error { NOT_FOUND, IN_USE_TXN, IN_USE_RULE, LAST_ACTIVE }
}

/**
 * 彻底删除账户（方案 5.5）：仅当没有任何流水（含转入 / 转出与回收站中的流水）与周期规则引用时允许物理删除；
 * 有引用时只能归档。未归档账户还须满足「至少保留一个未归档账户」。
 */
@Singleton
class DeleteAccountUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(accountId: Long): DeleteAccountResult = database.withTransaction {
        val accountDao = database.accountDao()
        val account = accountDao.getById(accountId)
            ?: return@withTransaction DeleteAccountResult.Invalid(DeleteAccountResult.Error.NOT_FOUND)
        val usage = accountDao.getUsage(accountId)
            ?: return@withTransaction DeleteAccountResult.Invalid(DeleteAccountResult.Error.NOT_FOUND)
        if (usage.txnCount > 0) return@withTransaction DeleteAccountResult.Invalid(DeleteAccountResult.Error.IN_USE_TXN)
        if (usage.ruleCount > 0) return@withTransaction DeleteAccountResult.Invalid(DeleteAccountResult.Error.IN_USE_RULE)
        if (!account.archived && accountDao.countActive(account.ledgerId) <= 1) {
            return@withTransaction DeleteAccountResult.Invalid(DeleteAccountResult.Error.LAST_ACTIVE)
        }
        if (accountDao.deleteById(accountId) <= 0) {
            return@withTransaction DeleteAccountResult.Invalid(DeleteAccountResult.Error.NOT_FOUND)
        }
        DeleteAccountResult.Deleted
    }
}
