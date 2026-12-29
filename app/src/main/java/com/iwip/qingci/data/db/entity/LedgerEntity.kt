package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 账本（ledger）。v1 为扁平结构：多账本、独立分类与账户。 */
@Entity(tableName = "ledger")
@Serializable
data class LedgerEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val icon: String = "",
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean = false,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
