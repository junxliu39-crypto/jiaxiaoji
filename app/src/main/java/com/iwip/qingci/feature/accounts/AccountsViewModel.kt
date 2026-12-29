package com.iwip.qingci.feature.accounts

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.R
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.usecase.ArchiveAccountResult
import com.iwip.qingci.domain.usecase.ArchiveAccountUseCase
import com.iwip.qingci.domain.usecase.DeleteAccountResult
import com.iwip.qingci.domain.usecase.DeleteAccountUseCase
import com.iwip.qingci.domain.usecase.RestoreAccountUseCase
import com.iwip.qingci.domain.usecase.SaveAccountResult
import com.iwip.qingci.domain.usecase.SaveAccountUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 账户管理行：账户 + 实时余额 + 引用统计（决定能否删除、归档前是否提示停用周期规则）。 */
data class AccountRow(
    val account: AccountEntity,
    val balance: Long,
    val txnCount: Int,
    val ruleCount: Int,
    val enabledRuleCount: Int,
) {
    val isLiability: Boolean get() = account.type.isLiability

    /** 仅当没有任何流水（含回收站）与周期规则引用时才允许彻底删除（方案 5.5）。 */
    val canDelete: Boolean get() = txnCount == 0 && ruleCount == 0
}

/** 账户管理页状态（派生：分组、净资产、小计均来自同一份全量列表，随 Room Flow 实时刷新）。 */
data class AccountsUiState(
    val loading: Boolean = true,
    val ledgerName: String = "",
    /** 全部账户（含已归档），未归档在前 */
    val rows: List<AccountRow> = emptyList(),
) {
    val activeRows: List<AccountRow> get() = rows.filter { !it.account.archived }
    val archivedRows: List<AccountRow> get() = rows.filter { it.account.archived }
    val assetRows: List<AccountRow> get() = activeRows.filter { !it.isLiability }
    val liabilityRows: List<AccountRow> get() = activeRows.filter { it.isLiability }
    val activeCount: Int get() = activeRows.size

    /** 净资产 = 未归档且计入净资产的账户余额之和（负债为负），口径见方案 5.4 / 6.4。 */
    val netAssets: Long get() = activeRows.filter { it.account.includeInNetAssets }.sumOf { it.balance }
    val assetsIncluded: Long get() = activeRows.filter { !it.isLiability && it.account.includeInNetAssets }.sumOf { it.balance }
    val liabilitiesIncluded: Long get() = activeRows.filter { it.isLiability && it.account.includeInNetAssets }.sumOf { it.balance }
}

