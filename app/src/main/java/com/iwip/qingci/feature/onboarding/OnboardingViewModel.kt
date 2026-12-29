package com.iwip.qingci.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.SeedData
import com.iwip.qingci.data.prefs.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 引导三页：0 离线与隐私（不可跳过）→ 1 确认初始数据 → 2 可选设置。 */
data class OnboardingUiState(
    val page: Int = 0,
    /** 勾选的默认账户，对应 [SeedData.ACCOUNTS] 下标 */
    val selectedAccounts: Set<Int> = SeedData.ACCOUNTS.indices.toSet(),
    val backupReminder: Boolean = true,
    val submitting: Boolean = false,
    val failed: Boolean = false,
) {
    val canProceedFromAccounts: Boolean get() = selectedAccounts.isNotEmpty()
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val databaseSeeder: DatabaseSeeder,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    /** 种子写入与标记保存完成后触发一次，导航到明细首页。 */
    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val finished: SharedFlow<Unit> = _finished.asSharedFlow()

    fun next() {
        _uiState.update { state ->
            if (state.page >= LAST_PAGE) state else state.copy(page = state.page + 1, failed = false)
        }
    }

    fun back() {
        _uiState.update { state ->
            if (state.page <= 0) state else state.copy(page = state.page - 1, failed = false)
        }
    }

    fun toggleAccount(index: Int) {
        if (index !in SeedData.ACCOUNTS.indices) return
        _uiState.update { state ->
            val next = if (index in state.selectedAccounts) state.selectedAccounts - index else state.selectedAccounts + index
            state.copy(selectedAccounts = next)
        }
    }

    fun setBackupReminder(enabled: Boolean) {
        _uiState.update { it.copy(backupReminder = enabled) }
    }

    /**
     * 跳过第 2 / 3 页：未展示的页按默认值处理（账户全选、备份提醒默认开）；
     * 第 1 页（离线与隐私）不允许跳过。
     */
    fun skip() {
        val state = _uiState.value
        val accounts = when (state.page) {
            PAGE_ACCOUNTS -> SeedData.ACCOUNTS.indices.toSet()
            PAGE_OPTIONS -> state.selectedAccounts
            else -> return
        }
        val backupReminder = if (state.page == PAGE_OPTIONS) state.backupReminder else true
        complete(accounts, backupReminder)
    }

    /** 第 3 页点击「开始使用」。 */
    fun finish() {
        val state = _uiState.value
        if (state.page != PAGE_OPTIONS || !state.canProceedFromAccounts) return
        complete(state.selectedAccounts, state.backupReminder)
    }

    private fun complete(selectedAccounts: Set<Int>, backupReminder: Boolean) {
        if (_uiState.value.submitting) return
        _uiState.update { it.copy(submitting = true, failed = false) }
        viewModelScope.launch {
            val result = runCatching {
                databaseSeeder.completeOnboarding(selectedAccounts)
                settingsRepository.setBackupReminder(backupReminder)
                settingsRepository.setOnboardingDone(true)
            }
            if (result.isSuccess) {
                _finished.emit(Unit)
            } else {
                _uiState.update { it.copy(submitting = false, failed = true) }
            }
        }
    }

    companion object {
        const val PAGE_PRIVACY = 0
        const val PAGE_ACCOUNTS = 1
        const val PAGE_OPTIONS = 2
        const val LAST_PAGE = PAGE_OPTIONS
    }
}
