package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.core.util.NameNormalizer
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 语音纠错学习（方案 6.14.4）：用户在编辑器 / 确认流程里把某个语音关键词改选到别的分类后，
 * 写入 `voice_alias(keyword -> category_id)`；下次解析同一关键词优先命中个人习惯。
 * - 关键词按 [NameNormalizer] 归一化（与解析器 `VoiceDraft.keyword` 口径一致），空串忽略；
 * - 目标分类必须存在且未归档，否则不写入；
 * - 已有同关键词记录时更新分类并 `hit_count + 1`、刷新 `updated_at`；不存在时插入 `hit_count = 1`；
 * - 单事务内查改，避免并发重复插入撞关键词唯一索引。
 */
@Singleton
class RecordVoiceAliasUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(keyword: String, categoryId: Long): Boolean {
        val normalized = NameNormalizer.normalize(keyword)
        if (normalized.isEmpty()) return false
        return database.withTransaction {
            val category = database.categoryDao().getById(categoryId)
            if (category == null || category.archived) return@withTransaction false
            val now = System.currentTimeMillis()
            val existing = database.voiceAliasDao().getByKeyword(normalized)
            if (existing == null) {
                database.voiceAliasDao().insert(
                    VoiceAliasEntity(
                        keyword = normalized,
                        categoryId = categoryId,
                        hitCount = 1,
                        updatedAt = now,
                    ),
                )
            } else {
                database.voiceAliasDao().updateByKeyword(normalized, categoryId, now)
            }
            true
        }
    }
}
