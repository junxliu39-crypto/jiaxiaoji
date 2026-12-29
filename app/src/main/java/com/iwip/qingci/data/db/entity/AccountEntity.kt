package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.iwip.qingci.domain.model.AccountType
import kotlinx.serialization.Serializable

/**
 * 账户（account）。资产组：现金 / 储蓄卡 / 电子钱包 / 应收 / 投资；负债组：信用卡 / 应付。
 * 余额不冗余存储，由 v_account_balance 视图实时聚合（期初 + 流水）；负债账户余额天然为负。
 */
@Entity(
    tableName = "account",
    foreignKeys = [
        ForeignKey(
            entity = LedgerEntity::class,
            parentColumns = ["id"],
            childColumns = ["ledger_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["ledger_id"], name = "idx_account_ledger"),
    ],
)
@Serializable
data class AccountEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long,
    val name: String,
    val type: AccountType,
    /** 期初余额，单位分，可为负 */
    @ColumnInfo(name = "initial_balance")
    val initialBalance: Long = 0,
    val icon: String? = null,
    val color: String? = null,
    @ColumnInfo(name = "include_in_net_assets")
    val includeInNetAssets: Boolean = true,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    val archived: Boolean = false,
)
