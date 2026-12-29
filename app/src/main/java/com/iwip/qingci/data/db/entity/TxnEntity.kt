package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.iwip.qingci.domain.model.TxnType
import kotlinx.serialization.Serializable

/**
 * 流水（txn）。金额恒为正（分），方向由 type 决定：expense 减账户、income 加账户、
 * refund 加回账户（按分类冲减支出，不进收入）、transfer 从 account 转向 to_account。
 *
 * 关于两个「特殊唯一索引」：
 * - idx_txn_recurring_active 在实体里声明为普通唯一索引，仅用于让 Room 的 schema 校验认可该索引；
 *   真实物理索引由 [com.iwip.qingci.data.db.AppDatabase] 的 Callback 先 DROP 再重建为
 *   「部分唯一索引（WHERE recurring_rule_id IS NOT NULL AND deleted_at IS NULL）」。
 *   PRAGMA index_xinfo 读到的列与原声明一致（仅列与唯一性参与校验），因此重开数据库校验可通过。
 */
@Entity(
    tableName = "txn",
    foreignKeys = [
        ForeignKey(entity = LedgerEntity::class, parentColumns = ["id"], childColumns = ["ledger_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["category_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["account_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["to_account_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = RecurringRuleEntity::class, parentColumns = ["id"], childColumns = ["recurring_rule_id"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = TxnEntity::class, parentColumns = ["id"], childColumns = ["refund_of_txn_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [
        Index(value = ["ledger_id", "deleted_at", "type", "occurred_on", "category_id"], name = "idx_txn_stats"),
        Index(value = ["account_id"], name = "idx_txn_account"),
        Index(value = ["to_account_id"], name = "idx_txn_to_account"),
        Index(value = ["category_id"], name = "idx_txn_category"),
        Index(value = ["recurring_rule_id", "occurred_on"], name = "idx_txn_recurring_ref"),
        Index(value = ["recurring_rule_id", "occurred_on"], unique = true, name = "idx_txn_recurring_active"),
        Index(value = ["deleted_at"], name = "idx_txn_deleted"),
        Index(value = ["refund_of_txn_id"], name = "idx_txn_refund_of"),
    ],
)
@Serializable
data class TxnEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long,
    val type: TxnType,
    /** 分，恒为正 */
    val amount: Long,
    /** transfer 为空；refund 必填且应与原支出同分类 */
    @ColumnInfo(name = "category_id")
    val categoryId: Long? = null,
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "to_account_id")
    val toAccountId: Long? = null,
    /** 业务日期 epoch day */
    @ColumnInfo(name = "occurred_on")
    val occurredOn: Long,
    /** 当天第几分钟（0..1439），可空 */
    @ColumnInfo(name = "occurred_time")
    val occurredTime: Int? = null,
    val note: String = "",
    /** 收据相对路径，如 receipts/2026-12/xxx.webp */
    @ColumnInfo(name = "receipt_path")
    val receiptPath: String? = null,
    @ColumnInfo(name = "recurring_rule_id")
    val recurringRuleId: Long? = null,
    /** 仅 refund：被退款的支出流水 id */
    @ColumnInfo(name = "refund_of_txn_id")
    val refundOfTxnId: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    /** 非空表示在回收站（软删除）；周期幂等与统计均排除 */
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long? = null,
)
