package com.iwip.qingci.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.iwip.qingci.data.db.entity.LedgerEntity
import kotlinx.coroutines.flow.Flow

/**
 * 账本引用统计（账本管理页与删除确认用）：
 * - txnCount 为全部流水（含回收站中的软删除流水，彻底删除账本时一并物理删除）；
 * - accountCount 为未归档账户数；budgetCount / ruleCount 为该账本预算与周期规则数；
 * - receiptCount 为带收据图片的流水数（删除账本时同步删除图片文件）。
 */
data class LedgerUsage(
    @ColumnInfo(name = "ledger_id") val ledgerId: Long,
    @ColumnInfo(name = "txn_count") val txnCount: Int,
    @ColumnInfo(name = "account_count") val accountCount: Int,
    @ColumnInfo(name = "budget_count") val budgetCount: Int,
    @ColumnInfo(name = "rule_count") val ruleCount: Int,
    @ColumnInfo(name = "receipt_count") val receiptCount: Int,
)

@Dao
interface LedgerDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(ledger: LedgerEntity): Long

    /** 整行更新（编辑账本：由用例保留 archived / sort_order / is_default / created_at 后写回）。 */
    @Update
    suspend fun update(ledger: LedgerEntity): Int

    @Query("SELECT COUNT(*) FROM ledger")
    suspend fun count(): Int

    @Query("SELECT * FROM ledger WHERE id = :id")
    suspend fun getById(id: Long): LedgerEntity?

    /** 全部账本（含已归档），按 sort_order、id 升序；当前账本解析与账本管理页用。 */
    @Query("SELECT * FROM ledger ORDER BY sort_order ASC, id ASC")
    fun observeAll(): Flow<List<LedgerEntity>>

    /** 账本引用统计（账本管理页列表与彻底删除确认）。 */
    @Query(
        """
        SELECT l.id AS ledger_id,
               (SELECT COUNT(*) FROM txn t WHERE t.ledger_id = l.id) AS txn_count,
               (SELECT COUNT(*) FROM account a WHERE a.ledger_id = l.id AND a.archived = 0) AS account_count,
               (SELECT COUNT(*) FROM budget b WHERE b.ledger_id = l.id) AS budget_count,
               (SELECT COUNT(*) FROM recurring_rule r WHERE r.ledger_id = l.id) AS rule_count,
               (SELECT COUNT(*) FROM txn t2 WHERE t2.ledger_id = l.id AND t2.receipt_path IS NOT NULL) AS receipt_count
        FROM ledger l
        """,
    )
    fun observeUsages(): Flow<List<LedgerUsage>>

    /** 账本当前最大 sort_order（新建 / 恢复时取 +1 排到末尾）；无记录返回 NULL。 */
    @Query("SELECT MAX(sort_order) FROM ledger")
    suspend fun maxSortOrder(): Int?

    @Query("UPDATE ledger SET sort_order = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int): Int

    @Query("UPDATE ledger SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean): Int

    @Query("DELETE FROM ledger WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** 清空全部账本（清空全部数据用；须最后执行，满足外键 RESTRICT）。 */
    @Query("DELETE FROM ledger")
    suspend fun deleteAll(): Int

    /** 全表按 id 升序读取（JSON 备份导出、当前账本解析与排序归一化用，含已归档）。 */
    @Query("SELECT * FROM ledger ORDER BY id ASC")
    suspend fun getAllRows(): List<LedgerEntity>
}
