package com.iwip.qingci.data.db.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.flow.Flow

/** 近 90 天分类使用频次加权分：近 30 天每笔计 3 分、31–90 天每笔计 1 分（方案 6.1「最近常用」）。 */
data class RecentCategoryRow(
    val categoryId: Long,
    val score: Int,
)

/** 最近备注词条：按使用次数降序、最近使用时间降序（记一笔备注快捷选择，方案 6.1）。 */
data class RecentNoteRow(
    val note: String,
    val useCount: Int,
    val lastUsedAt: Long,
)

/** 月度汇总投影：支出已扣退款（支出 = expense - refund），收入只算 income（方案 5.4 / 6.7）。 */
data class MonthSummary(
    val expenseTotal: Long,
    val incomeTotal: Long,
    val txnCount: Int,
)

/** 明细列表投影：流水本体 + 分类 / 账户展示字段（转账无分类，category* 为 null）。 */
data class TxnWithRefs(
    @Embedded val txn: TxnEntity,
    val categoryName: String?,
    val categoryIcon: String?,
    val categoryColor: String?,
    val accountName: String?,
    val toAccountName: String?,
)

/**
 * 统计页每日汇总投影（方案 6.7）：支出 = expense − refund，收入只算 income；
 * 转账金额与笔数均记为 0，不参与收支；仅统计未删除流水。
 */
data class StatsDailyRow(
    val epochDay: Long,
    val expenseAmount: Long,
    val incomeAmount: Long,
    val expenseCount: Int,
    val incomeCount: Int,
)

/**
 * CSV 导出投影（方案 6.12）：未删除流水 + 分类 / 账户 / 转入账户 / 账本名称。
 * 分页按 id 升序稳定排序，金额恒为正（分），方向由 type 表达。
 */
data class CsvExportRow(
    val id: Long,
    val occurredOn: Long,
    val occurredTime: Int?,
    val type: TxnType,
    val categoryName: String?,
    val accountName: String?,
    val toAccountName: String?,
    val amount: Long,
    val note: String,
    val ledgerName: String?,
    val receiptPath: String?,
)

/** 统计页分类汇总投影：按 category_id 分组，同时给出支出（已扣退款）与收入口径。 */
data class StatsCategoryRow(
    val categoryId: Long?,
    val expenseAmount: Long,
    val incomeAmount: Long,
    val expenseCount: Int,
    val incomeCount: Int,
)

/** 回收站列表投影（方案 6.10）：软删除流水 + 分类 / 账户展示字段 + 删除时间（毫秒）。 */
data class DeletedTxnRow(
    val id: Long,
    val type: TxnType,
    val amount: Long,
    val categoryName: String?,
    val categoryIcon: String?,
    val categoryColor: String?,
    val accountName: String?,
    val toAccountName: String?,
    val occurredOn: Long,
    val occurredTime: Int?,
    val note: String,
    val receiptPath: String?,
    val deletedAt: Long,
)

