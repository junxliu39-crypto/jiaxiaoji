package com.iwip.qingci.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.iwip.qingci.data.db.dao.AccountDao
import com.iwip.qingci.data.db.dao.BudgetDao
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.dao.LedgerDao
import com.iwip.qingci.data.db.dao.RecurringRuleDao
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.db.dao.VoiceAliasDao
import com.iwip.qingci.data.db.entity.AccountBalanceView
import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity

/**
 * 家小记 Room 数据库（v1，7 张表 + 1 个余额视图）。
 *
 * 余额视图 v_account_balance 由 [AccountBalanceView]（@DatabaseView）声明，Room 建库时自动创建。
 *
 * 部分唯一索引 / 表达式唯一索引无法用 @Index 表达。为了让 Room 的 schema 校验通过：
 * 1. 实体里先把这两个索引声明为普通唯一索引，Room 建表时会创建同名索引，生成的期望 TableInfo 也包含它们；
 * 2. [CALLBACK] 在 onCreate 末尾（同一事务内）先 DROP 再按真实定义重建：
 *    - idx_txn_recurring_active：`WHERE recurring_rule_id IS NOT NULL AND deleted_at IS NULL` 的部分唯一索引；
 *    - idx_budget_scope：`budget(ledger_id, IFNULL(category_id, 0), period)` 表达式唯一索引；
 * 3. Room 打开数据库时用 PRAGMA index_list / index_xinfo 读取实际索引：表达式列（cid < 0）被忽略，
 *    部分索引只读取普通列，因此读到的 (name, unique, columns) 与实体声明完全一致，校验通过。
 * 修改这两个索引时三处（实体声明、[CALLBACK]、未来的 Migration）必须同步。
 */
@Database(
    entities = [
        LedgerEntity::class,
        AccountEntity::class,
        CategoryEntity::class,
        TxnEntity::class,
        BudgetEntity::class,
        RecurringRuleEntity::class,
        VoiceAliasEntity::class,
    ],
    views = [AccountBalanceView::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ledgerDao(): LedgerDao
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun txnDao(): TxnDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringRuleDao(): RecurringRuleDao
    abstract fun voiceAliasDao(): VoiceAliasDao

    companion object {
        const val NAME = "qingci.db"

        const val INDEX_TXN_RECURRING_ACTIVE = "idx_txn_recurring_active"
        const val INDEX_BUDGET_SCOPE = "idx_budget_scope"
        const val VIEW_ACCOUNT_BALANCE = AccountBalanceView.VIEW_NAME

        const val SQL_CREATE_PARTIAL_INDEX_TXN_RECURRING_ACTIVE =
            "CREATE UNIQUE INDEX $INDEX_TXN_RECURRING_ACTIVE ON txn(recurring_rule_id, occurred_on) " +
                "WHERE recurring_rule_id IS NOT NULL AND deleted_at IS NULL"

        const val SQL_CREATE_EXPRESSION_INDEX_BUDGET_SCOPE =
            "CREATE UNIQUE INDEX $INDEX_BUDGET_SCOPE ON budget(ledger_id, IFNULL(category_id, 0), period)"

        /** 建库回调：把两个特殊索引替换为真实定义（视图由 Room 依据 @DatabaseView 创建）。 */
        val CALLBACK: RoomDatabase.Callback = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                db.execSQL("DROP INDEX IF EXISTS $INDEX_TXN_RECURRING_ACTIVE")
                db.execSQL(SQL_CREATE_PARTIAL_INDEX_TXN_RECURRING_ACTIVE)
                db.execSQL("DROP INDEX IF EXISTS $INDEX_BUDGET_SCOPE")
                db.execSQL(SQL_CREATE_EXPRESSION_INDEX_BUDGET_SCOPE)
            }
        }
    }
}
