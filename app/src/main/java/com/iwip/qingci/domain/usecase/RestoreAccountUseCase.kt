package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import javax.inject.Inject
import javax.inject.Singleton

/** 恢复已归档账户：置回未归档并排到列表末尾；返回是否命中（账户不存在或未归档返回 false）。 */
@Singleton
class RestoreAccountUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(accountId: Long): Boolean = database.withTransaction {
        val accountDao = database.accountDao()
        val account = accountDao.getById(accountId) ?: return@withTransaction false
        if (!account.archived) return@withTransaction false
        val sortOrder = (accountDao.maxSortOrder(account.ledgerId) ?: -1) + 1
        accountDao.restore(accountId, sortOrder) > 0
    }
}
