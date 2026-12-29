package com.iwip.qingci.data.backup

import com.iwip.qingci.domain.model.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** CSV 导出格式（方案 6.12）：BOM、11 列表头、RFC 4180 转义、类型 / 金额 / 时间 / 收据文件名与建议文件名。 */
class CsvFormatTest {

    private fun row(
        id: Long = 12L,
        occurredOn: Long = LocalDate.of(2026, 12, 25).toEpochDay(),
        occurredTime: Int? = 8 * 60 + 5,
        type: TxnType = TxnType.EXPENSE,
        categoryName: String? = "餐饮",
        accountName: String? = "微信钱包",
        toAccountName: String? = null,
        amountCents: Long = 3_550L,
        note: String = "午饭",
        ledgerName: String? = "日常账本",
        receiptPath: String? = "receipts/2026-12/abc.webp",
    ): CsvTxnRow = CsvTxnRow(
        id = id,
        occurredOn = occurredOn,
        occurredTime = occurredTime,
        type = type,
        categoryName = categoryName,
        accountName = accountName,
        toAccountName = toAccountName,
        amountCents = amountCents,
        note = note,
        ledgerName = ledgerName,
        receiptPath = receiptPath,
    )

    @Test
    fun utf8Bom_isThreeBytes_andIsNotPartOfHeaderLine() {
        assertEquals(listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), CsvFormat.UTF8_BOM.toByteArray(Charsets.UTF_8).toList())
        assertEquals(11, CsvFormat.HEADER.size)
        assertEquals(
            "流水ID,日期,时间,类型,分类,账户,转入账户,金额,备注,账本,收据文件名\r\n",
            CsvFormat.headerLine(),
        )
        assertFalse(CsvFormat.headerLine().startsWith(CsvFormat.UTF8_BOM))
    }

    @Test
    fun escape_quotesOnlyWhenNeeded_andDoublesInnerQuotes() {
        // 普通、中间空格、中文：不加引号
        assertEquals("午饭", CsvFormat.escape("午饭"))
        assertEquals("a b", CsvFormat.escape("a b"))
        // 含逗号 / 双引号 / 换行 / 首尾空白：加引号
        assertEquals("\"a,b\"", CsvFormat.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", CsvFormat.escape("say \"hi\""))
        assertEquals("\"line1\nline2\"", CsvFormat.escape("line1\nline2"))
        assertEquals("\" padded \"", CsvFormat.escape(" padded "))
        // 行尾 CRLF
        assertEquals("x,y\r\n", CsvFormat.line(listOf("x", "y")))
        assertEquals("\"a,b\",y\r\n", CsvFormat.line(listOf("a,b", "y")))
    }

    @Test
    fun dataLine_outputsElevenColumnsInOrder_withPositiveAmountAndChineseType() {
        val line = CsvFormat.dataLine(row())
        assertEquals(
            "12,2026-12-25,08:05,支出,餐饮,微信钱包,,35.50,午饭,日常账本,abc.webp\r\n",
            line,
        )
        // 金额为整数元 / 角分补零，无千分位与货币符号
        assertTrue(CsvFormat.dataLine(row(amountCents = 100L)).contains(",1.00,"))
        assertTrue(CsvFormat.dataLine(row(amountCents = 5L)).contains(",0.05,"))
        assertTrue(CsvFormat.dataLine(row(amountCents = 123_456_789L)).contains(",1234567.89,"))
    }

    @Test
    fun dataLine_handlesTransferWithoutCategoryAndEmptyOptionalFields() {
        val transfer = row(
            type = TxnType.TRANSFER,
            categoryName = null,
            accountName = "储蓄卡",
            toAccountName = "信用卡",
            occurredTime = null,
            note = "还款, 全款",
            receiptPath = null,
        )
        assertEquals(
            "12,2026-12-25,,转账,,储蓄卡,信用卡,35.50,\"还款, 全款\",日常账本,\r\n",
            CsvFormat.dataLine(transfer),
        )

        // 退款 / 收入类型标签
        assertTrue(CsvFormat.dataLine(row(type = TxnType.REFUND)).contains(",退款,"))
        assertTrue(CsvFormat.dataLine(row(type = TxnType.INCOME, categoryName = "工资")).contains(",收入,工资,"))
    }

    @Test
    fun helpers_formatDateTimeReceiptAndSuggestedName() {
        assertEquals("2026-12-25", CsvFormat.date(LocalDate.of(2026, 12, 25).toEpochDay()))
        assertEquals("00:00", CsvFormat.time(0))
        assertEquals("23:59", CsvFormat.time(1439))
        assertEquals("", CsvFormat.time(null))
        assertEquals("abc.webp", CsvFormat.receiptFileName("receipts/2026-12/abc.webp"))
        assertEquals("", CsvFormat.receiptFileName(null))
        assertEquals("", CsvFormat.receiptFileName(""))
        assertEquals(
            "qingci_2026-12-25.csv",
            CsvFormat.suggestedFileName(LocalDate.of(2026, 12, 25).toEpochDay()),
        )
    }

    @Test
    fun exportScope_keysRoundTrip() {
        ExportScope.entries.forEach { scope ->
            assertEquals(scope, ExportScope.fromKey(scope.key))
        }
        assertNull(ExportScope.fromKey("unknown"))
        assertNull(ExportScope.fromKey(null))
        assertEquals(ExportScope.CURRENT_LEDGER, ExportScope.fromKey("current"))
        assertEquals(ExportScope.ALL_LEDGERS, ExportScope.fromKey("all"))
    }
}
