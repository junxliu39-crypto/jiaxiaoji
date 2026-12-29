package com.iwip.qingci.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BillGrouperTest {

    private fun item(
        id: Long,
        type: TxnType,
        amount: Long,
        day: Long,
        time: Int? = null,
        note: String = "",
    ) = BillItem(
        id = id,
        type = type,
        amount = amount,
        categoryName = if (type == TxnType.TRANSFER) null else "餐饮",
        categoryIcon = if (type == TxnType.TRANSFER) null else "food",
        categoryColor = if (type == TxnType.TRANSFER) null else "#2E7D6B",
        accountName = "现金",
        toAccountName = if (type == TxnType.TRANSFER) "储蓄卡" else null,
        occurredOn = day,
        occurredTime = time,
        note = note,
    )

    @Test
    fun emptyList_returnsEmptyGroups() {
        assertTrue(BillGrouper.group(emptyList()).isEmpty())
    }

    @Test
    fun groupsByDayDescending_andWithinDayByTimeThenIdDescending() {
        val groups = BillGrouper.group(
            listOf(
                item(id = 1, type = TxnType.EXPENSE, amount = 100, day = 100L, time = null),
                item(id = 4, type = TxnType.EXPENSE, amount = 100, day = 99L, time = 600),
                item(id = 2, type = TxnType.EXPENSE, amount = 100, day = 100L, time = 720),
                item(id = 3, type = TxnType.EXPENSE, amount = 100, day = 100L, time = 720),
            ),
        )
        assertEquals(listOf(100L, 99L), groups.map { it.epochDay })
        // 同一天：有时间的在前（同为 720 时 id 大的在前），无时间的排最后
        assertEquals(listOf(3L, 2L, 1L), groups[0].items.map { it.id })
        assertEquals(listOf(4L), groups[1].items.map { it.id })
    }

    @Test
    fun daySums_expenseMinusRefund_incomeSeparate_transferIgnored() {
        val day = 100L
        val groups = BillGrouper.group(
            listOf(
                item(1, TxnType.EXPENSE, 3000, day),
                item(2, TxnType.EXPENSE, 500, day),
                item(3, TxnType.REFUND, 1200, day),
                item(4, TxnType.INCOME, 10_000, day),
                item(5, TxnType.TRANSFER, 50_000, day),
            ),
        )
        assertEquals(1, groups.size)
        val group = groups[0]
        assertEquals(2300L, group.expenseTotal) // 3000 + 500 - 1200
        assertEquals(10_000L, group.incomeTotal) // 退款不进收入
        assertEquals(5, group.items.size)
    }

    @Test
    fun refundExceedingExpense_dayTotalCanBeNegative() {
        val groups = BillGrouper.group(
            listOf(
                item(1, TxnType.EXPENSE, 500, 100L),
                item(2, TxnType.REFUND, 1200, 100L),
            ),
        )
        assertEquals(-700L, groups.single().expenseTotal)
        assertEquals(0L, groups.single().incomeTotal)
    }

    @Test
    fun transferOnlyDay_hasZeroSums() {
        val groups = BillGrouper.group(
            listOf(item(1, TxnType.TRANSFER, 50_000, 100L)),
        )
        assertEquals(0L, groups.single().expenseTotal)
        assertEquals(0L, groups.single().incomeTotal)
    }
}
