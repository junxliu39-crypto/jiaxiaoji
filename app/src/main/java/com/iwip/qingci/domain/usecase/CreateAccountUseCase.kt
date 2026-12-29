package com.iwip.qingci.domain.usecase

import com.iwip.qingci.core.util.NameNormalizer
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.AccountVisuals
import javax.inject.Inject
import javax.inject.Singleton

/** 新建账户结果（记一笔账户弹层内联新建，后续账户管理复用同一用例）。 */
sealed interface CreateAccountResult {
    data class Created(val account: AccountEntity) : CreateAccountResult
    data class Invalid(val error: Error) : CreateAccountResult

    enum class Error { EMPTY_NAME, NAME_TOO_LONG, DUPLICATE_NAME, NO_LEDGER }
}

/**
 * 新建账户（方案 6.1 / 6.4 简化版）：当前账本内名称归一化后最多 12 字且不与未归档账户重名；
 * 期初余额 0、计入净资产；图标与颜色按账户类型取默认值；排序排在末尾。
 */
@Singleton
class CreateAccountUseCase @Inject constructor(
    private val accountDao: AccountDao,
    private val ledgerRepository: CurrentLedgerRepository,
) {
    suspend operator fun invoke(rawName: String, type: AccountType): CreateAccountResult {
        val normalized = NameNormalizer.normalize(rawName)
        if (normalized.isEmpty()) return CreateAccountResult.Invalid(CreateAccountResult.Error.EMPTY_NAME)
        if (normalized.codePointCount(0, normalized.length) > MAX_NAME_LENGTH) {
            return CreateAccountResult.Invalid(CreateAccountResult.Error.NAME_TOO_LONG)
        }
        val ledgerId = ledgerRepository.currentId()
            ?: return CreateAccountResult.Invalid(CreateAccountResult.Error.NO_LEDGER)
        if (accountDao.getActiveByName(ledgerId, normalized) != null) {
            return CreateAccountResult.Invalid(CreateAccountResult.Error.DUPLICATE_NAME)
        }
        val visual = AccountVisuals.of(type)
        val entity = AccountEntity(
            ledgerId = ledgerId,
            name = normalized,
            type = type,
            initialBalance = 0,
            icon = visual.icon,
            color = visual.color,
            includeInNetAssets = true,
            sortOrder = (accountDao.maxSortOrder(ledgerId) ?: -1) + 1,
            archived = false,
        )
        val id = accountDao.insert(entity)
        return CreateAccountResult.Created(entity.copy(id = id))
    }

    companion object {
        const val MAX_NAME_LENGTH = 12
    }
}
