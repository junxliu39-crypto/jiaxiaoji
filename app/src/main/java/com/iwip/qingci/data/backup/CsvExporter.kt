package com.iwip.qingci.data.backup

import com.iwip.qingci.core.util.DateUtil
import com.iwip.qingci.core.util.Money
import com.iwip.qingci.data.db.dao.CsvExportRow
import com.iwip.qingci.data.db.dao.TxnDao
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.domain.model.TxnType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** CSV 导出范围（方案 6.12 / 8.3）：当前账本或全部账本。 */
enum class ExportScope(val key: String) {
    CURRENT_LEDGER("current"),
    ALL_LEDGERS("all"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): ExportScope? = key?.let(byKey::get)
    }
}

/** CSV 一行：金额恒为正数（分），方向由类型列表达。 */
data class CsvTxnRow(
    val id: Long,
    val occurredOn: Long,
    val occurredTime: Int?,
    val type: TxnType,
    val categoryName: String?,
    val accountName: String?,
    val toAccountName: String?,
    val amountCents: Long,
    val note: String,
    val ledgerName: String?,
    val receiptPath: String?,
)

/**
 * CSV 纯格式（方案 6.12），无 Android 依赖便于 JVM 单测：
 * - UTF-8 带 BOM（[UTF8_BOM] 作为首字符写出，文件字节为 EF BB BF）；
 * - 表头 11 列：流水ID,日期,时间,类型,分类,账户,转入账户,金额,备注,账本,收据文件名；
 * - 类型列取「支出 / 收入 / 转账 / 退款」；金额恒为两位小数的正数（无货币符号、无千分位）；
 * - RFC 4180 转义：含逗号、双引号、回车、换行或首尾空白的字段用双引号包裹、内部双引号写两遍；行尾 CRLF。
 * - CSV 仅供查看与二次处理，不能回导（方案 6.12）。
 */
object CsvFormat {
    const val UTF8_BOM = "\uFEFF"
    const val LINE_END = "\r\n"

    val HEADER: List<String> = listOf(
        "流水ID",
        "日期",
        "时间",
        "类型",
        "分类",
        "账户",
        "转入账户",
        "金额",
        "备注",
        "账本",
        "收据文件名",
    )

    /** RFC 4180 字段转义。 */
    fun escape(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\r' || it == '\n' } ||
            value != value.trim()
        return if (needsQuote) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    fun line(fields: List<String>): String = fields.joinToString(",") { escape(it) } + LINE_END

    fun headerLine(): String = line(HEADER)

    /** 日期 "yyyy-MM-dd"（按设备时区的自然日，业务日期即 epoch day）。 */
    fun date(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).toString()

    /** 时间 "HH:mm"；无时间时输出空串。 */
    fun time(minuteOfDay: Int?): String = if (minuteOfDay == null) "" else DateUtil.formatTime(minuteOfDay)

    /** 数据库存 `receipts/yyyy-MM/<uuid>.webp`，CSV 只写文件名；无收据输出空串。 */
    fun receiptFileName(receiptPath: String?): String =
        receiptPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: ""

    fun dataLine(row: CsvTxnRow): String = line(
        listOf(
            row.id.toString(),
            date(row.occurredOn),
            time(row.occurredTime),
            row.type.label,
            row.categoryName.orEmpty(),
            row.accountName.orEmpty(),
            row.toAccountName.orEmpty(),
            Money.toPlainString(row.amountCents),
            row.note,
            row.ledgerName.orEmpty(),
            receiptFileName(row.receiptPath),
        ),
    )

    /** 建议文件名：qingci_2026-12-25.csv（日期取导出当天）。 */
    fun suggestedFileName(today: Long): String = "qingci_${date(today)}.csv"
}

/**
 * CSV 导出（方案 6.12 / 8.3）：
 * - 按 id 游标分批（每批 [PAGE_SIZE] 行）查询未删除流水并逐行写出，避免一次性加载全部流水；
 * - 输出流由调用方打开 / 关闭（SAF `CreateDocument` 选定的 URI，应用不需要存储权限）；
 * - 成功后写入上次备份时间，重置备份提醒计时（30 天）。
 */
@Singleton
class CsvExporter @Inject constructor(
    private val txnDao: TxnDao,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun export(scope: ExportScope, currentLedgerId: Long?, out: OutputStream): Int =
        withContext(Dispatchers.IO) {
            require(scope == ExportScope.ALL_LEDGERS || currentLedgerId != null) { "缺少当前账本" }
            val ledgerFilter = if (scope == ExportScope.CURRENT_LEDGER) currentLedgerId else null
            val writer = out.bufferedWriter(Charsets.UTF_8)
            writer.write(CsvFormat.UTF8_BOM)
            writer.write(CsvFormat.headerLine())
            var exported = 0
            var offset = 0
            while (true) {
                val batch = txnDao.getCsvRows(ledgerFilter, PAGE_SIZE, offset)
                if (batch.isEmpty()) break
                batch.forEach { row ->
                    writer.write(CsvFormat.dataLine(row.toCsvRow()))
                    exported++
                }
                writer.flush()
                offset += batch.size
                if (batch.size < PAGE_SIZE) break
            }
            writer.flush()
            settingsRepository.setLastBackupAt(System.currentTimeMillis())
            exported
        }

    private fun CsvExportRow.toCsvRow(): CsvTxnRow = CsvTxnRow(
        id = id,
        occurredOn = occurredOn,
        occurredTime = occurredTime,
        type = type,
        categoryName = categoryName,
        accountName = accountName,
        toAccountName = toAccountName,
        amountCents = amount,
        note = note,
        ledgerName = ledgerName,
        receiptPath = receiptPath,
    )

    companion object {
        /** 每批查询行数（游标分页大小）。 */
        const val PAGE_SIZE = 500
    }
}
