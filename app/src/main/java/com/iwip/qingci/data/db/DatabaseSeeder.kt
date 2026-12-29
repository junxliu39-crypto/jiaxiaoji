package com.iwip.qingci.data.db

import androidx.room.withTransaction
import com.iwip.qingci.data.db.entity.LedgerEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 种子数据写入：
 * - [seedIfEmpty]：升级安装 / 测试场景，入库全部默认账户与分类（幂等）；
 * - [completeOnboarding]：首次引导完成时写入账本、用户勾选的默认账户与全部默认分类（幂等）。
 * 两者都在单事务内先判断账本表为空，重复调用安全。
 */
@Singleton
class DatabaseSeeder @Inject constructor(
    private val database: AppDatabase,
) {
    suspend fun seedIfEmpty() {
        database.withTransaction {
            val ledgerDao = database.ledgerDao()
            if (ledgerDao.count() > 0) return@withTransaction
            insertLedgerAccountsAndCategories(SeedData.ACCOUNTS.indices.toSet())
        }
    }

    /**
     * 首次引导完成：仅创建用户勾选的默认账户（[selectedAccountIndexes] 对应 [SeedData.ACCOUNTS] 下标）。
     * 若未勾选任何账户则退回全部默认账户（UI 已限制至少保留一个，这里兜底）。
     * @return true 表示本次真正写入；false 表示已有数据（升级安装 / 重复调用）。
     */
    suspend fun completeOnboarding(selectedAccountIndexes: Set<Int>): Boolean {
        return database.withTransaction {
            if (database.ledgerDao().count() > 0) return@withTransaction false
            val selected = selectedAccountIndexes.filter { it in SeedData.ACCOUNTS.indices }.ifEmpty {
                SeedData.ACCOUNTS.indices.toSet()
            }.toSet()
            insertLedgerAccountsAndCategories(selected)
            true
        }
    }

    private suspend fun insertLedgerAccountsAndCategories(selectedAccountIndexes: Set<Int>) {
        val ledgerId = database.ledgerDao().insert(
            LedgerEntity(
                name = SeedData.DEFAULT_LEDGER_NAME,
                icon = "book",
                isDefault = true,
                sortOrder = 0,
                createdAt = System.currentTimeMillis(),
            ),
        )
        val accounts = SeedData.accounts(ledgerId)
            .filterIndexed { index, _ -> index in selectedAccountIndexes }
            .mapIndexed { order, account -> account.copy(sortOrder = order) }
        database.accountDao().insertAll(accounts)
        database.categoryDao().insertAll(SeedData.categories())
    }
}
