package com.iwip.qingci.data.db

import android.content.Context
import com.iwip.qingci.data.receipt.ReceiptPaths
import com.iwip.qingci.domain.model.AboutRules
import com.iwip.qingci.domain.model.DbSizeReport
import com.iwip.qingci.domain.model.IntegrityOutcome
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * 数据库诊断实现（方案 6.16 / 9.3，关于页连点版本号 7 次解锁）：
 * - 完整性检查：`PRAGMA integrity_check`（只读，返回 `ok` 或 SQLite 错误描述）；
 * - 重建索引：`REINDEX`（无损维护操作，不修改账目内容）；
 * - 体积统计：主库 + 侧车 + 重加密临时库 + 收据目录，以及流水总行数（含回收站）。
 *
 * 通过 [Provider] 懒取 [AppDatabase]，避免在数据库不可恢复（加密库密钥丢失）时因构造注入崩溃；
 * 所有结果只在本机展示，不导出、不进备份、不含账目明细。
 */
@Singleton
class DatabaseDiagnostics @Inject constructor(
    private val dbProvider: Provider<AppDatabase>,
    @ApplicationContext private val context: Context,
) {
    suspend fun integrityCheck(): IntegrityOutcome = withContext(Dispatchers.IO) {
        runCatching {
            val readable = dbProvider.get().openHelper.readableDatabase
            val cursor = readable.query("PRAGMA integrity_check")
            cursor.use {
                if (!it.moveToFirst()) {
                    IntegrityOutcome.Failed("数据库未返回检查结果")
                } else {
                    val first = it.getString(0)
                    when {
                        AboutRules.isIntegrityOk(first) -> IntegrityOutcome.Ok
                        else -> IntegrityOutcome.Problem(first)
                    }
                }
            }
        }.getOrElse { error ->
            IntegrityOutcome.Failed(error.message ?: "检查执行失败")
        }
    }

    suspend fun reindex(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            dbProvider.get().openHelper.writableDatabase.execSQL("REINDEX")
        }.isSuccess
    }

    suspend fun sizeReport(): DbSizeReport = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath(AppDatabase.NAME)
        val sidecars = DatabaseFiles.sidecarFiles(dbFile)
        val temp = DatabaseFiles.tempFile(dbFile)
        val receiptsDir = File(context.filesDir, ReceiptPaths.DIR)
        val receiptList = runCatching {
            receiptsDir.walkTopDown().filter { it.isFile }.toList()
        }.getOrDefault(emptyList())
        val txnCount = runCatching { dbProvider.get().txnDao().count() }.getOrDefault(0)
        DbSizeReport(
            dbBytes = dbFile.length(),
            sidecarBytes = sidecars.sumOf { it.length() },
            tempBytes = temp.length(),
            receiptsBytes = receiptList.sumOf { it.length() },
            receiptFiles = receiptList.size,
            txnCount = txnCount,
        )
    }
}
