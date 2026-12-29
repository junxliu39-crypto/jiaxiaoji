package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
import kotlinx.serialization.Serializable

/**
 * 周期记账规则（recurring_rule，v1.1 功能，M0 先建表）。
 * - freq=weekly 必填 weekday（1=周一 … 7=周日）；
 * - freq=monthly 用 day_of_month（超出当月天数取月末）；
 * - freq=yearly 必填 month_of_year + day_of_month（2 月 29 日平年取 2 月 28 日）。
 */
@Entity(
    tableName = "recurring_rule",
    foreignKeys = [
        ForeignKey(entity = LedgerEntity::class, parentColumns = ["id"], childColumns = ["ledger_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["category_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["account_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["to_account_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index(value = ["ledger_id"], name = "idx_recurring_ledger"),
        Index(value = ["category_id"], name = "idx_recurring_category"),
        Index(value = ["account_id"], name = "idx_recurring_account"),
        Index(value = ["to_account_id"], name = "idx_recurring_to_account"),
    ],
)
@Serializable
data class RecurringRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long,
    val type: TxnType,
    /** 单位分，恒为正 */
    val amount: Long,
    @ColumnInfo(name = "category_id")
    val categoryId: Long? = null,
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "to_account_id")
    val toAccountId: Long? = null,
    val note: String = "",
    val freq: RecurrenceFreq,
    @ColumnInfo(name = "interval_n")
    val intervalN: Int = 1,
    /** 1..7，周一=1；weekly 必填 */
    val weekday: Int? = null,
    /** 1..31；monthly / yearly 用 */
    @ColumnInfo(name = "day_of_month")
    val dayOfMonth: Int? = null,
    /** 1..12；yearly 必填 */
    @ColumnInfo(name = "month_of_year")
    val monthOfYear: Int? = null,
    /** 开始日期（epoch day） */
    @ColumnInfo(name = "start_on")
    val startOn: Long,
    @ColumnInfo(name = "end_on")
    val endOn: Long? = null,
    /** 下一次待生成的日期（epoch day） */
    @ColumnInfo(name = "next_run_on")
    val nextRunOn: Long,
    @ColumnInfo(name = "last_generated_on")
    val lastGeneratedOn: Long? = null,
    val enabled: Boolean = true,
)
