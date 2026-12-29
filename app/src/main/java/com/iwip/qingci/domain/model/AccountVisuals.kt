package com.iwip.qingci.domain.model

/**
 * 账户类型对应的默认图标名（QingciIcons 的 symbol 名）与色值，用于新建账户与选择器展示。
 * 默认种子账户自带 icon / color，此处仅作为新建时的取值规则。
 */
object AccountVisuals {
    data class Visual(val icon: String, val color: String)

    fun of(type: AccountType): Visual = when (type) {
        AccountType.CASH -> Visual("cash", "#2E7D6B")
        AccountType.DEBIT -> Visual("card", "#5B7FD6")
        AccountType.WALLET -> Visual("wallet", "#3B82C4")
        AccountType.RECEIVABLE -> Visual("receipt", "#5FA8A0")
        AccountType.INVEST -> Visual("trending", "#4A9D8A")
        AccountType.CREDIT -> Visual("credit", "#D98C4A")
        AccountType.PAYABLE -> Visual("file", "#C96B8E")
    }
}
