package com.iwip.qingci.domain.model

import com.iwip.qingci.core.util.NameNormalizer
import com.iwip.qingci.data.db.entity.LedgerEntity

/**
 * 账本纯规则（方案 3.3 / 6.6 / 5.5），无 Android 依赖便于 JVM 单测：
 * - 名称归一化（去首尾空白 + 全半角归一 + 小写）后 ≤ [MAX_NAME_LENGTH] 字；
 * - 未归档账本不可重名，已归档账本不参与重名校验，编辑时排除自身；
 * - 当前账本解析：选中且未归档 → 用它；否则回退到排序最前的未归档账本（sort_order、id 升序）；
 *   无未归档账本（全部归档或库空）返回 null；
 * - 排序归一化：未归档在前（按给定顺序 / 现有顺序）0..n-1，已归档顺延其后并保持相对顺序。
 */
object LedgerRules {
    const val MAX_NAME_LENGTH = 10
    const val DEFAULT_ICON = "book"

    enum class NameError { EMPTY, TOO_LONG, DUPLICATE }

    fun normalizeName(rawName: String): String = NameNormalizer.normalize(rawName)

    /** 名称本身是否合法（非空、长度）；重名需要结合现有账本列表另行判断。 */
    fun validateName(rawName: String): NameError? {
        val normalized = normalizeName(rawName)
        if (normalized.isEmpty()) return NameError.EMPTY
        if (normalized.codePointCount(0, normalized.length) > MAX_NAME_LENGTH) return NameError.TOO_LONG
        return null
    }

    fun isDuplicateName(
        rawName: String,
        existing: List<LedgerEntity>,
        excludeId: Long? = null,
    ): Boolean {
        val normalized = normalizeName(rawName)
        if (normalized.isEmpty()) return false
        return existing.any { ledger ->
            !ledger.archived &&
                ledger.id != excludeId &&
                normalizeName(ledger.name) == normalized
        }
    }

    /** 未归档账本（按 sort_order、id 升序）。 */
    fun activeSorted(ledgers: List<LedgerEntity>): List<LedgerEntity> =
        ledgers.filter { !it.archived }
            .sortedWith(compareBy({ it.sortOrder }, { it.id }))

    /** 全部账本分组排序：未归档在前，已归档在后，各自按 sort_order、id 升序。 */
    fun displaySorted(ledgers: List<LedgerEntity>): List<LedgerEntity> =
        ledgers.sortedWith(
            compareBy({ it.archived }, { it.sortOrder }, { it.id }),
        )

    fun resolveCurrent(ledgers: List<LedgerEntity>, selectedId: Long?): LedgerEntity? {
        val active = activeSorted(ledgers)
        return selectedId?.let { id -> active.firstOrNull { it.id == id } } ?: active.firstOrNull()
    }

    /**
     * 归一化后的账本顺序（id 列表）：未归档在前，已归档在后。
     * [activeOrder] 为拖拽后的未归档 id 顺序；为 null 时按现有 sort_order、id 排序。
     * 若 [activeOrder] 与当前未归档集合不一致（并发变更），退化为按现有顺序。
     */
    fun normalizedOrder(ledgers: List<LedgerEntity>, activeOrder: List<Long>? = null): List<Long> {
        val active = activeSorted(ledgers)
        val activeIds = if (activeOrder != null &&
            activeOrder.size == active.size &&
            activeOrder.toSet() == active.map { it.id }.toSet()
        ) {
            activeOrder
        } else {
            active.map { it.id }
        }
        val archived = ledgers.filter { it.archived }
            .sortedWith(compareBy({ it.sortOrder }, { it.id }))
            .map { it.id }
        return activeIds + archived
    }
}
