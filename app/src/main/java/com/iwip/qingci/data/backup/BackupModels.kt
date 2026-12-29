package com.iwip.qingci.data.backup

import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.util.Locale

/** 备份格式约定（方案 6.12 / 8.4）。 */
object BackupSchema {
    /** 当前备份 JSON 的 schemaVersion；高于它的备份直接拒绝并提示升级。 */
    const val VERSION = 1

    /** 读取备份文件的大小上限（字节），超出提示文件过大。 */
    const val MAX_FILE_BYTES: Long = 64L * 1024 * 1024
}

/**
 * 全量备份文档（方案 6.12）：账本、账户、分类、流水、预算、周期规则、语音别名。
 * - 不含 PIN / 生物识别 / 数据库加密开关 / 主题等安全与界面设置；
 * - 不含收据图片文件：流水保留 `receiptPath` 以便恢复前统计，恢复时一律置空；
 * - 保留原始主键与外键，恢复时按原 id 写回，引用关系不变；
 * - 流水含回收站中的软删除行（`deletedAt` 非空），保证「全量」与可恢复。
 */
@Serializable
data class BackupDocument(
    val schemaVersion: Int = BackupSchema.VERSION,
    val appVersion: String = "",
    val exportedAt: Long = 0L,
    val scope: String = ExportScope.ALL_LEDGERS.key,
    val ledgers: List<LedgerEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val txns: List<TxnEntity> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList(),
    val recurringRules: List<RecurringRuleEntity> = emptyList(),
    val voiceAliases: List<VoiceAliasEntity> = emptyList(),
)

/** 恢复前预览（方案 8.4「将覆盖当前 N 个账本、M 条流水，确认？」）。 */
data class RestorePreview(
    val schemaVersion: Int,
    val exportedAt: Long?,
    val scopeKey: String,
    val ledgerCount: Int,
    val accountCount: Int,
    val categoryCount: Int,
    val txnCount: Int,
    val budgetCount: Int,
    val ruleCount: Int,
    /** 备份中带收据路径的流水条数：收据图片不随备份恢复，恢复时置空 */
    val receiptCount: Int,
)

/** 备份 / 恢复的错误分类（界面映射到文案）。 */
enum class BackupError {
    /** 密码错误或文件已损坏（GCM 校验失败 / 文件头损坏） */
    WRONG_PASSWORD,
    /** 备份来自更新版本的 App（schemaVersion 高于当前） */
    VERSION_TOO_NEW,
    /** 不是合法的备份 JSON（解析失败、缺字段、类型不符） */
    INVALID_FILE,
    /** 结构校验失败（引用缺失、主键重复、预算作用域冲突等） */
    INVALID_STRUCTURE,
    /** 写入数据库失败（事务已回滚，原数据保留） */
    DB_FAILED,
}

/** 读取备份文件后的判定结果。 */
sealed interface BackupInspection {
    /** 是加密备份且尚未提供密码 */
    data object NeedsPassword : BackupInspection
    data class Ready(val document: BackupDocument, val preview: RestorePreview) : BackupInspection
    data class Failed(val error: BackupError) : BackupInspection
}

/** 备份导出结果（Snackbar 提示）。 */
data class BackupExportSummary(
    val ledgerCount: Int,
    val txnCount: Int,
    val encrypted: Boolean,
    val byteCount: Int,
)

/** 覆盖恢复结果。 */
sealed interface RestoreOutcome {
    data object Success : RestoreOutcome
    data object Failure : RestoreOutcome
}

/**
 * 备份结构校验（方案 8.4「结构与字段校验」）：在真正清库前拦截明显损坏的备份，
 * 避免写到一半才失败；数据库唯一索引 / 外键约束仍在写入阶段兜底。
 */
object BackupValidator {

