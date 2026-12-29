package com.iwip.qingci.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.iwip.qingci.data.db.entity.AccountEntity
import kotlinx.coroutines.flow.Flow

/** 账户 + 实时余额（v_account_balance 聚合，未发生流水时为 0）。 */
data class AccountWithBalance(
    @Embedded val account: AccountEntity,
    val balance: Long,
)

/**
 * 账户引用统计（账户管理页与删除 / 归档校验用）：
 * - txnCount 含回收站中的软删除流水（物理外键 RESTRICT 仍引用账户）；
 * - ruleCount 为全部周期规则引用数，enabledRuleCount 为启用中的数量。
 */
data class AccountUsage(
    @ColumnInfo(name = "account_id") val accountId: Long,
    @ColumnInfo(name = "txn_count") val txnCount: Int,
    @ColumnInfo(name = "rule_count") val ruleCount: Int,
    @ColumnInfo(name = "enabled_rule_count") val enabledRuleCount: Int,
) {
    val hasRefs: Boolean get() = txnCount > 0 || ruleCount > 0
    val canDelete: Boolean get() = !hasRefs
}

@Dao
interface AccountDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(accounts: List<AccountEntity>): List<Long>

    /** 整行更新（编辑账户：由用例保留 ledgerId / sortOrder / archived 后写回）。 */
    @Update
    suspend fun update(account: AccountEntity): Int

    @Query("SELECT COUNT(*) FROM account")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM account WHERE ledger_id = :ledgerId AND archived = 0")
    suspend fun countActive(ledgerId: Long): Int

    @Query("SELECT * FROM account WHERE ledger_id = :ledgerId AND archived = 0 ORDER BY sort_order ASC, id ASC")
    fun observeActive(ledgerId: Long): Flow<List<AccountEntity>>

    /** 未归档账户列表（一次性读取，语音解析上下文用）。 */
    @Query("SELECT * FROM account WHERE ledger_id = :ledgerId AND archived = 0 ORDER BY sort_order ASC, id ASC")
    suspend fun getActiveByLedger(ledgerId: Long): List<AccountEntity>

    @Query("SELECT * FROM account WHERE id = :id")
    suspend fun getById(id: Long): AccountEntity?

    /** 净资产 = 计入净资产且未归档的账户余额之和（负债组余额天然为负），口径见方案 5.4 / 6.4。 */
    @Query(
        """
        SELECT COALESCE(SUM(b.balance), 0)
        FROM v_account_balance b
        JOIN account a ON a.id = b.account_id
        WHERE a.ledger_id = :ledgerId
          AND a.archived = 0
          AND a.include_in_net_assets = 1
        """,
    )
    fun observeNetAssets(ledgerId: Long): Flow<Long>

    /** 单个账户当前余额（期初 + 流水聚合）。 */
    @Query("SELECT balance FROM v_account_balance WHERE account_id = :accountId")
    fun observeBalance(accountId: Long): Flow<Long?>

    /** 未归档账户 + 实时余额（记一笔账户选择、账户管理列表）。 */
    @Query(
        """
        SELECT a.*, COALESCE(b.balance, 0) AS balance
        FROM account a
        LEFT JOIN v_account_balance b ON b.account_id = a.id
        WHERE a.ledger_id = :ledgerId AND a.archived = 0
        ORDER BY a.sort_order ASC, a.id ASC
        """,
    )
    fun observeActiveWithBalance(ledgerId: Long): Flow<List<AccountWithBalance>>

    /** 全部账户（含已归档）+ 实时余额，未归档在前（账户管理页）。 */
    @Query(
        """
        SELECT a.*, COALESCE(b.balance, 0) AS balance
        FROM account a
        LEFT JOIN v_account_balance b ON b.account_id = a.id
        WHERE a.ledger_id = :ledgerId
        ORDER BY a.archived ASC, a.sort_order ASC, a.id ASC
        """,
    )
    fun observeAllWithBalance(ledgerId: Long): Flow<List<AccountWithBalance>>

    /** 全部账户的引用统计（与账户列表 Flow 组合，决定是否可删除 / 归档提示）。 */
    @Query(
        """
        SELECT a.id AS account_id,
               (SELECT COUNT(*) FROM txn t WHERE t.account_id = a.id OR t.to_account_id = a.id) AS txn_count,
               (SELECT COUNT(*) FROM recurring_rule r WHERE r.account_id = a.id OR r.to_account_id = a.id) AS rule_count,
               (SELECT COUNT(*) FROM recurring_rule r WHERE r.enabled = 1 AND (r.account_id = a.id OR r.to_account_id = a.id)) AS enabled_rule_count
        FROM account a
        """,
    )
    fun observeUsages(): Flow<List<AccountUsage>>

    /** 单个账户引用统计（删除事务内复核）。 */
    @Query(
        """
        SELECT a.id AS account_id,
               (SELECT COUNT(*) FROM txn t WHERE t.account_id = a.id OR t.to_account_id = a.id) AS txn_count,
               (SELECT COUNT(*) FROM recurring_rule r WHERE r.account_id = a.id OR r.to_account_id = a.id) AS rule_count,
               (SELECT COUNT(*) FROM recurring_rule r WHERE r.enabled = 1 AND (r.account_id = a.id OR r.to_account_id = a.id)) AS enabled_rule_count
        FROM account a
        WHERE a.id = :accountId
        """,
    )
    suspend fun getUsage(accountId: Long): AccountUsage?

    /** 未归档账户当前最大 sort_order（新建 / 恢复时取 +1）；无记录返回 NULL。 */
    @Query("SELECT MAX(sort_order) FROM account WHERE ledger_id = :ledgerId AND archived = 0")
    suspend fun maxSortOrder(ledgerId: Long): Int?

    /** 按归一化名称查未归档账户（同账本不重名）。 */
    @Query("SELECT * FROM account WHERE ledger_id = :ledgerId AND archived = 0 AND name = :name LIMIT 1")
    suspend fun getActiveByName(ledgerId: Long, name: String): AccountEntity?

    /** 同账本未归档重名校验（编辑时排除自身；新建时 excludeId 传 -1）。 */
    @Query("SELECT * FROM account WHERE ledger_id = :ledgerId AND archived = 0 AND name = :name AND id != :excludeId LIMIT 1")
    suspend fun getActiveByNameExcluding(ledgerId: Long, name: String, excludeId: Long): AccountEntity?

    @Query("UPDATE account SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean): Int

    /** 恢复归档账户并排到未归档列表末尾。 */
    @Query("UPDATE account SET archived = 0, sort_order = :sortOrder WHERE id = :id AND archived = 1")
    suspend fun restore(id: Long, sortOrder: Int): Int

    @Query("DELETE FROM account WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** 删除某账本的全部账户（彻底删除账本时在流水 / 规则之后、账本之前执行）。 */
    @Query("DELETE FROM account WHERE ledger_id = :ledgerId")
    suspend fun deleteByLedger(ledgerId: Long): Int

    /** 清空全部账户（清空全部数据用）。 */
    @Query("DELETE FROM account")
    suspend fun deleteAll(): Int

    /** 全表按 id 升序读取（JSON 备份导出用，含已归档）。 */
    @Query("SELECT * FROM account ORDER BY id ASC")
    suspend fun getAllRows(): List<AccountEntity>
}
