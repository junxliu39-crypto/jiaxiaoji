package com.iwip.qingci.domain.usecase

import com.iwip.qingci.core.util.Money
import com.iwip.qingci.core.util.NameNormalizer
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.AccountVisuals
import javax.inject.Inject
import javax.inject.Singleton

/** 新建 / 编辑账户结果（账户管理页）。 */
sealed interface SaveAccountResult {
    data class Saved(val id: Long) : SaveAccountResult
    data class Invalid(val error: Error) : SaveAccountResult

    enum class Error { EMPTY_NAME, NAME_TOO_LONG, DUPLICATE_NAME, INVALID_INITIAL_BALANCE, NOT_FOUND, NO_LEDGER, FAILED }
}

/**
 * 新建 / 编辑账户（方案 6.4）：
 * - 名称归一化后 ≤12 字，同账本未归档账户不重名（编辑排除自身；已归档账户不参与重名，与无唯一索引的 schema 一致）；
 * - 期初余额可正可负（信用卡 / 应付欠款填负数），绝对值不超过 [Money.MAX_CENTS]；
 * - 图标 / 颜色未指定时按类型取默认值（[AccountVisuals]）；新建排在末尾、计入净资产由调用方传入。
 */
@Singleton
class SaveAccountUseCase @Inject constructor(
    private val accountDao: AccountDao,
    private val ledgerRepository: CurrentLedgerRepository,
) {
    suspend operator fun invoke(
        accountId: Long?,
        rawName: String,
        type: AccountType,
        initialBalanceCents: Long,
        includeInNetAssets: Boolean,
        icon: String?,
        color: String?,
    ): SaveAccountResult {
        val normalized = NameNormalizer.normalize(rawName)
        if (normalized.isEmpty()) return SaveAccountResult.Invalid(SaveAccountResult.Error.EMPTY_NAME)
        if (normalized.codePointCount(0, normalized.length) > MAX_NAME_LENGTH) {
            return SaveAccountResult.Invalid(SaveAccountResult.Error.NAME_TOO_LONG)
        }
        if (initialBalanceCents > Money.MAX_CENTS || initialBalanceCents < -Money.MAX_CENTS) {
            return SaveAccountResult.Invalid(SaveAccountResult.Error.INVALID_INITIAL_BALANCE)
        }
        val visual = AccountVisuals.of(type)
        val iconName = icon?.takeIf { it.isNotBlank() } ?: visual.icon
        val colorHex = color?.takeIf { it.isNotBlank() } ?: visual.color

        if (accountId == null) {
            val ledgerId = ledgerRepository.currentId()
                ?: return SaveAccountResult.Invalid(SaveAccountResult.Error.NO_LEDGER)
            if (accountDao.getActiveByNameExcluding(ledgerId, normalized, -1L) != null) {
                return SaveAccountResult.Invalid(SaveAccountResult.Error.DUPLICATE_NAME)
            }
            val entity = AccountEntity(
                ledgerId = ledgerId,
                name = normalized,
                type = type,
                initialBalance = initialBalanceCents,
                icon = iconName,
                color = colorHex,
                includeInNetAssets = includeInNetAssets,
                sortOrder = (accountDao.maxSortOrder(ledgerId) ?: -1) + 1,
                archived = false,
            )
            val id = runCatching { accountDao.insert(entity) }.getOrElse {
                return SaveAccountResult.Invalid(SaveAccountResult.Error.FAILED)
            }
            return SaveAccountResult.Saved(id)
        }

        val existing = accountDao.getById(accountId)
            ?: return SaveAccountResult.Invalid(SaveAccountResult.Error.NOT_FOUND)
        if (accountDao.getActiveByNameExcluding(existing.ledgerId, normalized, accountId) != null) {
            return SaveAccountResult.Invalid(SaveAccountResult.Error.DUPLICATE_NAME)
        }
        val updated = existing.copy(
            name = normalized,
            type = type,
            initialBalance = initialBalanceCents,
            icon = iconName,
            color = colorHex,
            includeInNetAssets = includeInNetAssets,
        )
        val rows = runCatching { accountDao.update(updated) }.getOrElse {
            return SaveAccountResult.Invalid(SaveAccountResult.Error.FAILED)
        }
        return if (rows > 0) SaveAccountResult.Saved(accountId) else SaveAccountResult.Invalid(SaveAccountResult.Error.NOT_FOUND)
    }

    companion object {
        const val MAX_NAME_LENGTH = 12
    }
}
