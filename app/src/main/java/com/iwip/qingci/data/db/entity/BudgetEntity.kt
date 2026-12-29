package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * 预算（budget）：category_id 为空表示月总预算，非空表示分类预算；period v1 仅 monthly。
 * 同一账本同一作用域（账本 + 分类 + 周期）唯一：由表达式唯一索引 idx_budget_scope 保证。
 *
 * 与 txn 的 idx_txn_recurring_active 同理：实体里先声明普通唯一索引 (ledger_id, period) 让 Room 校验认可，
 * 物理索引由 AppDatabase Callback 重建为 `budget(ledger_id, IFNULL(category_id, 0), period)`；
 * PRAGMA index_xinfo 读取时表达式列被忽略，只得到 (ledger_id, period)，因此校验仍然通过。
 */
@Entity(
    tableName = "budget",
    foreignKeys = [
        ForeignKey(entity = LedgerEntity::class, parentColumns = ["id"], childColumns = ["ledger_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["category_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index(value = ["ledger_id"], name = "idx_budget_ledger"),
        Index(value = ["category_id"], name = "idx_budget_category"),
        Index(value = ["ledger_id", "period"], unique = true, name = "idx_budget_scope"),
    ],
)
@Serializable
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long,
    /** NULL = 月总预算 */
    @ColumnInfo(name = "category_id")
    val categoryId: Long? = null,
    /** v1 仅 monthly，其余值预留 */
    val period: String = "monthly",
    /** 单位分，必须 > 0 */
    val amount: Long,
    /** 生效起始日 epoch day（按月对齐） */
    @ColumnInfo(name = "effective_from")
    val effectiveFrom: Long,
    val enabled: Boolean = true,
)