/** 账户管理页一次性事件（Snackbar 提示与弹层关闭）。 */
sealed interface AccountsEvent {
    data object Saved : AccountsEvent
    data class SaveFailed(@StringRes val messageRes: Int) : AccountsEvent
    data class Archived(val name: String, val disabledRules: Int) : AccountsEvent
    data class ArchiveFailed(@StringRes val messageRes: Int) : AccountsEvent
    data class Restored(val name: String) : AccountsEvent
    data class Deleted(val name: String) : AccountsEvent
    data class DeleteFailed(@StringRes val messageRes: Int) : AccountsEvent
    data class Error(@StringRes val messageRes: Int) : AccountsEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccountsViewModel @Inject constructor(
    ledgerRepository: CurrentLedgerRepository,
    accountDao: AccountDao,
    private val saveAccountUseCase: SaveAccountUseCase,
    private val archiveAccountUseCase: ArchiveAccountUseCase,
    private val restoreAccountUseCase: RestoreAccountUseCase,
    private val deleteAccountUseCase: DeleteAccountUseCase,
) : ViewModel() {

    val uiState: StateFlow<AccountsUiState> = ledgerRepository.observeCurrent()
        .flatMapLatest { ledger ->
            if (ledger == null) {
                flowOf(AccountsUiState())
            } else {
                combine(
                    accountDao.observeAllWithBalance(ledger.id),
                    accountDao.observeUsages(),
                ) { list, usages ->
                    val usageById = usages.associateBy { it.accountId }
                    AccountsUiState(
                        loading = false,
                        ledgerName = ledger.name,
                        rows = list.map { item ->
                            val usage = usageById[item.account.id]
                            AccountRow(
                                account = item.account,
                                balance = item.balance,
                                txnCount = usage?.txnCount ?: 0,
                                ruleCount = usage?.ruleCount ?: 0,
                                enabledRuleCount = usage?.enabledRuleCount ?: 0,
                            )
                        },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsUiState())

    private val _events = MutableSharedFlow<AccountsEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    fun saveAccount(
        accountId: Long?,
        rawName: String,
        type: AccountType,
        initialBalanceCents: Long,
        includeInNetAssets: Boolean,
        icon: String,
        color: String,
    ) {
        viewModelScope.launch {
            when (val result = saveAccountUseCase(accountId, rawName, type, initialBalanceCents, includeInNetAssets, icon, color)) {
                is SaveAccountResult.Saved -> _events.emit(AccountsEvent.Saved)
                is SaveAccountResult.Invalid -> _events.emit(AccountsEvent.SaveFailed(result.error.messageRes()))
            }
        }
    }

    fun archiveAccount(row: AccountRow) {
        viewModelScope.launch {
            when (val result = archiveAccountUseCase(row.account.id)) {
                is ArchiveAccountResult.Archived -> _events.emit(AccountsEvent.Archived(row.account.name, result.disabledRules))
                is ArchiveAccountResult.Failed -> _events.emit(AccountsEvent.ArchiveFailed(result.error.messageRes()))
            }
        }
    }

    fun restoreAccount(row: AccountRow) {
        viewModelScope.launch {
            if (restoreAccountUseCase(row.account.id)) {
                _events.emit(AccountsEvent.Restored(row.account.name))
            } else {
                _events.emit(AccountsEvent.Error(R.string.account_err_not_found))
            }
        }
    }

    fun deleteAccount(row: AccountRow) {
        viewModelScope.launch {
            when (val result = deleteAccountUseCase(row.account.id)) {
                DeleteAccountResult.Deleted -> _events.emit(AccountsEvent.Deleted(row.account.name))
                is DeleteAccountResult.Invalid -> _events.emit(AccountsEvent.DeleteFailed(result.error.messageRes()))
            }
        }
    }

    private fun SaveAccountResult.Error.messageRes(): Int = when (this) {
        SaveAccountResult.Error.EMPTY_NAME -> R.string.account_err_empty
        SaveAccountResult.Error.NAME_TOO_LONG -> R.string.account_err_long
        SaveAccountResult.Error.DUPLICATE_NAME -> R.string.account_err_dup
        SaveAccountResult.Error.INVALID_INITIAL_BALANCE -> R.string.account_err_initial
        SaveAccountResult.Error.NOT_FOUND -> R.string.account_err_not_found
        SaveAccountResult.Error.NO_LEDGER -> R.string.editor_error_no_ledger
        SaveAccountResult.Error.FAILED -> R.string.account_err_failed
    }

    private fun ArchiveAccountResult.Error.messageRes(): Int = when (this) {
        ArchiveAccountResult.Error.NOT_FOUND -> R.string.account_err_not_found
        ArchiveAccountResult.Error.ALREADY_ARCHIVED -> R.string.account_err_failed
        ArchiveAccountResult.Error.LAST_ACTIVE -> R.string.account_err_last_active
    }

    private fun DeleteAccountResult.Error.messageRes(): Int = when (this) {
        DeleteAccountResult.Error.NOT_FOUND -> R.string.account_err_not_found
        DeleteAccountResult.Error.IN_USE_TXN, DeleteAccountResult.Error.IN_USE_RULE -> R.string.account_delete_in_use
        DeleteAccountResult.Error.LAST_ACTIVE -> R.string.account_err_last_active
    }
}
