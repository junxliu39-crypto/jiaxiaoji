package com.iwip.qingci.feature.ledger

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.R
import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.LedgerRules
import com.iwip.qingci.domain.usecase.ArchiveLedgerResult
import com.iwip.qingci.domain.usecase.ArchiveLedgerUseCase
import com.iwip.qingci.domain.usecase.DeleteLedgerResult
import com.iwip.qingci.domain.usecase.DeleteLedgerUseCase
import com.iwip.qingci.domain.usecase.ReorderLedgersUseCase
import com.iwip.qingci.domain.usecase.RestoreLedgerResult
import com.iwip.qingci.domain.usecase.RestoreLedgerUseCase
import com.iwip.qingci.domain.usecase.SaveLedgerResult
import com.iwip.qingci.domain.usecase.SaveLedgerUseCase
import com.iwip.qingci.domain.usecase.SelectLedgerUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 账本管理行：账本 + 引用统计 + 是否为当前账本（决定展示标签、删除确认提示与切换行为）。 */
data class LedgerRow(
    val ledger: LedgerEntity,
    val txnCount: Int,
    val accountCount: Int,
    val budgetCount: Int,
    val ruleCount: Int,
    val receiptCount: Int,
    val isCurrent: Boolean,
)

/** 账本管理页状态（派生：未归档 / 已归档分组均来自同一份全量列表，随 Room Flow 实时刷新）。 */
data class LedgerUiState(
    val loading: Boolean = true,
    /** 全部账本（含已归档），未归档在前 */
    val rows: List<LedgerRow> = emptyList(),
) {
    val activeRows: List<LedgerRow> get() = rows.filter { !it.ledger.archived }
    val archivedRows: List<LedgerRow> get() = rows.filter { it.ledger.archived }
    val activeCount: Int get() = activeRows.size
}

/** 账本管理页一次性事件（Snackbar 提示与弹层关闭）。 */
sealed interface LedgerEvent {
    /** [created] 新建（[switched] 表示已自动切换为当前账本）；否则为编辑保存。 */
    data class Saved(val name: String, val created: Boolean, val switched: Boolean) : LedgerEvent
    data class SaveFailed(@StringRes val messageRes: Int) : LedgerEvent
    data class Switched(val name: String) : LedgerEvent
    data class Archived(val name: String, val switchedTo: String?) : LedgerEvent
    data class ArchiveFailed(@StringRes val messageRes: Int) : LedgerEvent
    data class Restored(val name: String) : LedgerEvent
    data class Deleted(val name: String) : LedgerEvent
    data class DeleteFailed(@StringRes val messageRes: Int) : LedgerEvent
    data class Error(@StringRes val messageRes: Int) : LedgerEvent
}

