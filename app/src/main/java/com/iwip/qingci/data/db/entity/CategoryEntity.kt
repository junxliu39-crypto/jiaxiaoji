package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.iwip.qingci.domain.model.CategoryType
import kotlinx.serialization.Serializable

/**
 * 分类（category），全局共享、扁平（v1 无二级）。名称入库前已归一化（去空格 + 全半角归一），
 * 同类型下唯一，由 idx_category_type_name 唯一索引兜底。
 * icon 存内置矢量图标名（如 food / bus），color 存 #RRGGBB。
 */
@Entity(
    tableName = "category",
    indices = [
        Index(value = ["type", "name"], unique = true, name = "idx_category_type_name"),
    ],
)
@Serializable
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: CategoryType,
    val name: String,
    val icon: String,
    val color: String? = null,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    val archived: Boolean = false,
)
