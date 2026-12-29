package com.iwip.qingci.feature.recycle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.dao.DeletedTxnRow
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.notify.BudgetAlertNotifier
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.usecase.PurgeDeletedTxnsUseCase
import com.iwip.qingci.domain.usecase.PurgeOneResult
import com.iwip.qingci.domain.usecase.RestoreTxnResult
import com.iwip.qingci.domain.usecase.RestoreTxnUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** 回收站列表项（当前账本的软删除流水 + 展示字段；[deletedOn] 为删除时刻所在业务日）。 */
data class RecycleBinRow(
    val id: Long,
    val type: TxnType,
    val amount: Long,
    val categoryName: String?,
    val categoryIcon: String?,
    val categoryColor: String?,
    val accountName: String?,
    val toAccountName: String?,
    val occurredOn: Long,
    val note: String,
    val deletedAt: Long,
    val deletedOn: Long,
)

/** 回收站页状态：加载态 / 当前账本 / 今天（日期标签基准）/ 按删除时间倒序的列表。 */
data class RecycleBinUiState(
    val loading: Boolean = true,
    val ledgerId: Long? = null,
    val today: Long = DateUtil.today(),
    val rows: List<RecycleBinRow> = emptyList(),
)

/** 回收站一次性事件（Snackbar 提示）。 */
sealed interface RecycleBinEvent {
    data object Restored : RecycleBinEvent
    data object RestoreConflict : RecycleBinEvent
    data object RestoreFailed : RecycleBinEvent
    data class Purged(val count: Int) : RecycleBinEvent
    data object PurgeFailed : RecycleBinEvent
}

/**
 * 回收站（方案 6.10）：仅展示当前账本的软删除流水，按删除时间倒序；
 * 恢复走 [RestoreTxnUseCase]（周期同日冲突返回 [RestoreTxnResult.RecurringConflict]），
 * 彻底删除与清空回收站走 [PurgeDeletedTxnsUseCase]（与 30 天到期清理共用同一套删除逻辑）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecycleBinViewModel @Inject constructor(
    ledgerRepository: CurrentLedgerRepository,
    txnDao: TxnDao,
    private val restoreTxnUseCase: RestoreTxnUseCase,
    private val purgeDeletedTxnsUseCase: PurgeDeletedTxnsUseCase,
    private val budgetAlertNotifier: BudgetAlertNotifier,
) : ViewModel() {

    private val _events = MutableSharedFlow<RecycleBinEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<RecycleBinEvent> = _events.asSharedFlow()

    val uiState: StateFlow<RecycleBinUiState> = ledgerRepository.observeCurrent()
        .flatMapLatest { ledger ->
            if (ledger == null) {
                flowOf(RecycleBinUiState(loading = false, today = DateUtil.today()))
            } else {
                txnDao.observeDeleted(ledger.id).map { rows ->
                    RecycleBinUiState(
                        loading = false,
                        ledgerId = ledger.id,
                        today = DateUtil.today(),
                        rows = rows.map { it.toRow() },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecycleBinUiState())

    /** 恢复一条流水回明细；周期流水同日已有未删除流水时提示冲突。 */
    fun restore(row: RecycleBinRow) {
        viewModelScope.launch {
            val result = runCatching { restoreTxnUseCase(row.id) }.getOrNull()
            if (result == RestoreTxnResult.Restored) budgetAlertNotifier.checkAfterTxnSaved()
            _events.emit(
                when (result) {
                    RestoreTxnResult.Restored -> RecycleBinEvent.Restored
                    RestoreTxnResult.RecurringConflict -> RecycleBinEvent.RestoreConflict
                    else -> RecycleBinEvent.RestoreFailed
                },
            )
        }
    }

    /** 彻底删除回收站中的单条流水（物理删除 + 删除收据文件 + 解除退款引用）。 */
    fun purge(row: RecycleBinRow) {
        viewModelScope.launch {
            val result = runCatching { purgeDeletedTxnsUseCase.purgeOne(row.id) }.getOrNull()
            _events.emit(
                when (result) {
                    is PurgeOneResult.Deleted -> RecycleBinEvent.Purged(1)
                    else -> RecycleBinEvent.PurgeFailed
                },
            )
        }
    }

    /** 清空当前账本回收站（仅回收站中的流水，正常流水不受影响）。 */
    fun emptyAll() {
        viewModelScope.launch {
            val ledgerId = uiState.value.ledgerId
            if (ledgerId == null) {
                _events.emit(RecycleBinEvent.PurgeFailed)
                return@launch
            }
            val summary = runCatching { purgeDeletedTxnsUseCase.purgeAllInTrash(ledgerId) }.getOrNull()
            _events.emit(
                if (summary != null) RecycleBinEvent.Purged(summary.purged) else RecycleBinEvent.PurgeFailed,
            )
        }
    }

    private fun DeletedTxnRow.toRow(): RecycleBinRow = RecycleBinRow(
        id = id,
        type = type,
        amount = amount,
        categoryName = categoryName,
        categoryIcon = categoryIcon,
        categoryColor = categoryColor,
        accountName = accountName,
        toAccountName = toAccountName,
        occurredOn = occurredOn,
        note = note,
        deletedAt = deletedAt,
        deletedOn = Instant.ofEpochMilli(deletedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(),
    )
}
