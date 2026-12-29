package com.iwip.qingci.feature.about

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.BuildConfig
import com.iwip.qingci.R
import com.iwip.qingci.data.db.DatabaseDiagnostics
import com.iwip.qingci.domain.model.AboutRules
import com.iwip.qingci.domain.model.DbSizeReport
import com.iwip.qingci.domain.model.IntegrityOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 关于页状态（方案 6.16 / 9.3）：连点版本号解锁诊断入口，诊断结果只留在内存中。 */
data class AboutUiState(
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val flavor: String = BuildConfig.FLAVOR,
    val isDebug: Boolean = BuildConfig.DEBUG,
    val diagnosticsUnlocked: Boolean = false,
    val busy: Boolean = false,
    val integrity: IntegrityOutcome? = null,
    val sizeReport: DbSizeReport? = null,
)

/** 关于页一次性提示（Snackbar）。 */
sealed interface AboutEvent {
    data class Message(@StringRes val messageRes: Int) : AboutEvent
}

@HiltViewModel
class AboutViewModel @Inject constructor(
    private val diagnostics: DatabaseDiagnostics,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AboutUiState())
    val uiState: StateFlow<AboutUiState> = _uiState

    private val _events = MutableSharedFlow<AboutEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    /** 当前连点计数与最近一次点击时间（仅内存，页面重建后重新计数）。 */
    private var tapCount = 0
    private var lastTapAtMillis = 0L

    /** 点击版本号：连点 [AboutRules.TAPS_TO_UNLOCK] 次后解锁诊断入口，解锁后保持可见。 */
    fun onVersionTap(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (_uiState.value.diagnosticsUnlocked) return true
        val (count, unlocked) = AboutRules.nextTap(tapCount, lastTapAtMillis, nowMillis)
        tapCount = count
        lastTapAtMillis = nowMillis
        if (unlocked) {
            _uiState.update { it.copy(diagnosticsUnlocked = true) }
        }
        return unlocked
    }

    /** `PRAGMA integrity_check`：只读检查，结果显示在诊断区并弹提示。 */
    fun checkIntegrity() {
        viewModelScope.launch {
            if (_uiState.value.busy) return@launch
            _uiState.update { it.copy(busy = true) }
            val outcome = diagnostics.integrityCheck()
            _uiState.update { it.copy(busy = false, integrity = outcome) }
            _events.emit(
                AboutEvent.Message(
                    when (outcome) {
                        IntegrityOutcome.Ok -> R.string.about_diag_integrity_ok
                        is IntegrityOutcome.Problem -> R.string.about_diag_integrity_problem
                        is IntegrityOutcome.Failed -> R.string.about_diag_failed
                    },
                ),
            )
        }
    }

    /** `REINDEX`：无损重建索引，不修改账目内容。 */
    fun reindex() {
        viewModelScope.launch {
            if (_uiState.value.busy) return@launch
            _uiState.update { it.copy(busy = true) }
            val ok = runCatching { diagnostics.reindex() }.getOrDefault(false)
            _uiState.update { it.copy(busy = false) }
            _events.emit(AboutEvent.Message(if (ok) R.string.about_diag_reindex_ok else R.string.about_diag_failed))
        }
    }

    /** 统计数据库与收据体积，以及流水行数（含回收站）。 */
    fun refreshSize() {
        viewModelScope.launch {
            if (_uiState.value.busy) return@launch
            _uiState.update { it.copy(busy = true) }
            val report = runCatching { diagnostics.sizeReport() }.getOrNull()
            _uiState.update { it.copy(busy = false, sizeReport = report) }
            _events.emit(
                AboutEvent.Message(
                    if (report != null) R.string.about_diag_size_ok else R.string.about_diag_failed,
                ),
            )
        }
    }
}
