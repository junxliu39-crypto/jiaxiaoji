package com.iwip.qingci.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.data.db.DatabaseSeeder
import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.security.DatabaseCrypto
import com.iwip.qingci.domain.model.AppSettings
import com.iwip.qingci.domain.model.DbCryptoMode
import com.iwip.qingci.domain.usecase.CleanupOrphanReceiptsUseCase
import com.iwip.qingci.domain.usecase.PurgeDeletedTxnsUseCase
import com.iwip.qingci.domain.usecase.RecurringGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Provider

/** 启动状态：加载中（读取 DataStore / 判断首次安装）→ 就绪（携带外观设置）。 */
sealed interface AppUiState {
    data object Loading : AppUiState
    data class Ready(val settings: AppSettings) : AppUiState
}

/**
 * 承担三件事：
 * 1. 数据库加密准备：先由 [DatabaseCrypto.ensurePrepared] 收尾待切换的加密状态并决定打开方式；
 *    数据库已加密但密钥不可用时跳过一切数据库访问（由 MainActivity 展示恢复页）；
 * 2. 启动判定（方案 6.15）：已有数据视为升级安装，不触发引导并补写引导完成标记；
 *    标记已完成但库为空（清空数据后保留标记）则按默认种子补齐；
 * 3. 启动维护（进入首页前执行一次，均幂等且失败不阻塞进首页）：
 *    周期补记（方案 6.9）→ 回收站过期清理（方案 6.10，软删除超过 30 天物理删除并删收据）
 *    → 孤儿收据清理（删除无引用的收据文件与相机临时文件）；
 *    并向 MainActivity 提供全局外观设置（皮肤 / 主题模式）。
 *
 * 数据库相关依赖全部用 [Provider] 懒取：构造 ViewModel（主线程）时不创建
 * [com.iwip.qingci.data.db.AppDatabase]，避免加密库不可用时在注入阶段抛异常导致无法展示恢复页。
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val databaseCrypto: DatabaseCrypto,
    private val settingsRepository: SettingsRepository,
    private val ledgerDao: Provider<LedgerDao>,
    private val databaseSeeder: Provider<DatabaseSeeder>,
    private val recurringGenerator: Provider<RecurringGenerator>,
    private val purgeDeletedTxnsUseCase: Provider<PurgeDeletedTxnsUseCase>,
    private val cleanupOrphanReceiptsUseCase: Provider<CleanupOrphanReceiptsUseCase>,
) : ViewModel() {

    val uiState: StateFlow<AppUiState> = flow {
        bootstrap()
        emitAll(settingsRepository.settings.map { AppUiState.Ready(it) })
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState.Loading)

    private suspend fun bootstrap() {
        val mode = runCatching { databaseCrypto.ensurePrepared() }.getOrNull() ?: return
        if (mode == DbCryptoMode.UNRECOVERABLE) return
        // 打开数据库：加密但密钥不可用时 provider 抛 DatabaseUnavailableException，这里吞掉，
        // 由 MainActivity 依据 DatabaseCrypto.mode 展示恢复页；其余异常也不阻塞进入首页
        runCatching { bootstrapData() }
    }

    private suspend fun bootstrapData() {
        // 外观默认值迁移（黛蓝 · 浅色）：首次启动改写旧默认，之后不再干预用户选择
        runCatching { settingsRepository.migrateAppearanceDefaultsIfNeeded() }
        val hasData = ledgerDao.get().count() > 0
        val settings = settingsRepository.settings.first()
        when {
            // 升级安装（M0 已写入种子数据）：直接视为已完成引导
            hasData && !settings.onboardingDone -> settingsRepository.setOnboardingDone(true)
            // 已完成引导但数据库为空（异常情况）：按默认种子补齐
            !hasData && settings.onboardingDone -> databaseSeeder.get().seedIfEmpty()
            // 全新安装：等待首次引导写入种子
            else -> Unit
        }
        // 启动维护（各项失败互不影响，下次启动或 WorkManager 重试；顺序：补记 → 过期清理 → 孤儿收据）
        runCatching { recurringGenerator.get().generate() }
        runCatching { purgeDeletedTxnsUseCase.get().purgeExpired() }
        runCatching { cleanupOrphanReceiptsUseCase.get().invoke() }
    }
}
