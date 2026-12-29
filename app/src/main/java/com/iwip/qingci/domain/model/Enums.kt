package com.iwip.qingci.domain.model

import kotlinx.serialization.Serializable

/** 账户类型：前 5 类属资产组，后 2 类属负债组（余额天然为负）。 */
@Serializable
enum class AccountType(val key: String, val label: String) {
    CASH("cash", "现金"),
    DEBIT("debit", "储蓄卡"),
    WALLET("wallet", "电子钱包"),
    RECEIVABLE("receivable", "应收"),
    INVEST("invest", "投资"),
    CREDIT("credit", "信用卡"),
    PAYABLE("payable", "应付"),
    ;

    val isLiability: Boolean get() = this == CREDIT || this == PAYABLE

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String): AccountType =
            byKey[key] ?: error("未知账户类型：$key")
    }
}

@Serializable
enum class CategoryType(val key: String, val label: String) {
    EXPENSE("expense", "支出"),
    INCOME("income", "收入"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String): CategoryType =
            byKey[key] ?: error("未知分类类型：$key")
    }
}

/** 流水类型（txn.type）。退款不进收入，按分类冲减支出（方案 6.7 / P0-7）。 */
@Serializable
enum class TxnType(val key: String, val label: String) {
    EXPENSE("expense", "支出"),
    INCOME("income", "收入"),
    TRANSFER("transfer", "转账"),
    REFUND("refund", "退款"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String): TxnType =
            byKey[key] ?: error("未知流水类型：$key")
    }
}

@Serializable
enum class RecurrenceFreq(val key: String, val label: String) {
    DAILY("daily", "每天"),
    WEEKLY("weekly", "每周"),
    MONTHLY("monthly", "每月"),
    YEARLY("yearly", "每年"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String): RecurrenceFreq =
            byKey[key] ?: error("未知周期频率：$key")
    }
}
