package com.iwip.qingci.domain.model

/**
 * 语音记账解析结果（方案 6.14.3，纯 JVM）：
 * - 解析只产出「预填草稿」，不落库；确认 / 修改由界面与用例完成；
 * - 引擎只负责把语音转成 [rawText]，本文件与 [VoiceCommandParser] 不依赖任何识别引擎。
 */
sealed interface VoiceCategoryTarget {
    /** 命中已有未归档分类（或 voice_alias 别名到的分类） */
    data class Existing(val id: Long, val name: String, val type: CategoryType) : VoiceCategoryTarget

    /** 未命中任何已有分类 / 别名 / 同义词，确认或保存时自动新建 */
    data class New(val name: String, val type: CategoryType) : VoiceCategoryTarget
}

/** 金额解析问题；为 null 表示金额唯一且有效。 */
enum class VoiceAmountIssue {
    /** 没有听到可识别为金额的内容 */
    NO_AMOUNT,

    /** 出现多个无法归并的金额（例：「买菜 5 元，打车 10 元」） */
    MULTIPLE_AMOUNTS,

    /** 金额为 0、负数、超过上限或格式无效（如 12.345 元） */
    INVALID_AMOUNT,
}

/** 解析上下文中的已有分类（只应包含未归档分类，由调用方过滤）。 */
data class VoiceCategoryRef(
    val id: Long,
    val name: String,
    val type: CategoryType,
)

/** 解析上下文中的语音纠错别名（keyword 已归一化）。 */
data class VoiceAliasRef(
    val keyword: String,
    val categoryId: Long,
)

/** 解析上下文中的未归档账户，按展示 / 选择顺序排列。 */
data class VoiceAccountRef(
    val id: Long,
    val name: String,
    val type: AccountType,
)

/**
 * 解析上下文：日期基准 + 当前账本的未归档账户（按排序）+ 全局未归档分类 + 全局别名。
 * lastAccountId 为「上次使用账户」，未命中或已归档时回退到账户列表第一个。
 */
data class VoiceParseContext(
    val today: Long,
    val categories: List<VoiceCategoryRef> = emptyList(),
    val aliases: List<VoiceAliasRef> = emptyList(),
    val accounts: List<VoiceAccountRef> = emptyList(),
    val lastAccountId: Long? = null,
)

/**
 * 语音解析草稿（方案 6.14.1 确认卡片的数据来源）：
 * - [amountCents] 为 null 时 [amountIssue] 说明原因（没听到金额 / 金额不唯一 / 金额无效），界面应保留原文并转入手动编辑；
 * - [category] 为 null 且 [keyword] 为空 → 只说了金额（如「五块」），卡片提示「待选分类」，直接确认默认记入「其他」；
 * - [category] 为 null 且 [keyword] 非空 → 关键词对应的同名分类已归档等冲突，需用户在修改中另选分类；
 * - `type == TRANSFER` 时 [category] 为 null，[accountId] / [toAccountId] 分别为转出 / 转入账户。
 */
data class VoiceDraft(
    val rawText: String,
    val type: TxnType,
    val amountCents: Long?,
    val amountIssue: VoiceAmountIssue? = null,
    val category: VoiceCategoryTarget? = null,
    /** 清洗后的关键词（已归一化，最长 8 字）；用于 voice_alias 与新建分类名 */
    val keyword: String = "",
    val accountId: Long? = null,
    val accountName: String? = null,
    val toAccountId: Long? = null,
    val toAccountName: String? = null,
    val occurredOn: Long = 0L,
    /** 句中日期晚于今天，已按今天记录并在卡片标注 */
    val dateAdjustedToToday: Boolean = false,
    val note: String = "",
    /** 金额由「加 / 减」表达式求值得到 */
    val fromExpression: Boolean = false,
) {
    /** 金额唯一且有效，可直接展示确认卡片 */
    val ready: Boolean get() = amountCents != null && amountIssue == null
}
