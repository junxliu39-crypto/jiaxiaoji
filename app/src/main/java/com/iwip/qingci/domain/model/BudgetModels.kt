package com.iwip.qingci.domain.model

/** 预算进度等级（方案 6.8）：<80% OK（主题色）、80%~100% WARN（橙色）、>100% OVER（红色）。 */
enum class BudgetLevel { OK, WARN, OVER }

/**
 * 单个预算的进度（纯值对象，可 JVM 单测）：
 * - 已用 = 作用域内当月「支出 − 退款」，可为负（退款大于支出，视为净退款）；
 * - 剩余 = 额度 − 已用，< 0 即超支；已用 > 额度 即超支（恰好用完不算超支，但按 100% 显示为 WARN）；
 * - 进度条比例下限 0、上限 1，已用为负按 0 展示；
 * - 百分比展示规则（方案 6.8 / 原型）：
 *   已用 ≤ 0 → 0%；未超支且 < 99.5% → 四舍五入到整数；未超支且 ≥ 99.5% → 截断到一位小数（避免 99.6% 显示成 100%）；
 *   超支 → 向上取整并保证至少 101%，文案为「超 N%」。
 */
data class BudgetProgress(
    val budget: Long,
    val used: Long,
) {
    init {
        require(budget > 0L) { "budget must be > 0" }
    }

    /** 剩余可用 = 额度 − 已用（负数表示已超支金额的相反数）。 */
    val remaining: Long get() = budget - used

    val isOverspent: Boolean get() = used > budget

    /** 净退款：退款大于支出（已用为负）。 */
    val isNetRefund: Boolean get() = used < 0L

    /** 已用展示值：负的已用按 0 展示（净退款在底部文案说明）。 */
    val usedDisplay: Long get() = if (used < 0L) 0L else used

    val level: BudgetLevel
        get() = when {
            used > budget -> BudgetLevel.OVER
            used * 100L >= budget * 80L -> BudgetLevel.WARN
            else -> BudgetLevel.OK
        }

    /** 进度条填充比例 0f..1f（已用 ≤ 0 为 0，超支封顶 1）。 */
    val barFraction: Float
        get() = when {
            used <= 0L -> 0f
            used >= budget -> 1f
            else -> used.toFloat() / budget.toFloat()
        }

    /** 是否以一位小数展示百分比（未超支、未用完且 ≥ 99.5%）。 */
    val showsDecimal: Boolean
        get() = !isOverspent && used > 0L && used < budget && used * 1000L >= budget * 995L

    /**
     * 展示用百分比（十分位整数）：80% → 800、99.6% → 996、超支 101% → 1010、已用 ≤ 0 → 0。
     * 全程整数运算（不使用浮点）避免边界舍入误差。
     */
    val percentTenths: Int
        get() = when {
            used <= 0L -> 0
            used > budget -> {
                val pct = (used * 100L + budget - 1L) / budget
                (pct * 10L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
            showsDecimal -> (used * 1000L / budget).toInt()
            else -> (((used * 100L + budget / 2L) / budget) * 10L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

    /**
     * 日均可用 = 剩余 / 当月剩余天数（含今日），不足 1 分向下取整；超支 / 用完 / 剩余 ≤ 0 时为 0。
     */
    fun dailyAvailable(daysLeft: Int): Long {
        if (daysLeft <= 0 || remaining <= 0L) return 0L
        return remaining / daysLeft
    }

    companion object {
        val EMPTY = BudgetProgress(budget = 1L, used = 0L)
    }
}

/** 预算行（来自 budget 表；categoryId 为空表示月总预算）。 */
data class BudgetRecord(
    val id: Long,
    val categoryId: Long?,
    val amount: Long,
    val enabled: Boolean,
)

/** 预算计算所需分类信息（含已归档，用于过滤停用 / 归档分类与排序）。 */
data class BudgetCategoryInfo(
    val id: Long,
    val name: String,
    val icon: String,
    val color: String?,
    val type: CategoryType,
    val archived: Boolean,
    val sortOrder: Int,
)

/** 预算页一行（总预算 categoryId 为空；分类预算带分类展示字段）。 */
data class BudgetItem(
    val budgetId: Long,
    val categoryId: Long?,
    val name: String,
    val icon: String,
    val color: String?,
    val progress: BudgetProgress,
) {
    val isTotal: Boolean get() = categoryId == null
}

/** 可添加分类预算的支出分类（未归档且当前没有启用的分类预算）。 */
data class BudgetCategoryOption(
    val id: Long,
    val name: String,
    val icon: String,
    val color: String?,
)

/** 预算页一次计算的完整结果（总预算与分类预算相互独立，不做重复扣减）。 */
data class BudgetSummary(
    /** 月总预算：未设置或已停用时为 null */
    val total: BudgetItem? = null,
    /** 启用中的分类预算（分类已归档 / 已停用的预算不展示） */
    val categories: List<BudgetItem> = emptyList(),
    /** 当月全部支出（已扣退款）；总预算未设置时用于提示 */
    val totalUsed: Long = 0L,
    /** 可添加分类预算的支出分类，按分类排序 */
    val addableCategories: List<BudgetCategoryOption> = emptyList(),
) {
    val hasAnyBudget: Boolean get() = total != null || categories.isNotEmpty()

    /** 任一预算超支（总预算或分类预算） */
    val hasOverspent: Boolean get() = total?.progress?.isOverspent == true || categories.any { it.progress.isOverspent }

    companion object {
        val EMPTY = BudgetSummary()
    }
}

/**
 * 预算口径计算（方案 5.4 / 6.8，纯 Kotlin 可 JVM 单测）：
 * - 已用 = 当月作用域内「支出 − 退款」：总预算取全部支出合计，分类预算只取该分类；
 * - 总预算与分类预算相互独立，不做重复扣减；
 * - 仅展示启用中的预算；分类已归档 / 非支出分类（数据异常）的预算不展示，也不占用「可添加」名额；
 * - 停用行（如分类归档时被自动停用）不出现在列表，但对应分类若未归档会进入可添加列表（保存时复用该行并重新启用）。
 */
object BudgetCalculator {
    private const val FALLBACK_ICON = "tag"

    fun compute(
        budgets: List<BudgetRecord>,
        usage: List<StatsCategoryAmount>,
        categories: List<BudgetCategoryInfo>,
    ): BudgetSummary {
        val totalUsed = usage.sumOf { it.expenseAmount }
        val usedByCategory = HashMap<Long?, Long>(usage.size)
        for (row in usage) usedByCategory[row.categoryId] = row.expenseAmount
        val categoryById = categories.associateBy { it.id }
        val enabledBudgets = budgets.filter { it.enabled }

        val totalRecord = enabledBudgets.firstOrNull { it.categoryId == null && it.amount > 0L }
        val totalItem = totalRecord?.let { record ->
            BudgetItem(
                budgetId = record.id,
                categoryId = null,
                name = "",
                icon = "",
                color = null,
                progress = BudgetProgress(budget = record.amount, used = totalUsed),
            )
        }

        val budgetedCategoryIds = HashSet<Long>()
        val categoryItems = enabledBudgets.mapNotNull { record ->
            val categoryId = record.categoryId ?: return@mapNotNull null
            if (record.amount <= 0L) return@mapNotNull null
            val info = categoryById[categoryId] ?: return@mapNotNull null
            if (info.type != CategoryType.EXPENSE || info.archived) return@mapNotNull null
            budgetedCategoryIds += categoryId
            BudgetItem(
                budgetId = record.id,
                categoryId = categoryId,
                name = info.name,
                icon = info.icon.ifBlank { FALLBACK_ICON },
                color = info.color,
                progress = BudgetProgress(
                    budget = record.amount,
                    used = usedByCategory[categoryId] ?: 0L,
                ),
            )
        }.sortedWith(
            compareBy<BudgetItem> { categoryById[it.categoryId]?.sortOrder ?: Int.MAX_VALUE }
                .thenBy { it.categoryId ?: Long.MAX_VALUE },
        )

        val addable = categories.asSequence()
            .filter { it.type == CategoryType.EXPENSE && !it.archived && it.id !in budgetedCategoryIds }
            .sortedWith(compareBy<BudgetCategoryInfo> { it.sortOrder }.thenBy { it.id })
            .map { BudgetCategoryOption(it.id, it.name, it.icon.ifBlank { FALLBACK_ICON }, it.color) }
            .toList()

        return BudgetSummary(
            total = totalItem,
            categories = categoryItems,
            totalUsed = totalUsed,
            addableCategories = addable,
        )
    }
}
