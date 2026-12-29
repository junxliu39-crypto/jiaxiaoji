package com.iwip.qingci

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.Closeable
import java.io.File
import java.util.UUID

/**
 * 设备测试用临时设置环境：独立 DataStore 文件 + SettingsRepository + CurrentLedgerRepository。
 * 测试结束调用 [close] 取消作用域并删除临时文件。
 */
class TestSettingsEnv(context: Context, ledgerDao: LedgerDao) : Closeable {
    private val file = File(context.cacheDir, "test-settings-${UUID.randomUUID()}.preferences_pb")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settingsRepository: SettingsRepository = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = scope) { file },
    )
    val ledgerRepository: CurrentLedgerRepository = CurrentLedgerRepository(ledgerDao, settingsRepository)

    override fun close() {
        scope.cancel()
        file.delete()
    }
}
