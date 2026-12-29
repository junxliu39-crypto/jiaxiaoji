package com.iwip.qingci.data.repository

import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.db.entity.TxnEntity
import javax.inject.Inject
import javax.inject.Singleton

/** 流水仓库：写入、软删除（回收站）与撤销恢复。 */
@Singleton
class TxnRepository @Inject constructor(
    private val txnDao: TxnDao,
) {
    suspend fun insert(txn: TxnEntity): Long = txnDao.insert(txn)

    suspend fun getById(id: Long): TxnEntity? = txnDao.getById(id)

    /** 整行更新（编辑保存）；返回是否命中。 */
    suspend fun update(txn: TxnEntity): Boolean = txnDao.update(txn) > 0

    /** 软删除；返回是否命中未删除的流水。 */
    suspend fun softDelete(id: Long, now: Long = System.currentTimeMillis()): Boolean =
        txnDao.softDelete(id, now) > 0

    /** 撤销软删除（Snackbar 撤销 / 回收站恢复）。 */
    suspend fun restore(id: Long, now: Long = System.currentTimeMillis()): Boolean =
        txnDao.restore(id, now) > 0
}
