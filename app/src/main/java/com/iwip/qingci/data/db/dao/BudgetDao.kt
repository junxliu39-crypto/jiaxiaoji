package com.iwip.qingci.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(budget: BudgetEntity): Long

    @Query("SELECT COUNT(*) FROM budget")
    suspend fun count(): Int

    @Query("SELECT * FROM budget WHERE ledger_id = :ledgerId ORDER BY category_id IS NOT NULL, id ASC")
    fun observeByLedger(ledgerId: Long): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budget WHERE id = :id")
    suspend fun getById(id: Long): BudgetEntity?

    /** 某分类的全部预算行（合并分类时按账本 + 周期逐条迁移或合并）。 */
    @Query("SELECT * FROM budget WHERE category_id = :categoryId ORDER BY ledger_id ASC, period ASC, id ASC")
    suspend fun getAllByCategory(categoryId: Long): List<BudgetEntity>

    /**
     * 按账本 + 作用域（categoryId 为空表示总预算）+ 周期查唯一预算行（含已停用行，供保存时复用并重新启用）。
     * 条件与表达式唯一索引 idx_budget_scope(ledger_id, IFNULL(category_id, 0), period) 口径一致。
     */
    @Query(
        """
        SELECT * FROM budget
        WHERE ledger_id = :ledgerId
          AND period = :period
          AND IFNULL(category_id, 0) = IFNULL(:categoryId, 0)
        LIMIT 1
        """,
    )
    suspend fun getByScope(ledgerId: Long, categoryId: Long?, period: String): BudgetEntity?

    /** 整行更新（保存预算：由用例保留 ledgerId / categoryId，仅改额度与启用状态）。 */
    @Update
    suspend fun update(budget: BudgetEntity): Int

    @Query("DELETE FROM budget WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** 分类归档时停用引用该分类的启用预算（方案 5.5），返回停用条数。 */
    @Query("UPDATE budget SET enabled = 0 WHERE enabled = 1 AND category_id = :categoryId")
    suspend fun disableByCategory(categoryId: Long): Int

    /** 删除某账本的全部预算（彻底删除账本用）。 */
    @Query("DELETE FROM budget WHERE ledger_id = :ledgerId")
    suspend fun deleteByLedger(ledgerId: Long): Int

    /** 清空全部预算（清空全部数据用）。 */
    @Query("DELETE FROM budget")
    suspend fun deleteAll(): Int

    /** 全表按 id 升序读取（JSON 备份导出用）。 */
    @Query("SELECT * FROM budget ORDER BY id ASC")
    suspend fun getAllRows(): List<BudgetEntity>
}

@Dao
interface RecurringRuleDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(rule: RecurringRuleEntity): Long

    @Query("SELECT COUNT(*) FROM recurring_rule")
    suspend fun count(): Int

    @Query("SELECT * FROM recurring_rule WHERE enabled = 1 ORDER BY next_run_on ASC")
    suspend fun getEnabled(): List<RecurringRuleEntity>

    /** 某账本的全部周期规则（周期记账页）：启用在前，其次按下次生成日与 id。 */
    @Query("SELECT * FROM recurring_rule WHERE ledger_id = :ledgerId ORDER BY enabled DESC, next_run_on ASC, id ASC")
    fun observeByLedger(ledgerId: Long): Flow<List<RecurringRuleEntity>>

    @Query("SELECT * FROM recurring_rule WHERE id = :id")
    suspend fun getById(id: Long): RecurringRuleEntity?

    /** 整行更新（保存编辑 / 生成器推进 next_run_on 与 last_generated_on）。 */
    @Update
    suspend fun update(rule: RecurringRuleEntity): Int

    /** 仅切换启用状态（暂停不推进 next_run_on，方案 6.9）。 */
    @Query("UPDATE recurring_rule SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean): Int

    @Query("DELETE FROM recurring_rule WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** 账户归档时自动停用引用该账户（转出或转入）的启用周期规则（方案 5.5），返回停用条数。 */
    @Query("UPDATE recurring_rule SET enabled = 0 WHERE enabled = 1 AND (account_id = :accountId OR to_account_id = :accountId)")
    suspend fun disableByAccount(accountId: Long): Int

    /** 合并分类：把源分类下的全部周期规则（含已停用）迁移到目标分类，返回受影响行数。 */
    @Query("UPDATE recurring_rule SET category_id = :toCategoryId WHERE category_id = :fromCategoryId")
    suspend fun migrateCategory(fromCategoryId: Long, toCategoryId: Long): Int

    /** 删除某账本的全部周期规则（彻底删除账本用）。 */
    @Query("DELETE FROM recurring_rule WHERE ledger_id = :ledgerId")
    suspend fun deleteByLedger(ledgerId: Long): Int

    /** 清空全部周期规则（清空全部数据用）。 */
    @Query("DELETE FROM recurring_rule")
    suspend fun deleteAll(): Int

    /** 全表按 id 升序读取（JSON 备份导出用）。 */
    @Query("SELECT * FROM recurring_rule ORDER BY id ASC")
    suspend fun getAllRows(): List<RecurringRuleEntity>
}

@Dao
interface VoiceAliasDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(alias: VoiceAliasEntity): Long

    @Query("SELECT COUNT(*) FROM voice_alias")
    suspend fun count(): Int

    /** 按归一化关键词查语音别名（解析优先命中与学习写入共用）。 */
    @Query("SELECT * FROM voice_alias WHERE keyword = :keyword LIMIT 1")
    suspend fun getByKeyword(keyword: String): VoiceAliasEntity?

    /** 更新语音别名指向的分类并累计命中次数（关键词已存在时调用）。 */
    @Query(
        "UPDATE voice_alias SET category_id = :categoryId, hit_count = hit_count + 1, updated_at = :updatedAt WHERE keyword = :keyword",
    )
    suspend fun updateByKeyword(keyword: String, categoryId: Long, updatedAt: Long): Int

    /** 合并分类：把指向源分类的语音别名迁移到目标分类，返回受影响行数。 */
    @Query("UPDATE voice_alias SET category_id = :toCategoryId WHERE category_id = :fromCategoryId")
    suspend fun migrateCategory(fromCategoryId: Long, toCategoryId: Long): Int

    /** 清空全部语音别名（清空全部数据用）。 */
    @Query("DELETE FROM voice_alias")
    suspend fun deleteAll(): Int

    /** 全表按 id 升序读取（JSON 备份导出用）。 */
    @Query("SELECT * FROM voice_alias ORDER BY id ASC")
    suspend fun getAllRows(): List<VoiceAliasEntity>
}