    /** 返回 null 表示通过，否则返回错误分类。 */
    fun validate(document: BackupDocument): BackupError? {
        val ledgers = document.ledgers
        val accounts = document.accounts
        val categories = document.categories
        val txns = document.txns
        val budgets = document.budgets
        val rules = document.recurringRules
        val aliases = document.voiceAliases

        // 主键必须为正且同表不重复（恢复按原 id 写回）
        val idLists = listOf(
            ledgers.map { it.id },
            accounts.map { it.id },
            categories.map { it.id },
            txns.map { it.id },
            budgets.map { it.id },
            rules.map { it.id },
            aliases.map { it.id },
        )
        if (idLists.any { ids -> ids.any { it <= 0L } || ids.size != ids.toSet().size }) {
            return BackupError.INVALID_STRUCTURE
        }

        val ledgerIds = ledgers.map { it.id }.toSet()
        val accountIds = accounts.map { it.id }.toSet()
        val categoryIds = categories.map { it.id }.toSet()
        val ruleIds = rules.map { it.id }.toSet()
        val txnIds = txns.map { it.id }.toSet()

        if (accounts.any { it.ledgerId !in ledgerIds }) return BackupError.INVALID_STRUCTURE
        if (categories.any { it.name.isBlank() || it.icon.isBlank() }) return BackupError.INVALID_STRUCTURE
        if (ledgers.any { it.name.isBlank() }) return BackupError.INVALID_STRUCTURE
        if (accounts.any { it.name.isBlank() }) return BackupError.INVALID_STRUCTURE

        val txnsValid = txns.all { t ->
            t.ledgerId in ledgerIds &&
                t.accountId in accountIds &&
                (t.toAccountId == null || t.toAccountId in accountIds) &&
                (t.categoryId == null || t.categoryId in categoryIds) &&
                (t.recurringRuleId == null || t.recurringRuleId in ruleIds) &&
                (t.refundOfTxnId == null || (t.refundOfTxnId in txnIds && t.refundOfTxnId != t.id)) &&
                t.amount > 0L
        }
        if (!txnsValid) return BackupError.INVALID_STRUCTURE

        val budgetsValid = budgets.all { b ->
            b.ledgerId in ledgerIds &&
                (b.categoryId == null || b.categoryId in categoryIds) &&
                b.amount > 0L &&
                b.period.isNotBlank()
        }
        if (!budgetsValid) return BackupError.INVALID_STRUCTURE
        // 同一账本同一作用域（账本 + 分类 + 周期）只允许一行，与表达式唯一索引 idx_budget_scope 一致
        val scopes = budgets.map { Triple(it.ledgerId, it.categoryId ?: 0L, it.period) }
        if (scopes.size != scopes.toSet().size) return BackupError.INVALID_STRUCTURE

        val rulesValid = rules.all { r ->
            r.ledgerId in ledgerIds &&
                r.accountId in accountIds &&
                (r.toAccountId == null || r.toAccountId in accountIds) &&
                (r.categoryId == null || r.categoryId in categoryIds) &&
                r.amount > 0L &&
                r.intervalN >= 1
        }
        if (!rulesValid) return BackupError.INVALID_STRUCTURE

        val aliasesValid = aliases.all { it.categoryId in categoryIds && it.keyword.isNotBlank() }
        if (!aliasesValid) return BackupError.INVALID_STRUCTURE

        return null
    }

    fun preview(document: BackupDocument): RestorePreview = RestorePreview(
        schemaVersion = document.schemaVersion,
        exportedAt = document.exportedAt.takeIf { it > 0L },
        scopeKey = document.scope,
        ledgerCount = document.ledgers.size,
        accountCount = document.accounts.size,
        categoryCount = document.categories.size,
        txnCount = document.txns.size,
        budgetCount = document.budgets.size,
        ruleCount = document.recurringRules.size,
        receiptCount = document.txns.count { !it.receiptPath.isNullOrBlank() },
    )
}

/** 备份文件命名（方案 8.3 / 6.12）：加密 `.qingci`，明文文件名标明 `_plain`。 */
object BackupNaming {
    const val ENCRYPTED_EXTENSION = "qingci"
    const val PLAIN_SUFFIX = "_plain.json"

    /** 加密备份：qingci_backup_2026-12-25_1430.qingci */
    fun encryptedFileName(time: LocalDateTime): String =
        "qingci_backup_${stamp(time)}.$ENCRYPTED_EXTENSION"

    /** 明文备份：qingci_backup_2026-12-25_1430_plain.json */
    fun plainFileName(time: LocalDateTime): String =
        "qingci_backup_${stamp(time)}$PLAIN_SUFFIX"

    private fun stamp(time: LocalDateTime): String = String.format(
        Locale.ROOT,
        "%04d-%02d-%02d_%02d%02d",
        time.year,
        time.monthValue,
        time.dayOfMonth,
        time.hour,
        time.minute,
    )
}
