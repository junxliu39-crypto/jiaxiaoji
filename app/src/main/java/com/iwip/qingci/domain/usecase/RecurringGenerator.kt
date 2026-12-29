package com.iwip.qingci.domain.usecase

import androidx.room.withTransaction
import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurringRules
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** 一次周期补记的结果摘要（全部规则合计）。 */
data class RecurringGenerationSummary(
    /** 本次新插入的流水笔数 */
    val generated: Int = 0,
    /** 因查重（含回收站）或唯一索引冲突而跳过的笔数 */
    val skipped: Int = 0,
    /** 参与补记检查的启用规则数 */
    val rulesProcessed: Int = 0,
    /** 因引用账户 / 分类已归档或缺失而自动停用的规则数 */
    val disabledRules: Int = 0,
) {
    companion object {
        val EMPTY = RecurringGenerationSummary()
    }
}

/**
 * 周期记账补记生成器（方案 6.9 / 8.2）：
 * - 全局 Mutex 串行 + 单个 withTransaction，任一步异常整体回滚，下次重跑从头幂等执行；
 * - 对每条 `enabled = 1` 且 `next_run_on <= 今天` 的规则，从 `next_run_on` 循环到今天（不超过 `end_on`）：
 *   1. 先查重（含已软删除的行）：同规则同日已有流水则跳过 —— 用户删掉的周期流水当天不再补回；
 *   2. 不存在则 `INSERT OR IGNORE`（部分唯一索引 `idx_txn_recurring_active` 兜底并发，忽略不算失败）；
 *   3. `d = nextAfter(rule, d)` 推进；
 *   4. 结束后写回 `next_run_on = d`、`last_generated_on = 本轮最后成功插入的日期`（无则不变）；
 * - 账本已归档：跳过且不推进（账本只读；恢复账本后从原 next_run_on 追平，属于预期行为）；
 * - 引用的账户 / 转入账户 / 分类缺失或已归档：自动停用该规则（`enabled = 0`），不生成流水。
 */
@Singleton
class RecurringGenerator @Inject constructor(
    private val database: AppDatabase,
) {
    private val mutex = Mutex()

    suspend fun generate(today: Long = DateUtil.today()): RecurringGenerationSummary = mutex.withLock {
        database.withTransaction {
            val ruleDao = database.recurringRuleDao()
            val txnDao = database.txnDao()
            val ledgerDao = database.ledgerDao()
            val accountDao = database.accountDao()
            val categoryDao = database.categoryDao()
            val now = System.currentTimeMillis()

            var generated = 0
            var skipped = 0
            var processed = 0
            var disabled = 0

            for (rule in ruleDao.getEnabled()) {
                if (rule.nextRunOn > today) continue

                // 归档账本只读：不补记、不推进 next_run_on，恢复账本后再追平
                val ledger = ledgerDao.getById(rule.ledgerId)
                if (ledger == null || ledger.archived) continue

                val account = accountDao.getById(rule.accountId)
                val accountOk = account != null && !account.archived && account.ledgerId == rule.ledgerId
                val toAccountOk = if (rule.type == TxnType.TRANSFER) {
                    val to = rule.toAccountId?.let { accountDao.getById(it) }
                    to != null && !to.archived && to.ledgerId == rule.ledgerId && to.id != rule.accountId
                } else {
                    true
                }
                val categoryOk = if (rule.type == TxnType.TRANSFER) {
                    true
                } else {
                    val category = rule.categoryId?.let { categoryDao.getById(it) }
                    val expected = if (rule.type == TxnType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                    category != null && !category.archived && category.type == expected
                }
                if (!accountOk || !toAccountOk || !categoryOk) {
                    // 规则引用的账户 / 分类已失效：自动停用（方案 6.9），留待用户处理后手动恢复
                    ruleDao.setEnabled(rule.id, false)
                    disabled++
                    continue
                }

                processed++
                val schedule = RecurringRules.scheduleOf(rule)
                var d = rule.nextRunOn
                var lastInserted: Long? = null
                var guard = 0
                while (d <= today && (rule.endOn == null || d <= rule.endOn) && guard < MAX_OCCURRENCES_PER_RUN) {
                    guard++
                    if (txnDao.existsForRecurring(rule.id, d)) {
                        skipped++
                    } else {
                        val rowId = txnDao.insertIgnore(
                            TxnEntity(
                                ledgerId = rule.ledgerId,
                                type = rule.type,
                                amount = rule.amount,
                                categoryId = if (rule.type == TxnType.TRANSFER) null else rule.categoryId,
                                accountId = rule.accountId,
                                toAccountId = if (rule.type == TxnType.TRANSFER) rule.toAccountId else null,
                                occurredOn = d,
                                occurredTime = null,
                                note = rule.note,
                                receiptPath = null,
                                recurringRuleId = rule.id,
                                refundOfTxnId = null,
                                createdAt = now,
                                updatedAt = now,
                                deletedAt = null,
                            ),
                        )
                        if (rowId > 0) {
                            generated++
                            lastInserted = d
                        } else {
                            // 唯一索引冲突（并发兜底）：被忽略不算失败、不计入插入
                            skipped++
                        }
                    }
                    val next = RecurringRules.nextAfter(schedule, d)
                    if (next <= d) break
                    d = next
                }
                val updated = rule.copy(
                    nextRunOn = d,
                    lastGeneratedOn = lastInserted ?: rule.lastGeneratedOn,
                )
                if (updated != rule) ruleDao.update(updated)
            }
            RecurringGenerationSummary(
                generated = generated,
                skipped = skipped,
                rulesProcessed = processed,
                disabledRules = disabled,
            )
        }
    }

    private companion object {
        /** 单条规则单次补记的上限，避免极端长跨度（如每日规则从 1970 年补起）长时间占用事务；剩余部分下次继续。 */
        const val MAX_OCCURRENCES_PER_RUN = 2000
    }
}
