package com.iwip.qingci.data.db

import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.CategoryType

/**
 * 初始数据（方案 5.3）：首个账本「日常账本」、5 个默认账户、21 个默认分类（14 支出 + 7 收入）。
 * icon 为内置线性图标名（与原型 64 个自绘 ImageVector 同名），color 为 #RRGGBB。
 */
object SeedData {
    const val DEFAULT_LEDGER_NAME = "日常账本"

    /** 新建分类时按创建顺序循环取用的色板（与默认分类色系一致）。 */
    val CATEGORY_PALETTE: List<String> = listOf(
        "#2E7D6B", "#3B82C4", "#D98C4A", "#8A6FD1", "#C96B8E", "#4AA3A3",
        "#7A9A3D", "#D6A23D", "#D96B6B", "#5B7FD6", "#C97FB0", "#5FA8A0",
        "#B5895A", "#8B9A94",
    )

    data class AccountSeed(
        val name: String,
        val type: AccountType,
        val icon: String,
        val color: String,
    )

    data class CategorySeed(
        val name: String,
        val type: CategoryType,
        val icon: String,
        val color: String,
    )

    val ACCOUNTS: List<AccountSeed> = listOf(
        AccountSeed("现金", AccountType.CASH, "cash", "#2E7D6B"),
        AccountSeed("微信钱包", AccountType.WALLET, "wallet", "#3B82C4"),
        AccountSeed("支付宝", AccountType.WALLET, "wallet", "#3B82C4"),
        AccountSeed("储蓄卡", AccountType.DEBIT, "card", "#5B7FD6"),
        AccountSeed("信用卡", AccountType.CREDIT, "credit", "#D98C4A"),
    )

    val EXPENSE_CATEGORIES: List<CategorySeed> = listOf(
        CategorySeed("餐饮", CategoryType.EXPENSE, "food", "#2E7D6B"),
        CategorySeed("交通", CategoryType.EXPENSE, "bus", "#3B82C4"),
        CategorySeed("购物", CategoryType.EXPENSE, "cart", "#D98C4A"),
        CategorySeed("日用", CategoryType.EXPENSE, "basket", "#8A6FD1"),
        CategorySeed("住房", CategoryType.EXPENSE, "home", "#C96B8E"),
        CategorySeed("水电", CategoryType.EXPENSE, "droplet", "#4AA3A3"),
        CategorySeed("通讯", CategoryType.EXPENSE, "phone", "#7A9A3D"),
        CategorySeed("娱乐", CategoryType.EXPENSE, "gamepad", "#D6A23D"),
        CategorySeed("医疗", CategoryType.EXPENSE, "pill", "#D96B6B"),
        CategorySeed("学习", CategoryType.EXPENSE, "bookopen", "#5B7FD6"),
        CategorySeed("人情", CategoryType.EXPENSE, "gift", "#C97FB0"),
        CategorySeed("旅行", CategoryType.EXPENSE, "plane", "#5FA8A0"),
        CategorySeed("宠物", CategoryType.EXPENSE, "paw", "#B5895A"),
        CategorySeed("其他", CategoryType.EXPENSE, "box", "#8B9A94"),
    )

    val INCOME_CATEGORIES: List<CategorySeed> = listOf(
        CategorySeed("工资", CategoryType.INCOME, "cash", "#2E9E73"),
        CategorySeed("奖金", CategoryType.INCOME, "award", "#D6A23D"),
        CategorySeed("兼职", CategoryType.INCOME, "briefcase", "#5B7FD6"),
        CategorySeed("投资", CategoryType.INCOME, "trending", "#4A9D8A"),
        CategorySeed("礼金", CategoryType.INCOME, "envelope", "#D98C4A"),
        CategorySeed("报销", CategoryType.INCOME, "receipt", "#7A9A3D"),
        CategorySeed("其他", CategoryType.INCOME, "box", "#8B9A94"),
    )

    fun accounts(ledgerId: Long): List<AccountEntity> = ACCOUNTS.mapIndexed { index, seed ->
        AccountEntity(
            ledgerId = ledgerId,
            name = seed.name,
            type = seed.type,
            initialBalance = 0,
            icon = seed.icon,
            color = seed.color,
            includeInNetAssets = true,
            sortOrder = index,
        )
    }

    fun categories(): List<CategoryEntity> =
        (EXPENSE_CATEGORIES + INCOME_CATEGORIES).mapIndexed { index, seed ->
            CategoryEntity(
                type = seed.type,
                name = seed.name,
                icon = seed.icon,
                color = seed.color,
                sortOrder = if (seed.type == CategoryType.EXPENSE) index else index - EXPENSE_CATEGORIES.size,
            )
        }
}