/** 账本管理页（方案 5.5 / 6.6）：列表、拖拽排序、新建 / 编辑、切换当前、归档 / 恢复 / 彻底删除。 */
@HiltViewModel
class LedgerViewModel @Inject constructor(
    ledgerRepository: CurrentLedgerRepository,
    ledgerDao: LedgerDao,
    private val saveLedgerUseCase: SaveLedgerUseCase,
    private val selectLedgerUseCase: SelectLedgerUseCase,
    private val archiveLedgerUseCase: ArchiveLedgerUseCase,
    private val restoreLedgerUseCase: RestoreLedgerUseCase,
    private val deleteLedgerUseCase: DeleteLedgerUseCase,
    private val reorderLedgersUseCase: ReorderLedgersUseCase,
) : ViewModel() {

    val uiState: StateFlow<LedgerUiState> = combine(
        ledgerRepository.observeAll(),
        ledgerRepository.observeCurrent(),
        ledgerDao.observeUsages(),
    ) { ledgers, current, usages ->
        val usageById = usages.associateBy { it.ledgerId }
        val rows = LedgerRules.displaySorted(ledgers).map { ledger ->
            val usage = usageById[ledger.id]
            LedgerRow(
                ledger = ledger,
                txnCount = usage?.txnCount ?: 0,
                accountCount = usage?.accountCount ?: 0,
                budgetCount = usage?.budgetCount ?: 0,
                ruleCount = usage?.ruleCount ?: 0,
                receiptCount = usage?.receiptCount ?: 0,
                isCurrent = current?.id == ledger.id,
            )
        }
        LedgerUiState(loading = false, rows = rows)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LedgerUiState())

    private val _events = MutableSharedFlow<LedgerEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    /** 新建（成功后自动切换为当前账本）/ 编辑账本。 */
    fun saveLedger(ledgerId: Long?, rawName: String, icon: String) {
        viewModelScope.launch {
            when (val result = saveLedgerUseCase(ledgerId, rawName, icon)) {
                is SaveLedgerResult.Saved -> {
                    val name = LedgerRules.normalizeName(rawName)
                    if (result.created) {
                        val switched = selectLedgerUseCase(result.id)
                        _events.emit(LedgerEvent.Saved(name = name, created = true, switched = switched))
                    } else {
                        _events.emit(LedgerEvent.Saved(name = name, created = false, switched = false))
                    }
                }
                is SaveLedgerResult.Invalid -> _events.emit(LedgerEvent.SaveFailed(result.error.messageRes()))
            }
        }
    }

    /** 点击未归档账本切换为当前账本。 */
    fun selectLedger(row: LedgerRow) {
        viewModelScope.launch {
            if (selectLedgerUseCase(row.ledger.id)) {
                _events.emit(LedgerEvent.Switched(row.ledger.name))
            } else {
                _events.emit(LedgerEvent.Error(R.string.ledger_err_not_active))
            }
        }
    }

    fun archiveLedger(row: LedgerRow) {
        viewModelScope.launch {
            when (val result = archiveLedgerUseCase(row.ledger.id)) {
                is ArchiveLedgerResult.Archived -> _events.emit(
                    LedgerEvent.Archived(result.name, result.switchedTo),
                )
                is ArchiveLedgerResult.Failed -> _events.emit(
                    LedgerEvent.ArchiveFailed(result.error.messageRes()),
                )
            }
        }
    }

    fun restoreLedger(row: LedgerRow) {
        viewModelScope.launch {
            when (val result = restoreLedgerUseCase(row.ledger.id)) {
                is RestoreLedgerResult.Restored -> _events.emit(LedgerEvent.Restored(result.name))
                is RestoreLedgerResult.Failed -> _events.emit(LedgerEvent.Error(result.error.messageRes()))
            }
        }
    }

    fun deleteLedger(row: LedgerRow) {
        viewModelScope.launch {
            when (val result = deleteLedgerUseCase(row.ledger.id)) {
                is DeleteLedgerResult.Deleted -> _events.emit(LedgerEvent.Deleted(result.name))
                is DeleteLedgerResult.Invalid -> _events.emit(
                    LedgerEvent.DeleteFailed(result.error.messageRes()),
                )
            }
        }
    }

    /** 拖拽排序结束后持久化未归档账本的新顺序。 */
    fun reorderLedgers(orderedIds: List<Long>) {
        viewModelScope.launch {
            reorderLedgersUseCase(orderedIds)
        }
    }

    private fun SaveLedgerResult.Error.messageRes(): Int = when (this) {
        SaveLedgerResult.Error.EMPTY_NAME -> R.string.ledger_err_empty
        SaveLedgerResult.Error.NAME_TOO_LONG -> R.string.ledger_err_long
        SaveLedgerResult.Error.DUPLICATE_NAME -> R.string.ledger_err_dup
        SaveLedgerResult.Error.NOT_FOUND -> R.string.ledger_err_not_found
        SaveLedgerResult.Error.FAILED -> R.string.ledger_err_failed
    }

    private fun ArchiveLedgerResult.Error.messageRes(): Int = when (this) {
        ArchiveLedgerResult.Error.NOT_FOUND -> R.string.ledger_err_not_found
        ArchiveLedgerResult.Error.ALREADY_ARCHIVED -> R.string.ledger_err_failed
        ArchiveLedgerResult.Error.LAST_ACTIVE -> R.string.ledger_err_last_active
        ArchiveLedgerResult.Error.FAILED -> R.string.ledger_err_failed
    }

    private fun DeleteLedgerResult.Error.messageRes(): Int = when (this) {
        DeleteLedgerResult.Error.NOT_FOUND -> R.string.ledger_err_not_found
        DeleteLedgerResult.Error.NOT_ARCHIVED -> R.string.ledger_err_not_archived
        DeleteLedgerResult.Error.FAILED -> R.string.ledger_err_failed
    }

    private fun RestoreLedgerResult.Error.messageRes(): Int = when (this) {
        RestoreLedgerResult.Error.NOT_FOUND -> R.string.ledger_err_not_found
        RestoreLedgerResult.Error.NOT_ARCHIVED -> R.string.ledger_err_failed
        RestoreLedgerResult.Error.DUPLICATE_NAME -> R.string.ledger_err_restore_dup
        RestoreLedgerResult.Error.FAILED -> R.string.ledger_err_failed
    }
}
