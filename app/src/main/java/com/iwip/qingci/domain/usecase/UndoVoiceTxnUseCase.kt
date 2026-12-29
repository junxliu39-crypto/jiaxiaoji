package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.receipt.ReceiptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 语音确认后的「撤销」（方案 6.14.1 / 6.14.6）：
 * 与普通新增的软删除不同，语音确认刚写入的流水在 Snackbar 撤销时**直接物理删除**（不进回收站）：
 * 1. 事务内确认该行仍存在且未软删除，先解除退款流水对它的引用，再按 `id` 物理删除；
 * 2. 事务提交后删除其收据文件（语音流水通常无收据，若用户随后补图则有）；
 * 3. 新建的空分类**保留**，由分类管理的空分类清理统一处理（6.14.4 / 6.14.6）。
 */
@Singleton
class UndoVoiceTxnUseCase @Inject constructor(
    private val database: AppDatabase,
    private val receiptStore: ReceiptStore,
) {
    suspend operator fun invoke(txnId: Long): Boolean {
        var deleted = false
        var receiptPath: String? = null
        database.withTransaction {
            val row = database.txnDao().getById(txnId) ?: return@withTransaction
            if (row.deletedAt != null) return@withTransaction
            database.txnDao().clearRefundRefs(listOf(txnId))
            if (database.txnDao().deleteActiveById(txnId) > 0) {
                deleted = true
                receiptPath = row.receiptPath
            }
        }
        if (deleted) {
            receiptPath?.takeIf { it.isNotBlank() }?.let { path ->
                withContext(Dispatchers.IO) {
                    runCatching { receiptStore.delete(path) }
                }
            }
        }
        return deleted
    }
}
