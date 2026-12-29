package com.iwip.qingci.domain.model

import com.iwip.qingci.data.db.entity.LedgerEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 账本纯规则单测（M3 账本管理）：
 * 名称校验（归一化 / 长度 / 码点）、未归档重名与已归档不参与、当前账本解析与回退、
 * 展示排序与排序归一化（未归档在前、已归档顺延）。
 */
class LedgerRulesTest {

    private fun ledger(
        id: Long,
        name: String,
        sort: Int = 0,
        archived: Boolean = false,
    ) = LedgerEntity(
        id = id,
        name = name,
        sortOrder = sort,
        archived = archived,
        createdAt = 1L,
    )

    @Test
    fun validateName_enforcesNormalizationAndCodePointLength() {
        assertEquals(LedgerRules.NameError.EMPTY, LedgerRules.validateName(""))
        assertEquals(LedgerRules.NameError.EMPTY, LedgerRules.validateName("   "))
        assertEquals(LedgerRules.NameError.EMPTY, LedgerRules.validateName("\u3000"))
        assertNull(LedgerRules.validateName(" 旅行账本 "))
        assertEquals("旅行账本", LedgerRules.normalizeName(" 旅行账本 "))
        assertNull(LedgerRules.validateName("一二三四五六七八九十"))
        assertEquals(
            LedgerRules.NameError.TOO_LONG,
            LedgerRules.validateName("一二三四五六七八九十壹"),
        )
        // 长度按码点计算：10 个 emoji（UTF-16 占 20 个 char）仍合法
        assertNull(LedgerRules.validateName("\uD83D\uDE00".repeat(10)))
        assertEquals(
            LedgerRules.NameError.TOO_LONG,
            LedgerRules.validateName("\uD83D\uDE00".repeat(11)),
        )
    }

    @Test
    fun duplicateName_checksActiveOnlyWithNormalizationAndExclusion() {
        val ledgers = listOf(
            ledger(1, "日常账本"),
            ledger(2, "旅行账本", archived = true),
            ledger(3, "Trip"),
        )
        assertTrue(LedgerRules.isDuplicateName(" 日常账本 ", ledgers))
        assertTrue(LedgerRules.isDuplicateName(" TRIP ", ledgers))
        assertFalse(LedgerRules.isDuplicateName("旅行账本", ledgers))
        assertFalse(LedgerRules.isDuplicateName("日常账本", ledgers, excludeId = 1L))
        assertFalse(LedgerRules.isDuplicateName("   ", ledgers))
        assertFalse(LedgerRules.isDuplicateName("新账本", ledgers))
    }

    @Test
    fun resolveCurrent_prefersActiveSelectionAndFallsBackToFirstActive() {
        val a = ledger(1, "A", sort = 1)
        val b = ledger(2, "B", sort = 0)
        val archived = ledger(3, "C", sort = 2, archived = true)
        val all = listOf(a, b, archived)

        assertEquals(1L, LedgerRules.resolveCurrent(all, 1L)?.id)
        // 选中的已归档 / 不存在 / 未选择 → 回退到 sort_order 最前的未归档账本
        assertEquals(2L, LedgerRules.resolveCurrent(all, 3L)?.id)
        assertEquals(2L, LedgerRules.resolveCurrent(all, 99L)?.id)
        assertEquals(2L, LedgerRules.resolveCurrent(all, null)?.id)
        // 全部归档或库空 → null
        assertNull(LedgerRules.resolveCurrent(listOf(archived), null))
        assertNull(LedgerRules.resolveCurrent(emptyList(), 1L))
    }

    @Test
    fun displaySorted_putsActiveBeforeArchived() {
        val archived = ledger(1, "旧账本", sort = 0, archived = true)
        val second = ledger(2, "第二", sort = 1)
        val first = ledger(3, "第一", sort = 0)
        val sorted = LedgerRules.displaySorted(listOf(archived, second, first))
        assertEquals(listOf(3L, 2L, 1L), sorted.map { it.id })
        assertEquals(listOf(3L, 2L), LedgerRules.activeSorted(listOf(archived, second, first)).map { it.id })
    }

    @Test
    fun normalizedOrder_reordersActiveAndKeepsArchivedAfter() {
        val a = ledger(1, "A", sort = 0)
        val b = ledger(2, "B", sort = 1)
        val archivedX = ledger(3, "X", sort = 1, archived = true)
        val archivedY = ledger(4, "Y", sort = 0, archived = true)
        val all = listOf(a, b, archivedX, archivedY)

        // 未归档按现有 sort_order，已归档按 sort_order / id 顺延
        assertEquals(listOf(1L, 2L, 4L, 3L), LedgerRules.normalizedOrder(all))
        // 拖拽后的未归档顺序生效，已归档保持在未归档之后
        assertEquals(listOf(2L, 1L, 4L, 3L), LedgerRules.normalizedOrder(all, activeOrder = listOf(2L, 1L)))
        // 传入集合与当前未归档集合不一致（含已归档 / 遗漏 / 多出）→ 退化为现有顺序
        assertEquals(listOf(1L, 2L, 4L, 3L), LedgerRules.normalizedOrder(all, activeOrder = listOf(2L, 3L)))
        assertEquals(listOf(1L, 2L, 4L, 3L), LedgerRules.normalizedOrder(all, activeOrder = listOf(2L)))
        assertEquals(listOf(1L, 2L, 4L, 3L), LedgerRules.normalizedOrder(all, activeOrder = listOf(2L, 1L, 4L)))
    }
}
