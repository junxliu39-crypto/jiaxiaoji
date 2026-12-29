package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.receipt.ReceiptStore
import com.iwip.qingci.domain.model.RecycleBinPolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** 一次物理清理的摘要：实际删除的流水条数 + 成功删除的收据文件数。 */
data class PurgeSummary(
    val purged: Int = 0,
    val receiptsDeleted: Int = 0,
)

/** 回收站单条「彻底删除」的结果。 */
sealed interface PurgeOneResult {
    data class Deleted(val receiptsDeleted: Int) : PurgeOneResult
    data object NotFound : PurgeOneResult
    /** 流水存在但未在回收站（仍为正常流水），不允许走彻底删除。 */
    data object NotInTrash : PurgeOneResult
    data object Failed : PurgeOneResult
}

/**
 * 回收站物理删除（方案 6.10 / 5.5）：**30 天到期自动清理、回收站单条彻底删除、清空回收站共用同一套删除逻辑**
 * （[purgeRows]）：
 * 1. 在单个 `withTransaction` 内按批（≤ [BATCH_SIZE]，避免 SQLite 变量上限）确认仍在回收站的行，
 *    先把 `refund.refund_of_txn_id` 置空，再物理删除 `txn` 行（仅删 `deleted_at IS NOT NULL`，不与恢复竞争）；
 * 2. 事务提交后再删除这些行的收据文件（失败不回调，残留文件由启动孤儿收据清理兜底）；
 * 3. 全局 `Mutex` 串行，避免启动清理、每日任务与界面操作并发重复删除。
 */
@Singleton
class PurgeDeletedTxnsUseCase @Inject constructor(
    private val database: AppDatabase,
    private val receiptStore: ReceiptStore,
) {
    private val mutex = Mutex()

    /** 启动补记 / 每日维护 / 恢复备份后：物理删除 `deleted_at < now - 30 天` 的流水并删除收据文件。 */
    suspend fun purgeExpired(now: Long = System.currentTimeMillis()): PurgeSummary = mutex.withLock {
        val cutoff = RecycleBinPolicy.expiryCutoff(now)
        val rows = database.txnDao().getExpiredDeleted(cutoff)
        purgeRows(rows)
    }

    /** 回收站单条「彻底删除」。 */
    suspend fun purgeOne(txnId: Long): PurgeOneResult = mutex.withLock {
        val row = database.txnDao().getById(txnId) ?: return@withLock PurgeOneResult.NotFound
        if (row.deletedAt == null) return@withLock PurgeOneResult.NotInTrash
        runCatching { purgeRows(listOf(row)) }.fold(
            onSuccess = { PurgeOneResult.Deleted(receiptsDeleted = it.receiptsDeleted) },
            onFailure = { PurgeOneResult.Failed },
        )
    }

    /** 回收站「清空」：彻底删除当前账本回收站内的全部流水（不影响其他账本的回收站与正常流水）。 */
    suspend fun purgeAllInTrash(ledgerId: Long): PurgeSummary = mutex.withLock {
        purgeRows(database.txnDao().getDeletedByLedger(ledgerId))
    }

    /** 唯一物理删除路径：过期清理 / 单条彻底删除 / 清空回收站共用。 */
    private suspend fun purgeRows(rows: List<TxnEntity>): PurgeSummary {
        if (rows.isEmpty()) return PurgeSummary()

        val (purged, receiptPaths) = database.withTransaction {
            var count = 0
            val paths = ArrayList<String>()
            rows.chunked(BATCH_SIZE).forEach { chunk ->
                val ids = chunk.map { it.id }
                val targets = database.txnDao().getInTrashByIds(ids)
                if (targets.isEmpty()) return@forEach
                val targetIds = targets.map { it.id }
                database.txnDao().clearRefundRefs(targetIds)
                count += database.txnDao().deleteInTrashByIds(targetIds)
                targets.forEach { row ->
                    row.receiptPath?.takeIf { it.isNotBlank() }?.let(paths::add)
                }
            }
            count to paths
        }

        var receiptsDeleted = 0
        receiptPaths.forEach { path ->
            if (runCatching { receiptStore.delete(path) }.getOrDefault(false)) receiptsDeleted++
        }
        return PurgeSummary(purged = purged, receiptsDeleted = receiptsDeleted)
    }

    private companion object {
        const val BATCH_SIZE = 500
    }
}
