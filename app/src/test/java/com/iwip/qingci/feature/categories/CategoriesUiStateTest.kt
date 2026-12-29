package com.iwip.qingci.feature.categories

import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.domain.model.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分类管理页状态派生规则：按分组拆分未归档 / 已归档 / 空分类，以及引用判定。 */
class CategoriesUiStateTest {

    private fun row(
        id: Long,
        type: CategoryType,
        archived: Boolean = false,
        txnCount: Int = 0,
        activeTxnCount: Int = txnCount,
        budgetCount: Int = 0,
        ruleCount: Int = 0,
        aliasCount: Int = 0,
    ) = CategoryRow(
        category = CategoryEntity(
            id = id,
            type = type,
            name = "分类$id",
            icon = "tag",
            sortOrder = 0,
            archived = archived,
        ),
        txnCount = txnCount,
        activeTxnCount = activeTxnCount,
        budgetCount = budgetCount,
        enabledBudgetCount = 0,
        ruleCount = ruleCount,
        aliasCount = aliasCount,
    )

    private val rows = listOf(
        row(1, CategoryType.EXPENSE, txnCount = 3),
        row(2, CategoryType.EXPENSE), // 空分类
        row(3, CategoryType.EXPENSE, archived = true),
        row(4, CategoryType.INCOME, txnCount = 1),
        row(5, CategoryType.INCOME, budgetCount = 1), // 被预算引用但无流水：不算空分类
    )

    private val expenseState = CategoriesUiState(loading = false, type = CategoryType.EXPENSE, allRows = rows)

    @Test
    fun splitsActiveArchivedAndEmpty_forCurrentType() {
        assertEquals(listOf(1L, 2L), expenseState.activeRows.map { it.category.id })
        assertEquals(listOf(3L), expenseState.archivedRows.map { it.category.id })
        assertEquals(listOf(2L), expenseState.emptyRows.map { it.category.id })
        assertEquals(listOf(1L, 2L, 3L), expenseState.currentRows.map { it.category.id })
    }

    @Test
    fun switchingType_showsOtherGroup() {
        val incomeState = expenseState.copy(type = CategoryType.INCOME)
        assertEquals(listOf(4L, 5L), incomeState.activeRows.map { it.category.id })
        assertTrue(incomeState.archivedRows.isEmpty())
        assertTrue(incomeState.emptyRows.isEmpty())
    }

    @Test
    fun isUsed_andCanDelete_coverAllReferenceKinds() {
        assertTrue(row(1, CategoryType.EXPENSE, txnCount = 1).isUsed)
        // 仅回收站中的软删除流水同样占用引用（物理外键仍引用分类）
        assertTrue(row(1, CategoryType.EXPENSE, txnCount = 1, activeTxnCount = 0).isUsed)
        assertTrue(row(1, CategoryType.EXPENSE, budgetCount = 1).isUsed)
        assertTrue(row(1, CategoryType.EXPENSE, ruleCount = 1).isUsed)
        assertTrue(row(1, CategoryType.EXPENSE, aliasCount = 1).isUsed)

        val unused = row(1, CategoryType.EXPENSE)
        assertFalse(unused.isUsed)
        assertTrue(unused.canDelete)
        assertFalse(row(1, CategoryType.EXPENSE, txnCount = 2).canDelete)
    }
}
