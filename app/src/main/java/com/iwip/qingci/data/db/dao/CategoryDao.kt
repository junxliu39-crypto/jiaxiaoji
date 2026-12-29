package com.iwip.qingci.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.domain.model.CategoryType
import kotlinx.coroutines.flow.Flow

/**
 * 分类引用统计（分类管理页与删除 / 清理校验用）：
 * - txnCount 含回收站中的软删除流水（物理外键 RESTRICT 仍引用分类），activeTxnCount 仅未删除流水用于展示；
 * - budgetCount / ruleCount / aliasCount 为预算、周期规则、语音别名引用数。
 */
data class CategoryUsage(
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "txn_count") val txnCount: Int,
    @ColumnInfo(name = "active_txn_count") val activeTxnCount: Int,
    @ColumnInfo(name = "budget_count") val budgetCount: Int,
    @ColumnInfo(name = "enabled_budget_count") val enabledBudgetCount: Int,
    @ColumnInfo(name = "rule_count") val ruleCount: Int,
    @ColumnInfo(name = "alias_count") val aliasCount: Int,
) {
    val hasRefs: Boolean get() = txnCount > 0 || budgetCount > 0 || ruleCount > 0 || aliasCount > 0
    val canDelete: Boolean get() = !hasRefs
}

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(categories: List<CategoryEntity>): List<Long>

    /** 整行更新（编辑分类：由用例保留 type / sortOrder / archived 后写回）。 */
    @Update
    suspend fun update(category: CategoryEntity): Int

    @Query("SELECT COUNT(*) FROM category")
    suspend fun count(): Int

    @Query("SELECT * FROM category WHERE type = :type AND archived = 0 ORDER BY sort_order ASC, id ASC")
    fun observeByType(type: CategoryType): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category ORDER BY type ASC, sort_order ASC, id ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    /** 同类型全部（含已归档），未归档在前、按 sort_order 排序（用于排序归一化）。 */
    @Query("SELECT * FROM category WHERE type = :type ORDER BY archived ASC, sort_order ASC, id ASC")
    suspend fun getAllByType(type: CategoryType): List<CategoryEntity>

    @Query("SELECT id FROM category WHERE type = :type AND archived = 0 ORDER BY sort_order ASC, id ASC")
    suspend fun getActiveIdsByType(type: CategoryType): List<Long>

    /** 按归一化名称查分类（同类型唯一索引 idx_category_type_name 覆盖，含已归档用于重名判断）。 */
    @Query("SELECT * FROM category WHERE type = :type AND name = :name LIMIT 1")
    suspend fun getByTypeAndName(type: CategoryType, name: String): CategoryEntity?

    /** 同类型重名校验（编辑时排除自身；新建时 excludeId 传 -1；含已归档，与唯一索引口径一致）。 */
    @Query("SELECT * FROM category WHERE type = :type AND name = :name AND id != :excludeId LIMIT 1")
    suspend fun getByTypeAndNameExcluding(type: CategoryType, name: String, excludeId: Long): CategoryEntity?

    /** 同类型当前最大 sort_order（含已归档）；无记录返回 NULL。 */
    @Query("SELECT MAX(sort_order) FROM category WHERE type = :type")
    suspend fun maxSortOrder(type: CategoryType): Int?

    /** 同类型分类数量（新建分类时按数量从色板顺序取色）。 */
    @Query("SELECT COUNT(*) FROM category WHERE type = :type")
    suspend fun countByType(type: CategoryType): Int

    @Query("UPDATE category SET sort_order = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int): Int

    @Query("UPDATE category SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean): Int

    /** 恢复归档分类并临时排到末尾（随后由排序归一化重新编号）。 */
    @Query("UPDATE category SET archived = 0, sort_order = :sortOrder WHERE id = :id AND archived = 1")
    suspend fun restore(id: Long, sortOrder: Int): Int

    @Query("DELETE FROM category WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** 全部分类的引用统计（与分类列表 Flow 组合，决定空分类提示与可删除性）。 */
    @Query(
        """
        SELECT c.id AS category_id,
               (SELECT COUNT(*) FROM txn t WHERE t.category_id = c.id) AS txn_count,
               (SELECT COUNT(*) FROM txn t WHERE t.category_id = c.id AND t.deleted_at IS NULL) AS active_txn_count,
               (SELECT COUNT(*) FROM budget b WHERE b.category_id = c.id) AS budget_count,
               (SELECT COUNT(*) FROM budget b WHERE b.category_id = c.id AND b.enabled = 1) AS enabled_budget_count,
               (SELECT COUNT(*) FROM recurring_rule r WHERE r.category_id = c.id) AS rule_count,
               (SELECT COUNT(*) FROM voice_alias v WHERE v.category_id = c.id) AS alias_count
        FROM category c
        """,
    )
    fun observeUsages(): Flow<List<CategoryUsage>>

    /** 单个分类引用统计（删除 / 清理事务内复核）。 */
    @Query(
        """
        SELECT c.id AS category_id,
               (SELECT COUNT(*) FROM txn t WHERE t.category_id = c.id) AS txn_count,
               (SELECT COUNT(*) FROM txn t WHERE t.category_id = c.id AND t.deleted_at IS NULL) AS active_txn_count,
               (SELECT COUNT(*) FROM budget b WHERE b.category_id = c.id) AS budget_count,
               (SELECT COUNT(*) FROM budget b WHERE b.category_id = c.id AND b.enabled = 1) AS enabled_budget_count,
               (SELECT COUNT(*) FROM recurring_rule r WHERE r.category_id = c.id) AS rule_count,
               (SELECT COUNT(*) FROM voice_alias v WHERE v.category_id = c.id) AS alias_count
        FROM category c
        WHERE c.id = :categoryId
        """,
    )
    suspend fun getUsage(categoryId: Long): CategoryUsage?

    /** 清空全部分类（清空全部数据用）。 */
    @Query("DELETE FROM category")
    suspend fun deleteAll(): Int

    /** 全表按 id 升序读取（JSON 备份导出用，含已归档）。 */
    @Query("SELECT * FROM category ORDER BY id ASC")
    suspend fun getAllRows(): List<CategoryEntity>
}
