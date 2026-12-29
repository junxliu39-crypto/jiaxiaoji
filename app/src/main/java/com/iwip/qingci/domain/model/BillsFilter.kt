package com.iwip.qingci.domain.model

/**
 * 类型与分类类型的对应（与记一笔一致，方案 6.1 / 6.7）：
 * 支出、退款使用支出分类，收入使用收入分类，转账无分类。
 */
fun TxnType.compatibleCategoryType(): CategoryType? = when (this) {
    TxnType.EXPENSE, TxnType.REFUND -> CategoryType.EXPENSE
    TxnType.INCOME -> CategoryType.INCOME
    TxnType.TRANSFER -> null
}

/**
 * 明细搜索与高级筛选条件（方案 6.2 / 6.11）：关键词 + 类型 / 分类 / 账户 / 日期区间 / 金额区间，可任意组合。
 * 任一条件启用即进入「搜索 / 筛选模式」：跨月查询当前账本未删除流水，按业务日期倒序按日分组展示。
 * 纯数据；规范化、类型 / 分类联动与 LIKE 转义均为纯函数，便于 JVM 单测。
 */
data class BillsFilter(
    val keyword: String = "",
    val type: TxnType? = null,
    val categoryId: Long? = null,
    val accountId: Long? = null,
    /** 业务日期下界（epoch day），闭区间 */
    val startDay: Long? = null,
    /** 业务日期上界（epoch day），闭区间 */
    val endDay: Long? = null,
    /** 金额下限（分，按流水正金额比较） */
    val minAmount: Long? = null,
    /** 金额上限（分） */
    val maxAmount: Long? = null,
) {
    /** 去首尾空白后的关键词（纯空白视为未输入）。 */
    val trimmedKeyword: String get() = keyword.trim()

    val hasKeyword: Boolean get() = trimmedKeyword.isNotEmpty()

    /** 高级筛选（不含关键词）是否启用：决定「筛选」按钮是否高亮带数量。 */
    val hasAdvanced: Boolean get() =
        type != null || categoryId != null || accountId != null ||
            startDay != null || endDay != null || minAmount != null || maxAmount != null

    /** 是否处于搜索 / 筛选模式：为 true 时明细页跨月查询并展示筛选结果汇总，隐藏月份切换。 */
    val isActive: Boolean get() = hasKeyword || hasAdvanced

    /** 已启用的高级筛选条件组数（类型 / 分类 / 账户 / 日期 / 金额各算一组，关键词不计）。 */
    val advancedCount: Int get() = listOf(
        type != null,
        categoryId != null,
        accountId != null,
        startDay != null || endDay != null,
        minAmount != null || maxAmount != null,
    ).count { it }

    /**
     * 规范化：日期区间、金额区间上下界填反时自动交换；金额为负按 0 处理。
     * 查询前统一调用，保证 DAO 条件与界面 Chip 展示一致。
     */
    fun normalized(): BillsFilter {
        var result = this
        if (startDay != null && endDay != null && startDay > endDay) {
            result = result.copy(startDay = endDay, endDay = startDay)
        }
        val min = minAmount?.coerceAtLeast(0L)
        val max = maxAmount?.coerceAtLeast(0L)
        result = if (min != null && max != null && min > max) {
            result.copy(minAmount = max, maxAmount = min)
        } else {
            result.copy(minAmount = min, maxAmount = max)
        }
        return result
    }

    /**
     * 选择开始日期：若已选结束日期且早于开始日期，清空结束日期（区间变为「起」），
     * 避免静默交换造成用户对所选日期的困惑。
     */
    fun withStartDay(day: Long?): BillsFilter {
        val nextEnd = endDay?.takeIf { day == null || it >= day }
        return copy(startDay = day, endDay = nextEnd)
    }

    /** 选择结束日期：若已选开始日期且晚于结束日期，清空开始日期（区间变为「至」）。 */
    fun withEndDay(day: Long?): BillsFilter {
        val nextStart = startDay?.takeIf { day == null || it <= day }
        return copy(startDay = nextStart, endDay = day)
    }

    /**
     * 切换流水类型：切到转账时清空分类（转账无分类）；
     * 已选分类与目标类型不匹配（如已选收入分类再切到支出）时清空分类。
     * [selectedCategoryType] 为当前已选分类的 CategoryType（未选分类传 null）。
     */
    fun withType(type: TxnType?, selectedCategoryType: CategoryType?): BillsFilter {
        val nextCategoryId = when {
            type == TxnType.TRANSFER -> null
            type == null || categoryId == null -> categoryId
            else -> categoryId.takeIf { selectedCategoryType == type.compatibleCategoryType() }
        }
        return copy(type = type, categoryId = nextCategoryId)
    }

    companion object {
        /** LIKE 转义：`\` `%` `_` 前补 `\`，配合 SQL `ESCAPE '\'` 使用，避免用户输入被当作通配符。 */
        fun escapeLike(keyword: String): String = buildString {
            for (ch in keyword) {
                if (ch == '\\' || ch == '%' || ch == '_') append('\\')
                append(ch)
            }
        }

        /** 关键词 → `%...%` 模糊匹配模式（方案 6.11：备注模糊搜索）；空白关键词返回空串表示不启用。 */
        fun likePattern(keyword: String): String {
            val trimmed = keyword.trim()
            if (trimmed.isEmpty()) return ""
            return "%" + escapeLike(trimmed) + "%"
        }
    }
}

/**
 * 搜索结果汇总（方案 6.11）：共 N 笔，支出 = 支出 − 退款（可能为负，原样展示），
 * 收入只算收入，转账不计入收支。
 */
data class BillSearchSummary(
    val count: Int,
    val expenseTotal: Long,
    val incomeTotal: Long,
) {
    val balance: Long get() = incomeTotal - expenseTotal
}

/** 由按日分组结果汇总搜索口径（与明细页日小计 / 月度汇总口径一致，方案 5.4 / 6.7）。 */
object BillSearchSummaryCalculator {
    fun fromGroups(groups: List<BillDayGroup>): BillSearchSummary = BillSearchSummary(
        count = groups.sumOf { it.items.size },
        expenseTotal = groups.sumOf { it.expenseTotal },
        incomeTotal = groups.sumOf { it.incomeTotal },
    )
}
