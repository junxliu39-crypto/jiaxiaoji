package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.receipt.ReceiptCleanupResult
import com.iwip.qingci.data.receipt.ReceiptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 启动时清理孤儿收据（方案 5.5 / 15.11 「启动清理兜底」）：
 * - 数据库所有流水（含回收站中的软删除行）引用的 `receipt_path` 为保留集合；
 * - 删除 `filesDir/receipts/` 下不在保留集合中的文件（进程中断残留、恢复备份后旧图、放弃的新图等）；
 * - 清空 `cacheDir/receipts_tmp/` 中残留的相机临时文件。
 * 仅在启动引导阶段（尚无编辑会话）调用，避免误删正在编辑但尚未保存的新收据。
 */
@Singleton
class CleanupOrphanReceiptsUseCase @Inject constructor(
    private val database: AppDatabase,
    private val receiptStore: ReceiptStore,
) {
    suspend operator fun invoke(): ReceiptCleanupResult = withContext(Dispatchers.IO) {
        val referenced = database.txnDao().getAllReceiptPaths()
            .filter { it.isNotBlank() }
            .toSet()
        receiptStore.cleanOrphans(referenced)
    }
}
