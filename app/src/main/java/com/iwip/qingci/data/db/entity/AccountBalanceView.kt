package com.iwip.qingci.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.DatabaseView

/**
 * 账户当前余额视图（方案 5.4）：余额 = 期初余额 + 未删除流水聚合。
 * - income 加账户、expense 减账户、refund 加回账户；
 * - transfer 对转出账户为减、对转入账户为加；
 * - 软删除流水（deleted_at 非空）不参与计算。
 * 由 Room 在 createAllTables 阶段创建（@DatabaseView），DAO 直接对其做查询与聚合。
 */
@DatabaseView(
    value = """
        SELECT a.id AS account_id,
               a.initial_balance + COALESCE((
                 SELECT SUM(CASE
                   WHEN t.type = 'income'   THEN  t.amount
                   WHEN t.type = 'expense'  THEN -t.amount
                   WHEN t.type = 'refund'   THEN  t.amount
                   WHEN t.type = 'transfer' AND t.to_account_id = a.id THEN  t.amount
                   WHEN t.type = 'transfer' AND t.account_id    = a.id THEN -t.amount
                 END)
                 FROM txn t
                 WHERE t.deleted_at IS NULL
                   AND (t.account_id = a.id OR t.to_account_id = a.id)
               ), 0) AS balance
        FROM account a
    """,
    viewName = AccountBalanceView.VIEW_NAME,
)
data class AccountBalanceView(
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    val balance: Long,
) {
    companion object {
        const val VIEW_NAME = "v_account_balance"
    }
}
