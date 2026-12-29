package com.iwip.qingci.data.backup

import com.iwip.qingci.data.db.entity.AccountEntity
import com.iwip.qingci.data.db.entity.BudgetEntity
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.data.db.entity.LedgerEntity
import com.iwip.qingci.data.db.entity.RecurringRuleEntity
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.db.entity.VoiceAliasEntity
import com.iwip.qingci.domain.model.AccountType
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.model.RecurrenceFreq
import com.iwip.qingci.domain.model.TxnType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** 备份文档（方案 6.12 / 8.4）：JSON 往返、结构校验、恢复预览与文件命名。 */
class BackupDocumentTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private fun ledger(id: Long = 1L, name: String = "日常账本") =
        LedgerEntity(id = id, name = name, icon = "book", isDefault = id == 1L, sortOrder = 0, createdAt = 100L)

    private fun account(id: Long = 1L, ledgerId: Long = 1L) =
        AccountEntity(id = id, ledgerId = ledgerId, name = "现金", type = AccountType.CASH, sortOrder = 0)

    private fun category(id: Long = 1L, type: CategoryType = CategoryType.EXPENSE) =
        CategoryEntity(id = id, type = type, name = "餐饮", icon = "food", color = "#2E7D6B", sortOrder = 0)

    private fun txn(
        id: Long = 1L,
        type: TxnType = TxnType.EXPENSE,
        ledgerId: Long = 1L,
        accountId: Long = 1L,
        categoryId: Long? = 1L,
        toAccountId: Long? = null,
        refundOfTxnId: Long? = null,
        receiptPath: String? = null,
        amount: Long = 3_550L,
    ) = TxnEntity(
        id = id,
        ledgerId = ledgerId,
        type = type,
        amount = amount,
        categoryId = categoryId,
        accountId = accountId,
        toAccountId = toAccountId,
        occurredOn = 20_000L,
        note = "午饭",
        receiptPath = receiptPath,
        refundOfTxnId = refundOfTxnId,
        createdAt = 100L,
        updatedAt = 100L,
    )

    private fun validDocument() = BackupDocument(
        schemaVersion = BackupSchema.VERSION,
        appVersion = "1.0.0",
        exportedAt = 1_798_000_000_000L,
        scope = ExportScope.ALL_LEDGERS.key,
        ledgers = listOf(ledger()),
        accounts = listOf(account()),
        categories = listOf(category()),
        txns = listOf(
            txn(id = 1L, receiptPath = "receipts/2026-12/a.webp"),
            txn(id = 2L, type = TxnType.REFUND, refundOfTxnId = 1L, receiptPath = "receipts/2026-12/b.webp", amount = 500L),
            txn(id = 3L, type = TxnType.TRANSFER, categoryId = null, toAccountId = 1L, amount = 10_000L),
        ),
        budgets = listOf(BudgetEntity(id = 1L, ledgerId = 1L, categoryId = null, amount = 100_000L, effectiveFrom = 20_000L)),
        recurringRules = listOf(
            RecurringRuleEntity(
                id = 1L,
                ledgerId = 1L,
                type = TxnType.EXPENSE,
                amount = 500L,
                categoryId = 1L,
                accountId = 1L,
                freq = RecurrenceFreq.MONTHLY,
                dayOfMonth = 1,
                startOn = 20_000L,
                nextRunOn = 20_000L,
            ),
        ),
        voiceAliases = listOf(VoiceAliasEntity(id = 1L, keyword = "买菜", categoryId = 1L, updatedAt = 100L)),
    )

    @Test
    fun json_roundTrip_keepsAllEntitiesAndDefaults() {
        val document = validDocument()
        val text = json.encodeToString(BackupDocument.serializer(), document)
        // 字段名与内容可读（用于人工排查与向后兼容）
        assertTrue(text.contains("\"schemaVersion\":1"))
        assertTrue(text.contains("\"ledgers\":["))
        assertTrue(text.contains("\"txns\":["))
        assertTrue(text.contains("\"recurringRules\":["))
        assertTrue(text.contains("\"voiceAliases\":["))

        val decoded = json.decodeFromString(BackupDocument.serializer(), text)
        assertEquals(document, decoded)
    }

    @Test
    fun json_ignoresUnknownFieldsFromFutureMinorVersions() {
        val text = json.encodeToString(BackupDocument.serializer(), validDocument())
            .replaceFirst("{", "{\"futureField\":{\"a\":1},")
        val decoded = json.decodeFromString(BackupDocument.serializer(), text)
        assertEquals(validDocument(), decoded)
    }

    @Test
    fun validate_acceptsValidAndEmptyDocuments() {
        assertNull(BackupValidator.validate(validDocument()))
        // 清空状态的备份（无任何数据）也可恢复
        assertNull(BackupValidator.validate(BackupDocument()))
    }

    @Test
    fun validate_rejectsBrokenReferencesAndIds() {
        val base = validDocument()

        // 主键重复 / 非正
        assertEquals(BackupError.INVALID_STRUCTURE, BackupValidator.validate(base.copy(ledgers = listOf(ledger(1L), ledger(1L)))))
        assertEquals(BackupError.INVALID_STRUCTURE, BackupValidator.validate(base.copy(txns = base.txns + txn(id = 1L))))
        assertEquals(BackupError.INVALID_STRUCTURE, BackupValidator.validate(base.copy(accounts = listOf(account(id = 0L)))))

        // 引用缺失：账户 -> 账本、流水 -> 账户 / 分类 / 转入账户 / 周期规则 / 退款原单
        assertEquals(BackupError.INVALID_STRUCTURE, BackupValidator.validate(base.copy(accounts = listOf(account(id = 1L, ledgerId = 9L)))))
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(txns = base.txns.map { if (it.id == 1L) it.copy(accountId = 9L) else it })),
        )
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(txns = base.txns.map { if (it.id == 1L) it.copy(categoryId = 9L) else it })),
        )
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(txns = base.txns.map { if (it.id == 3L) it.copy(toAccountId = 9L) else it })),
        )
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(txns = base.txns.map { if (it.id == 2L) it.copy(refundOfTxnId = 9L) else it })),
        )
        // 退款指向自身
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(txns = base.txns.map { if (it.id == 2L) it.copy(refundOfTxnId = 2L) else it })),
        )
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(txns = base.txns.map { if (it.id == 1L) it.copy(recurringRuleId = 9L) else it })),
        )
        // 金额非正
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(txns = base.txns.map { if (it.id == 1L) it.copy(amount = 0L) else it })),
        )

        // 预算：分类缺失 / 金额非正 / 同一作用域重复（与 idx_budget_scope 一致）
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(budgets = listOf(BudgetEntity(id = 1L, ledgerId = 1L, categoryId = 9L, amount = 100L, effectiveFrom = 0)))),
        )
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(budgets = listOf(BudgetEntity(id = 1L, ledgerId = 1L, amount = 0L, effectiveFrom = 0)))),
        )
        val totalBudget = BudgetEntity(id = 1L, ledgerId = 1L, categoryId = null, amount = 100_000L, effectiveFrom = 20_000L)
        assertEquals(BackupError.INVALID_STRUCTURE, BackupValidator.validate(base.copy(budgets = listOf(totalBudget, totalBudget.copy(id = 2L)))))
        // 不同分类作用域不算重复
        val categoryBudget = totalBudget.copy(id = 2L, categoryId = 1L)
        assertNull(BackupValidator.validate(base.copy(budgets = listOf(totalBudget, categoryBudget))))

        // 周期规则：账户 / 分类缺失
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(recurringRules = base.recurringRules.map { it.copy(accountId = 9L) })),
        )
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(recurringRules = base.recurringRules.map { it.copy(categoryId = 9L) })),
        )

        // 语音别名：分类缺失 / 关键词为空
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(voiceAliases = listOf(VoiceAliasEntity(id = 1L, keyword = "买菜", categoryId = 9L, updatedAt = 100L)))),
        )
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(voiceAliases = listOf(VoiceAliasEntity(id = 1L, keyword = " ", categoryId = 1L, updatedAt = 100L)))),
        )
        // 分类名 / 账本名必填
        assertEquals(
            BackupError.INVALID_STRUCTURE,
            BackupValidator.validate(base.copy(ledgers = listOf(ledger().copy(name = " ")))),
        )
    }

    @Test
    fun preview_countsEntitiesAndReceipts() {
        val preview = BackupValidator.preview(validDocument())
        assertEquals(BackupSchema.VERSION, preview.schemaVersion)
        assertEquals(1_798_000_000_000L, preview.exportedAt)
        assertEquals(ExportScope.ALL_LEDGERS.key, preview.scopeKey)
        assertEquals(1, preview.ledgerCount)
        assertEquals(1, preview.accountCount)
        assertEquals(1, preview.categoryCount)
        assertEquals(3, preview.txnCount)
        assertEquals(1, preview.budgetCount)
        assertEquals(1, preview.ruleCount)
        // 两笔带收据的流水（含退款行）
        assertEquals(2, preview.receiptCount)

        // exportedAt 为 0 时预览为 null（未知导出时间）
        assertNull(BackupValidator.preview(BackupDocument()).exportedAt)
    }

    @Test
    fun backupNaming_marksPlainFilesAndUsesTimestamp() {
        val time = LocalDateTime.of(2026, 12, 25, 14, 30)
        assertEquals("qingci_backup_2026-12-25_1430.qingci", BackupNaming.encryptedFileName(time))
        assertEquals("qingci_backup_2026-12-25_1430_plain.json", BackupNaming.plainFileName(time))
        val early = LocalDateTime.of(2026, 1, 2, 3, 4)
        assertEquals("qingci_backup_2026-01-02_0304.qingci", BackupNaming.encryptedFileName(early))
    }
}