@Dao
interface TxnDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(txn: TxnEntity): Long

    /** 整行更新（编辑保存：由用例保留 createdAt / 收据 / 周期规则等字段后整体写回）。 */
    @Update
    suspend fun update(txn: TxnEntity): Int

    @Query("SELECT COUNT(*) FROM txn")
    suspend fun count(): Int

    /** 清空全部流水（清空全部数据用；须先于账户 / 分类 / 账本删除，满足外键 RESTRICT）。 */
    @Query("DELETE FROM txn")
    suspend fun deleteAll(): Int

    /** 删除某账本的全部流水（含回收站软删除；彻底删除账本时在事务内最先执行）。 */
    @Query("DELETE FROM txn WHERE ledger_id = :ledgerId")
    suspend fun deleteByLedger(ledgerId: Long): Int

    /** 某账本全部流水的收据相对路径（含软删除；删除账本前先清理图片文件）。 */
    @Query("SELECT receipt_path FROM txn WHERE ledger_id = :ledgerId AND receipt_path IS NOT NULL")
    suspend fun getReceiptPathsByLedger(ledgerId: Long): List<String>

    /**
     * 周期补记查重（方案 6.9 / 8.2）：同规则同日已存在流水（含回收站中的软删除行）时不再补回，
     * 保证用户删掉的周期流水不会在下次补记时复活。
     */
    @Query("SELECT EXISTS(SELECT 1 FROM txn WHERE recurring_rule_id = :ruleId AND occurred_on = :occurredOn)")
    suspend fun existsForRecurring(ruleId: Long, occurredOn: Long): Boolean

    /** 周期补记写入：部分唯一索引 idx_txn_recurring_active 冲突时忽略（返回 -1），由生成器查重后兜底并发。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(txn: TxnEntity): Long

    /** 删除周期规则前清空已生成流水的引用（流水保留为普通流水，方案 5.5）。返回被解除引用的流水条数。 */
    @Query("UPDATE txn SET recurring_rule_id = NULL WHERE recurring_rule_id = :ruleId")
    suspend fun clearRecurringRule(ruleId: Long): Int

    /** 全表按 id 升序读取（JSON 备份导出用，含回收站中的软删除流水）。 */
    @Query("SELECT * FROM txn ORDER BY id ASC")
    suspend fun getAllRows(): List<TxnEntity>

    /** 某账本未删除流水总数（「我的」页账本卡片展示）。 */
    @Query("SELECT COUNT(*) FROM txn WHERE ledger_id = :ledgerId AND deleted_at IS NULL")
    fun observeActiveCount(ledgerId: Long): Flow<Int>

    @Query("SELECT * FROM txn WHERE id = :id")
    suspend fun getById(id: Long): TxnEntity?

    /**
     * 关联到某原支出的未删除退款总额（方案 5.4 / 6.7）：新增退款时 excludeTxnId 传 -1，
     * 编辑已有退款时传入自身 id 以排除自身。
     */
    @Query(
        """
        SELECT COALESCE(SUM(amount), 0)
        FROM txn
        WHERE refund_of_txn_id = :originalId
          AND type = 'refund'
          AND deleted_at IS NULL
          AND id != :excludeTxnId
        """,
    )
    suspend fun refundedAmountForOriginal(originalId: Long, excludeTxnId: Long): Long

    /** 合并分类：把源分类下的全部流水（含回收站软删除行）迁移到目标分类，返回受影响行数。 */
    @Query("UPDATE txn SET category_id = :toCategoryId WHERE category_id = :fromCategoryId")
    suspend fun migrateCategory(fromCategoryId: Long, toCategoryId: Long): Int

    @Query("SELECT * FROM txn ORDER BY occurred_on DESC, id DESC")
    fun observeAll(): Flow<List<TxnEntity>>

    /** 某账本闭区间 [startDay, endDay] 的月度汇总（含退款冲减；排除回收站流水）。 */
    @Query(
        """
        SELECT
            COALESCE(SUM(CASE
                WHEN type = 'expense' THEN amount
                WHEN type = 'refund'  THEN -amount
                ELSE 0 END), 0) AS expenseTotal,
            COALESCE(SUM(CASE WHEN type = 'income' THEN amount ELSE 0 END), 0) AS incomeTotal,
            COUNT(*) AS txnCount
        FROM txn
        WHERE ledger_id = :ledgerId
          AND deleted_at IS NULL
          AND occurred_on BETWEEN :startDay AND :endDay
        """,
    )
    fun observeMonthSummary(ledgerId: Long, startDay: Long, endDay: Long): Flow<MonthSummary>

    /**
     * 某账本闭区间 [startDay, endDay] 的明细列表（按月整体加载，方案 6.2）：
     * 联查分类与账户名称，排除已软删除；组内按 occurred_time（空视为最早）→ 创建时间 → id 倒序。
     */
    @Query(
        """
        SELECT t.*,
               c.name AS categoryName,
               c.icon AS categoryIcon,
               c.color AS categoryColor,
               a.name AS accountName,
               a2.name AS toAccountName
        FROM txn t
        LEFT JOIN category c ON c.id = t.category_id
        LEFT JOIN account a ON a.id = t.account_id
        LEFT JOIN account a2 ON a2.id = t.to_account_id
        WHERE t.ledger_id = :ledgerId
          AND t.deleted_at IS NULL
          AND t.occurred_on BETWEEN :startDay AND :endDay
        ORDER BY t.occurred_on DESC, COALESCE(t.occurred_time, -1) DESC, t.created_at DESC, t.id DESC
        """,
    )
    fun observeMonthTxns(ledgerId: Long, startDay: Long, endDay: Long): Flow<List<TxnWithRefs>>

    /**
     * 明细搜索 / 高级筛选（方案 6.2 / 6.11）：当前账本未删除流水跨月查询。
     * 所有条件均为可选（空串 / null 视为不限），条件间 AND 组合：
     * - keywordPattern 为已转义并包好 `%` 的模式（空白传空串表示不筛选关键词），`ESCAPE '\'` 防止 % _ 被当通配符；
     * - type 为流水类型 key（expense / income / transfer / refund）；
     * - accountId 同时命中转出账户与转入账户（转账在两侧账户下都能查到）；
     * - 日期按业务日期 occurred_on 闭区间，金额按流水正金额闭区间。
     * 排序与月度明细一致（日期倒序 → 时间倒序 → 创建时间倒序 → id 倒序）。
     */
    @Query(
        """
        SELECT t.*,
               c.name AS categoryName,
               c.icon AS categoryIcon,
               c.color AS categoryColor,
               a.name AS accountName,
               a2.name AS toAccountName
        FROM txn t
        LEFT JOIN category c ON c.id = t.category_id
        LEFT JOIN account a ON a.id = t.account_id
        LEFT JOIN account a2 ON a2.id = t.to_account_id
        WHERE t.ledger_id = :ledgerId
          AND t.deleted_at IS NULL
          AND (:keywordPattern = '' OR t.note LIKE :keywordPattern ESCAPE '\')
          AND (:type IS NULL OR t.type = :type)
          AND (:categoryId IS NULL OR t.category_id = :categoryId)
          AND (:accountId IS NULL OR t.account_id = :accountId OR t.to_account_id = :accountId)
          AND (:startDay IS NULL OR t.occurred_on >= :startDay)
          AND (:endDay IS NULL OR t.occurred_on <= :endDay)
          AND (:minAmount IS NULL OR t.amount >= :minAmount)
          AND (:maxAmount IS NULL OR t.amount <= :maxAmount)
        ORDER BY t.occurred_on DESC, COALESCE(t.occurred_time, -1) DESC, t.created_at DESC, t.id DESC
        """,
    )
    fun observeFiltered(
        ledgerId: Long,
        keywordPattern: String,
        type: String?,
        categoryId: Long?,
        accountId: Long?,
        startDay: Long?,
        endDay: Long?,
        minAmount: Long?,
        maxAmount: Long?,
    ): Flow<List<TxnWithRefs>>

    /** 软删除（进回收站）：记录 deleted_at，统计与列表自动排除；撤销即把 deleted_at 置空。 */
    @Query("UPDATE txn SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id AND deleted_at IS NULL")
    suspend fun softDelete(id: Long, deletedAt: Long): Int

    /** 物理删除一笔仍在正常列表中的流水（语音确认后的即时撤销使用，不进回收站）。 */
    @Query("DELETE FROM txn WHERE id = :id AND deleted_at IS NULL")
    suspend fun deleteActiveById(id: Long): Int

    @Query("UPDATE txn SET deleted_at = NULL, updated_at = :restoredAt WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun restore(id: Long, restoredAt: Long): Int

    /** 某账本近 90 天各分类使用加权分（排除软删除；用于记一笔「最近常用」排序）。 */
    @Query(
        """
        SELECT category_id AS categoryId,
               SUM(CASE WHEN occurred_on >= :recentFromDay THEN 3 ELSE 1 END) AS score
        FROM txn
        WHERE ledger_id = :ledgerId
          AND deleted_at IS NULL
          AND category_id IS NOT NULL
          AND occurred_on BETWEEN :fromDay AND :toDay
        GROUP BY category_id
        ORDER BY score DESC, MAX(occurred_on) DESC, category_id ASC
        """,
    )
    fun observeRecentCategories(
        ledgerId: Long,
        fromDay: Long,
        recentFromDay: Long,
        toDay: Long,
    ): Flow<List<RecentCategoryRow>>

    /** 最近备注词条（按频次、使用时间倒序；排除软删除与空白备注）。 */
    @Query(
        """
        SELECT note,
               COUNT(*) AS useCount,
               MAX(updated_at) AS lastUsedAt
        FROM txn
        WHERE ledger_id = :ledgerId
          AND deleted_at IS NULL
          AND TRIM(note) != ''
        GROUP BY note
        ORDER BY useCount DESC, lastUsedAt DESC
        LIMIT :limit
        """,
    )
    fun observeRecentNotes(ledgerId: Long, limit: Int): Flow<List<RecentNoteRow>>

    /**
     * 统计页每日汇总（闭区间 [startDay, endDay]）：按 occurred_on 分组，
     * 支出 = expense − refund、收入只算 income，转账记 0；排除回收站流水（方案 6.7）。
     */
    @Query(
        """
        SELECT occurred_on AS epochDay,
               COALESCE(SUM(CASE
                   WHEN type = 'expense' THEN amount
                   WHEN type = 'refund'  THEN -amount
                   ELSE 0 END), 0) AS expenseAmount,
               COALESCE(SUM(CASE WHEN type = 'income' THEN amount ELSE 0 END), 0) AS incomeAmount,
               COUNT(CASE WHEN type IN ('expense', 'refund') THEN 1 END) AS expenseCount,
               COUNT(CASE WHEN type = 'income' THEN 1 END) AS incomeCount
        FROM txn
        WHERE ledger_id = :ledgerId
          AND deleted_at IS NULL
          AND occurred_on BETWEEN :startDay AND :endDay
        GROUP BY occurred_on
        ORDER BY occurred_on ASC
        """,
    )
    fun observeStatsDaily(ledgerId: Long, startDay: Long, endDay: Long): Flow<List<StatsDailyRow>>

    /** 统计页分类汇总（闭区间）：按 category_id 分组，仅保留当前口径有流水的分类（转账组被排除）。 */
    @Query(
        """
        SELECT category_id AS categoryId,
               COALESCE(SUM(CASE
                   WHEN type = 'expense' THEN amount
                   WHEN type = 'refund'  THEN -amount
                   ELSE 0 END), 0) AS expenseAmount,
               COALESCE(SUM(CASE WHEN type = 'income' THEN amount ELSE 0 END), 0) AS incomeAmount,
               COUNT(CASE WHEN type IN ('expense', 'refund') THEN 1 END) AS expenseCount,
               COUNT(CASE WHEN type = 'income' THEN 1 END) AS incomeCount
        FROM txn
        WHERE ledger_id = :ledgerId
          AND deleted_at IS NULL
          AND occurred_on BETWEEN :startDay AND :endDay
        GROUP BY category_id
        HAVING COUNT(CASE WHEN type IN ('expense', 'refund') THEN 1 END) > 0
            OR COUNT(CASE WHEN type = 'income' THEN 1 END) > 0
        """,
    )
    fun observeStatsCategories(ledgerId: Long, startDay: Long, endDay: Long): Flow<List<StatsCategoryRow>>

    /**
     * 统计下钻流水（闭区间）：metric = expense 取支出 + 退款（按分类冲减口径），income 只取收入；
     * categoryId 非空时再按分类过滤；排序与明细页一致。
     */
    @Query(
        """
        SELECT t.*,
               c.name AS categoryName,
               c.icon AS categoryIcon,
               c.color AS categoryColor,
               a.name AS accountName,
               a2.name AS toAccountName
        FROM txn t
        LEFT JOIN category c ON c.id = t.category_id
        LEFT JOIN account a ON a.id = t.account_id
        LEFT JOIN account a2 ON a2.id = t.to_account_id
        WHERE t.ledger_id = :ledgerId
          AND t.deleted_at IS NULL
          AND t.occurred_on BETWEEN :startDay AND :endDay
          AND (
              (:metric = 'expense' AND t.type IN ('expense', 'refund'))
              OR (:metric = 'income' AND t.type = 'income')
          )
          AND (:categoryId IS NULL OR t.category_id = :categoryId)
        ORDER BY t.occurred_on DESC, COALESCE(t.occurred_time, -1) DESC, t.created_at DESC, t.id DESC
        """,
    )
    fun observeStatsDrill(
        ledgerId: Long,
        startDay: Long,
        endDay: Long,
        metric: String,
        categoryId: Long?,
    ): Flow<List<TxnWithRefs>>

    /**
     * CSV 导出分页游标（方案 8.3：游标分页逐行写出）：ledgerId 为空导出全部账本，
     * 排除软删除流水；按 id 升序保证分页稳定，金额恒为正，转账的 category / toAccount 按实际列取值。
     */
    @Query(
        """
        SELECT t.id AS id,
               t.occurred_on AS occurredOn,
               t.occurred_time AS occurredTime,
               t.type AS type,
               c.name AS categoryName,
               a.name AS accountName,
               a2.name AS toAccountName,
               t.amount AS amount,
               t.note AS note,
               l.name AS ledgerName,
               t.receipt_path AS receiptPath
        FROM txn t
        LEFT JOIN category c ON c.id = t.category_id
        LEFT JOIN account a ON a.id = t.account_id
        LEFT JOIN account a2 ON a2.id = t.to_account_id
        LEFT JOIN ledger l ON l.id = t.ledger_id
        WHERE t.deleted_at IS NULL
          AND (:ledgerId IS NULL OR t.ledger_id = :ledgerId)
        ORDER BY t.id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getCsvRows(ledgerId: Long?, limit: Int, offset: Int): List<CsvExportRow>

    // ---------------- 回收站与物理清理（方案 6.10 / 5.5） ----------------

    /** 回收站列表（当前账本）：按删除时间倒序、同毫秒按 id 倒序；联查分类与账户展示字段。 */
    @Query(
        """
        SELECT t.id AS id,
               t.type AS type,
               t.amount AS amount,
               c.name AS categoryName,
               c.icon AS categoryIcon,
               c.color AS categoryColor,
               a.name AS accountName,
               a2.name AS toAccountName,
               t.occurred_on AS occurredOn,
               t.occurred_time AS occurredTime,
               t.note AS note,
               t.receipt_path AS receiptPath,
               t.deleted_at AS deletedAt
        FROM txn t
        LEFT JOIN category c ON c.id = t.category_id
        LEFT JOIN account a ON a.id = t.account_id
        LEFT JOIN account a2 ON a2.id = t.to_account_id
        WHERE t.ledger_id = :ledgerId
          AND t.deleted_at IS NOT NULL
        ORDER BY t.deleted_at DESC, t.id DESC
        """,
    )
    fun observeDeleted(ledgerId: Long): Flow<List<DeletedTxnRow>>

    /** 某账本回收站条数（「我的」页入口右侧摘要）。 */
    @Query("SELECT COUNT(*) FROM txn WHERE ledger_id = :ledgerId AND deleted_at IS NOT NULL")
    fun observeDeletedCount(ledgerId: Long): Flow<Int>

    /** 已超过保留期的软删除流水（`deleted_at < cutoff`），供过期物理清理使用。 */
    @Query("SELECT * FROM txn WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff ORDER BY id ASC")
    suspend fun getExpiredDeleted(cutoff: Long): List<TxnEntity>

    /** 某账本回收站的全部软删除流水（「清空回收站」使用，含收据路径与删除时间）。 */
    @Query("SELECT * FROM txn WHERE ledger_id = :ledgerId AND deleted_at IS NOT NULL ORDER BY id ASC")
    suspend fun getDeletedByLedger(ledgerId: Long): List<TxnEntity>

    /**
     * 全部流水（含软删除）的收据相对路径：启动孤儿收据清理的保留集合，
     * 回收站中的流水在彻底删除前仍保留其收据文件。
     */
    @Query("SELECT receipt_path FROM txn WHERE receipt_path IS NOT NULL")
    suspend fun getAllReceiptPaths(): List<String>

    /**
     * 物理删除回收站中的流水（按 id 批量，单批 ≤ 500 避免 SQLite 变量上限）。
     * 仅删除 `deleted_at IS NOT NULL` 的行，避免与并发恢复竞争误删已恢复流水。
     */
    @Query("DELETE FROM txn WHERE id IN (:ids) AND deleted_at IS NOT NULL")
    suspend fun deleteInTrashByIds(ids: List<Long>): Int

    /** 按 id 取仍在回收站中的流水（物理删除前在事务内确认，已恢复的行不会被删除或清收据）。 */
    @Query("SELECT * FROM txn WHERE id IN (:ids) AND deleted_at IS NOT NULL")
    suspend fun getInTrashByIds(ids: List<Long>): List<TxnEntity>

    /** 物理删除原支出 / 退款流水前，解除退款流水对它们的引用（`refund_of_txn_id` 置空，方案 5.5）。 */
    @Query("UPDATE txn SET refund_of_txn_id = NULL WHERE refund_of_txn_id IN (:ids)")
    suspend fun clearRefundRefs(ids: List<Long>): Int
}
