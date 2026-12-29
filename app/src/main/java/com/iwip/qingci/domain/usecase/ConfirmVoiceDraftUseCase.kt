package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.repository.CurrentLedgerRepository
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.TxnType
import com.iwip.qingci.domain.model.VoiceCategoryTarget
import com.iwip.qingci.domain.model.VoiceDraft
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 确认语音草稿（方案 6.14.1 / 6.14.3 / 6.14.4）：
 * 1. 在**单个事务**内完成「新建分类（如需要）+ 写入流水」，任一步失败整体回滚：
 *    - 分类为 [VoiceCategoryTarget.Existing]：确认分类仍存在、未归档且类型与流水一致；
 *    - 分类为 [VoiceCategoryTarget.New]：按 [CreateCategoryUseCase] 规则建类（归一化比对、重名复用、排末尾、色板取色）；
 *    - 分类为空（只说了金额）：默认归入同类型的「其他」分类；
 *    - 转账不涉及分类。
 * 2. 流水写入复用 [AddTxnUseCase] 的纯校验、引用解析（当前账本 / 未归档账户）与退款校验；
 *    发生时间：业务日期为今天时记当前分钟，历史日期留空。
 * 3. 成功返回新建流水的 id、金额与最终分类信息（供确认卡片 / 明细页 Snackbar 使用）。
 */
@Singleton
class ConfirmVoiceDraftUseCase @Inject constructor(
    private val database: AppDatabase,
    private val ledgerRepository: CurrentLedgerRepository,
    private val createCategoryUseCase: CreateCategoryUseCase,
    private val addTxnUseCase: AddTxnUseCase,
) {
    sealed interface Result {
        data class Success(
            val txnId: Long,
            val amountCents: Long,
            /** 转账为空 */
            val categoryId: Long?,
            val categoryName: String?,
            /** 本次确认真正新建的分类名；复用已有分类 / 默认「其他」/ 转账为空 */
            val createdCategoryName: String? = null,
        ) : Result

        data class Invalid(val error: TxnValidationError) : Result

        /** 分类不可用：新建名非法 / 同名分类已归档 / 待选分类时「其他」分类缺失或被归档 */
        data class CategoryUnavailable(val name: String) : Result
    }

    suspend operator fun invoke(draft: VoiceDraft): Result {
        if (!draft.ready) return Result.Invalid(TxnValidationError.AMOUNT)
        val amount = draft.amountCents ?: return Result.Invalid(TxnValidationError.AMOUNT)

        return try {
            database.withTransaction {
                val ledgerId = ledgerRepository.currentId()
                    ?: throw Rollback(Result.Invalid(TxnValidationError.NO_LEDGER))
                if (ledgerId <= 0) throw Rollback(Result.Invalid(TxnValidationError.NO_LEDGER))

                val isTransfer = draft.type == TxnType.TRANSFER
                val expectedCategoryType = if (draft.type == TxnType.INCOME) {
                    CategoryType.INCOME
                } else {
                    CategoryType.EXPENSE
                }

                var categoryId: Long? = null
                var categoryName: String? = null
                var createdCategoryName: String? = null

                if (!isTransfer) {
                    when (val target = draft.category) {
                        is VoiceCategoryTarget.Existing -> {
                            val category = database.categoryDao().getById(target.id)
                            if (category == null || category.archived || category.type != expectedCategoryType) {
                                throw Rollback(Result.CategoryUnavailable(target.name))
                            }
                            categoryId = category.id
                            categoryName = category.name
                        }

                        is VoiceCategoryTarget.New -> {
                            when (val created = createCategoryUseCase(expectedCategoryType, target.name)) {
                                is CreateCategoryResult.Created -> {
                                    categoryId = created.category.id
                                    categoryName = created.category.name
                                    createdCategoryName = created.category.name
                                }

                                is CreateCategoryResult.Existing -> {
                                    // 归一化后命中已有未归档分类：直接复用，不算新建
                                    categoryId = created.category.id
                                    categoryName = created.category.name
                                }

                                is CreateCategoryResult.Invalid -> {
                                    throw Rollback(Result.CategoryUnavailable(target.name))
                                }
                            }
                        }

                        null -> {
                            val fallback = database.categoryDao().getByTypeAndName(
                                expectedCategoryType,
                                DEFAULT_CATEGORY_NAME,
                            )
                            if (fallback == null || fallback.archived) {
                                throw Rollback(Result.CategoryUnavailable(DEFAULT_CATEGORY_NAME))
                            }
                            categoryId = fallback.id
                            categoryName = fallback.name
                        }
                    }
                }

                val today = DateUtil.today()
                val nowMinute = DateUtil.minuteOfDayNow()
                val txnDraft = TxnDraft(
                    type = draft.type,
                    amountCents = amount,
                    categoryId = categoryId,
                    categoryType = if (isTransfer) null else expectedCategoryType,
                    accountId = draft.accountId,
                    toAccountId = if (isTransfer) draft.toAccountId else null,
                    occurredOn = draft.occurredOn,
                    note = draft.note,
                    today = today,
                    occurredTime = if (draft.occurredOn == today) nowMinute else null,
                    receiptPath = null,
                    currentMinuteOfDay = nowMinute,
                    refundOfTxnId = null,
                )
                when (val added = addTxnUseCase(txnDraft)) {
                    is AddTxnUseCase.Result.Success -> Result.Success(
                        txnId = added.txnId,
                        amountCents = amount,
                        categoryId = categoryId,
                        categoryName = categoryName,
                        createdCategoryName = createdCategoryName,
                    )

                    is AddTxnUseCase.Result.Invalid -> throw Rollback(Result.Invalid(added.error))
                }
            }
        } catch (signal: Rollback) {
            signal.result
        }
    }

    /** 事务内提前终止并回滚（Room 的 withTransaction 遇异常自动回滚）。 */
    private class Rollback(val result: Result) : RuntimeException(null, null, false, false)

    companion object {
        const val DEFAULT_CATEGORY_NAME = "其他"
    }
}
