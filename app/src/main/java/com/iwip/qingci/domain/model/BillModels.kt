package com.iwip.qingci.domain.model

/** 明细列表单条（由月流水投影映射，仅保留展示所需字段）。 */
data class BillItem(
    val id: Long,
    val type: TxnType,
    /** 分，恒为正 */
    val amount: Long,
    val categoryName: String?,
    val categoryIcon: String?,
    val categoryColor: String?,
    val accountName: String?,
    val toAccountName: String?,
    val occurredOn: Long,
    /** 当天第几分钟（0..1439），可空；同日内有时间的排前 */
    val occurredTime: Int?,
    val note: String,
)

/**
 * 按业务日（occurred_on）分组的小计：
 * - [expenseTotal] = 支出 − 退款（退款冲减支出，可能为负，原样展示，方案 6.7）；
 * - [incomeTotal] 只累加收入，退款不进收入；
 * - 转账不计入当日小计。
 */
data class BillDayGroup(
    val epochDay: Long,
    val expenseTotal: Long,
    val incomeTotal: Long,
    val items: List<BillItem>,
)

/** 明细分组纯逻辑（方案 6.2：单月整体加载后按 occurred_on 分组渲染，可 JVM 单测）。 */
object BillGrouper {
    fun group(items: List<BillItem>): List<BillDayGroup> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedWith(
            compareByDescending<BillItem> { it.occurredOn }
                .thenByDescending { it.occurredTime ?: -1 }
                .thenByDescending { it.id },
        )
        val groups = ArrayList<BillDayGroup>()
        var day = Long.MIN_VALUE
        var expense = 0L
        var income = 0L
        var bucket = ArrayList<BillItem>()

        fun flush() {
            if (bucket.isNotEmpty()) {
                groups += BillDayGroup(epochDay = day, expenseTotal = expense, incomeTotal = income, items = bucket)
            }
            bucket = ArrayList()
            expense = 0L
            income = 0L
        }

        for (item in sorted) {
            if (item.occurredOn != day) {
                flush()
                day = item.occurredOn
            }
            bucket += item
            when (item.type) {
                TxnType.EXPENSE -> expense += item.amount
                TxnType.REFUND -> expense -= item.amount
                TxnType.INCOME -> income += item.amount
                TxnType.TRANSFER -> Unit
            }
        }
        flush()
        return groups
    }
}
