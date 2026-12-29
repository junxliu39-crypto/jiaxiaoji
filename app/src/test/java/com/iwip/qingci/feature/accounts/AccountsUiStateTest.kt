package com.iwip.qingci.feature.accounts

import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.domain.model.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 账户管理页状态派生规则：分组、净资产口径（仅未归档且计入净资产）、删除条件。 */
class AccountsUiStateTest {

    private fun row(
        id: Long,
        type: AccountType,
        balance: Long,
        includeInNetAssets: Boolean = true,
        archived: Boolean = false,
        txnCount: Int = 0,
        ruleCount: Int = 0,
    ) = AccountRow(
        account = AccountEntity(
            id = id,
            ledgerId = 1,
            name = "账户$id",
            type = type,
            includeInNetAssets = includeInNetAssets,
            archived = archived,
        ),
        balance = balance,
        txnCount = txnCount,
        ruleCount = ruleCount,
        enabledRuleCount = 0,
    )

    private val state = AccountsUiState(
        loading = false,
        ledgerName = "日常账本",
        rows = listOf(
            row(1, AccountType.CASH, 100_000),
            row(2, AccountType.CREDIT, -30_000),
            row(3, AccountType.INVEST, 20_000, includeInNetAssets = false),
            row(4, AccountType.DEBIT, 50_000, archived = true),
            row(5, AccountType.PAYABLE, -5_000, archived = true),
            row(6, AccountType.WALLET, 8_000, includeInNetAssets = false),
        ),
    )

    @Test
    fun grouping_splitsActiveAssetsLiabilitiesAndArchived() {
        assertEquals(listOf(1L, 3L, 6L), state.assetRows.map { it.account.id })
        assertEquals(listOf(2L), state.liabilityRows.map { it.account.id })
        assertEquals(listOf(4L, 5L), state.archivedRows.map { it.account.id })
        assertEquals(4, state.activeCount)
    }

    @Test
    fun netAssets_sumsOnlyActiveAndIncludedAccounts() {
        // 100000 - 30000 = 70000：不计净资产（投资、电子钱包）与已归档账户均不参与
        assertEquals(70_000L, state.netAssets)
        assertEquals(100_000L, state.assetsIncluded)
        assertEquals(-30_000L, state.liabilitiesIncluded)
        assertEquals(state.assetsIncluded + state.liabilitiesIncluded, state.netAssets)
    }

    @Test
    fun allArchivedOrExcluded_yieldsZeroNetAssets() {
        val empty = AccountsUiState(
            loading = false,
            rows = listOf(
                row(1, AccountType.CASH, 5_000, archived = true),
                row(2, AccountType.INVEST, 9_000, includeInNetAssets = false),
            ),
        )
        assertEquals(0L, empty.netAssets)
        assertTrue(empty.activeRows.isNotEmpty())
        assertEquals(1, empty.activeCount)
    }

    @Test
    fun canDelete_requiresNoTxnAndNoRule() {
        assertTrue(row(1, AccountType.CASH, 0).canDelete)
        assertFalse(row(1, AccountType.CASH, 0, txnCount = 1).canDelete)
        assertFalse(row(1, AccountType.CASH, 0, ruleCount = 1).canDelete)
    }
}
