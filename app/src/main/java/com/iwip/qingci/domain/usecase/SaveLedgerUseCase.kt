package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.domain.model.LedgerRules
import javax.inject.Inject
import javax.inject.Singleton

/** 新建 / 编辑账本结果。 */
sealed interface SaveLedgerResult {
    /** [created] 为 true 表示新建（调用方决定是否切换为当前账本） */
    data class Saved(val id: Long, val created: Boolean) : SaveLedgerResult
    data class Invalid(val error: Error) : SaveLedgerResult

    enum class Error { EMPTY_NAME, NAME_TOO_LONG, DUPLICATE_NAME, NOT_FOUND, FAILED }
}

/**
 * 新建 / 编辑账本（方案 3.3 / 6.6）：
 * - 名称归一化后 ≤10 字，未归档账本不重名（已归档不参与，编辑排除自身）；
 * - 新建账本图标默认 [LedgerRules.DEFAULT_ICON]，排到未归档末尾，非「默认账本」；
 * - 编辑只改名称与图标，保留 archived / sort_order / is_default / created_at；
 * - 新建 / 编辑后统一归一化排序（未归档 0..n-1，已归档顺延）。
 */
@Singleton
class SaveLedgerUseCase @Inject constructor(
    private val database: AppDatabase,
) {
    suspend operator fun invoke(
        ledgerId: Long?,
        rawName: String,
        icon: String?,
    ): SaveLedgerResult {
        val normalized = LedgerRules.normalizeName(rawName)
        when (LedgerRules.validateName(normalized)) {
            LedgerRules.NameError.EMPTY -> return SaveLedgerResult.Invalid(SaveLedgerResult.Error.EMPTY_NAME)
            LedgerRules.NameError.TOO_LONG -> return SaveLedgerResult.Invalid(SaveLedgerResult.Error.NAME_TOO_LONG)
            LedgerRules.NameError.DUPLICATE, null -> Unit
        }
        return database.withTransaction {
            val ledgerDao = database.ledgerDao()
            val all = ledgerDao.getAllRows()
            if (LedgerRules.isDuplicateName(normalized, all, excludeId = ledgerId)) {
                return@withTransaction SaveLedgerResult.Invalid(SaveLedgerResult.Error.DUPLICATE_NAME)
            }
            if (ledgerId == null) {
                val entity = LedgerEntity(
                    name = normalized,
                    icon = icon?.takeIf { it.isNotBlank() } ?: LedgerRules.DEFAULT_ICON,
                    isDefault = false,
                    sortOrder = (ledgerDao.maxSortOrder() ?: -1) + 1,
                    archived = false,
                    createdAt = System.currentTimeMillis(),
                )
                val id = runCatching { ledgerDao.insert(entity) }.getOrElse {
                    return@withTransaction SaveLedgerResult.Invalid(SaveLedgerResult.Error.FAILED)
                }
                LedgerSorting.normalize(ledgerDao)
                SaveLedgerResult.Saved(id = id, created = true)
            } else {
                val existing = ledgerDao.getById(ledgerId)
                    ?: return@withTransaction SaveLedgerResult.Invalid(SaveLedgerResult.Error.NOT_FOUND)
                val iconName = icon?.takeIf { it.isNotBlank() }
                    ?: existing.icon.ifBlank { LedgerRules.DEFAULT_ICON }
                val updated = existing.copy(name = normalized, icon = iconName)
                val rows = runCatching { ledgerDao.update(updated) }.getOrElse {
                    return@withTransaction SaveLedgerResult.Invalid(SaveLedgerResult.Error.FAILED)
                }
                if (rows > 0) {
                    SaveLedgerResult.Saved(id = ledgerId, created = false)
                } else {
                    SaveLedgerResult.Invalid(SaveLedgerResult.Error.NOT_FOUND)
                }
            }
        }
    }
}
