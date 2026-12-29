package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 语音纠错学习（voice_alias，v1.1 功能，M0 先建表）：关键词 -> 用户改过的分类。 */
@Entity(
    tableName = "voice_alias",
    foreignKeys = [
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["category_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index(value = ["keyword"], unique = true, name = "idx_voice_alias_keyword"),
        Index(value = ["category_id"], name = "idx_voice_alias_category"),
    ],
)
@Serializable
data class VoiceAliasEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val keyword: String,
    @ColumnInfo(name = "category_id")
    val categoryId: Long,
    @ColumnInfo(name = "hit_count")
    val hitCount: Int = 1,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
