package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ArchiveAccountResult {
    /** [disabledRules] 为归档时自动停用的启用周期规则条数 */
    data class Archived(val disabledRules: Int) : ArchiveAccountResult
    data class Failed(val error: Error) : ArchiveAccountResult

    enum class Error { NOT_FOUND, ALREADY_ARCHIVED, LAST_ACTIVE }
}

/**
 * 归档账户（方案 5.5 / 6.4）：单事务内自动停用引用该账户的启用周期规则并置 archived；
 * 至少保留一个未归档账户用于记账（否则记一笔无账户可选）。
 */
@Singleton
class ArchiveAccountUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(accountId: Long): ArchiveAccountResult = database.withTransaction {
        val accountDao = database.accountDao()
        val account = accountDao.getById(accountId)
            ?: return@withTransaction ArchiveAccountResult.Failed(ArchiveAccountResult.Error.NOT_FOUND)
        if (account.archived) {
            return@withTransaction ArchiveAccountResult.Failed(ArchiveAccountResult.Error.ALREADY_ARCHIVED)
        }
        if (accountDao.countActive(account.ledgerId) <= 1) {
            return@withTransaction ArchiveAccountResult.Failed(ArchiveAccountResult.Error.LAST_ACTIVE)
        }
        val disabled = database.recurringRuleDao().disableByAccount(accountId)
        accountDao.setArchived(accountId, true)
        ArchiveAccountResult.Archived(disabled)
    }
}
