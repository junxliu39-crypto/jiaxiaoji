package com.iwip.qingci.domain.usecase

import com.iwip.qingci.data.repository.TxnRepository
import javax.inject.Inject
import javax.inject.Singleton

/** 软删除一笔流水（进回收站）；返回是否成功命中。M3 回收站与 Snackbar 撤销共用。 */
@Singleton
class DeleteTxnUseCase @Inject constructor(
    private val txnRepository: TxnRepository,
) {
    suspend operator fun invoke(txnId: Long): Boolean = txnRepository.softDelete(txnId)
}
