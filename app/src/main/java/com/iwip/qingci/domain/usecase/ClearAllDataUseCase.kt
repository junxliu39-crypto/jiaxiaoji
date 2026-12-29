package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.data.security.DatabaseCrypto
import com.iwip.qingci.domain.model.ClearAllDataResult
import com.iwip.qingci.domain.model.DbCryptoMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * 清空全部数据（方案 6.16 / 6.12 / 6.13）：
 * - **明文库**（[DbCryptoMode.PLAIN]）：保持原有路径——
 *   1. 单事务内按外键依赖逆序清空全部表（txn → budget → recurring_rule → voice_alias → account / category → ledger，
 *      满足外键 RESTRICT）；任一步失败整体回滚，数据保持不变；
 *   2. 删除私有目录下的收据图片（`filesDir/receipts/` 与相机临时目录）；
 *   3. 重置 DataStore（皮肤 / 主题 / 引导完成标记等全部回到初始值），清空后重新进入首次引导；
 *      引导完成时以默认种子重新建档；返回 [ClearAllDataResult.CLEARED]；
 * - **加密库 / 不可恢复**（[DbCryptoMode.ENCRYPTED] 或 [DbCryptoMode.UNRECOVERABLE]）：不打开数据库、不解密、不写明文，
 *   直接删除数据库文件（主库 + 侧车 + 重加密临时库）与收据图片并重置 DataStore，返回
 *   [ClearAllDataResult.CLEARED_NEED_RESTART]，由调用方退出进程（下次启动按全新安装进入引导）；
 * - 异常返回 [ClearAllDataResult.FAILED]（调用方提示重试）。
 *
 * 数据库用 [Provider] 懒取：加密库不可恢复时 Hilt 提供 [AppDatabase] 会抛异常，这里根本不去取。
 */
@Singleton
class ClearAllDataUseCase @Inject constructor(
    private val database: Provider<AppDatabase>,
    private val receiptStore: ReceiptStore,
    private val settingsRepository: SettingsRepository,
    private val databaseCrypto: DatabaseCrypto,
) {
    suspend operator fun invoke(): ClearAllDataResult = withContext(Dispatchers.IO) {
        try {
            if (databaseCrypto.ensurePrepared() != DbCryptoMode.PLAIN) {
                databaseCrypto.deleteAllDatabaseFiles()
                runCatching { receiptStore.clearAll() }
                runCatching { settingsRepository.resetAll() }
                ClearAllDataResult.CLEARED_NEED_RESTART
            } else {
                val db = database.get()
                db.withTransaction {
                    db.txnDao().deleteAll()
                    db.budgetDao().deleteAll()
                    db.recurringRuleDao().deleteAll()
                    db.voiceAliasDao().deleteAll()
                    db.accountDao().deleteAll()
                    db.categoryDao().deleteAll()
                    db.ledgerDao().deleteAll()
                }
                receiptStore.clearAll()
                settingsRepository.resetAll()
                ClearAllDataResult.CLEARED
            }
        } catch (_: Exception) {
            ClearAllDataResult.FAILED
        }
    }
}
