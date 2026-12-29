package com.iwip.qingci.data.backup

import androidx.room.withTransaction
import com.iwip.qingci.BuildConfig
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.entity.TxnEntity
import com.iwip.qingci.data.prefs.SettingsRepository
import com.iwip.qingci.data.receipt.ReceiptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * JSON 备份与恢复（方案 6.12 / 8.4）：
 * - 导出：读取当前 / 全部账本数据为 [BackupDocument]，序列化为 JSON；
 *   提供密码时用 [BackupCipher] 加密为 `.qingci`，不设密码输出明文 JSON；成功后重置备份提醒计时；
 * - 恢复：先 [inspect] 做加密判定、schemaVersion 校验与结构校验，再由界面确认覆盖调用 [restore]：
 *   单事务清空 7 表 → 按依赖顺序导入（保留原 id）→ 收据路径一律置空 → 成功后清理旧收据文件；
 *   任一步失败整体回滚，原有数据保持不变。
 * 大文件说明：v1 备份文档整体在内存编解码（不引入流式 JSON 库）；单条上限 64MB 由读取方控制。
 */
@Singleton
class JsonBackupManager @Inject constructor(
    private val database: AppDatabase,
    private val receiptStore: ReceiptStore,
    private val settingsRepository: SettingsRepository,
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    /**
     * 导出备份到 [out]（调用方负责打开 / 关闭输出流，SAF 选定位置，不需要存储权限）。
     * [password] 为空或 null 时输出明文 JSON，否则输出加密 `.qingci` 字节；成功后写入上次备份时间。
     */
    suspend fun exportTo(
        scope: ExportScope,
        currentLedgerId: Long?,
        password: CharArray?,
        out: OutputStream,
    ): BackupExportSummary = withContext(Dispatchers.IO) {
        require(scope == ExportScope.ALL_LEDGERS || currentLedgerId != null) { "缺少当前账本" }
        val ledgerFilter = if (scope == ExportScope.CURRENT_LEDGER) currentLedgerId else null
        val document = loadDocument(scope, ledgerFilter)
        val jsonBytes = json.encodeToString(BackupDocument.serializer(), document).toByteArray(Charsets.UTF_8)
        val bytes = if (password != null && password.isNotEmpty()) {
            BackupCipher.encrypt(jsonBytes, password)
        } else {
            jsonBytes
        }
        out.write(bytes)
        out.flush()
        settingsRepository.setLastBackupAt(System.currentTimeMillis())
        BackupExportSummary(
            ledgerCount = document.ledgers.size,
            txnCount = document.txns.size,
            encrypted = password != null && password.isNotEmpty(),
            byteCount = bytes.size,
        )
    }

    /**
     * 检查备份字节：加密文件在未提供密码时返回 [BackupInspection.NeedsPassword]；
     * 解密失败返回 [BackupError.WRONG_PASSWORD]；明文 / 已解密内容解析后校验 schemaVersion 与结构。
     */
    fun inspect(fileBytes: ByteArray, password: CharArray?): BackupInspection {
        val jsonBytes = if (BackupCipher.isEncrypted(fileBytes)) {
            if (password == null || password.isEmpty()) return BackupInspection.NeedsPassword
            BackupCipher.decrypt(fileBytes, password) ?: return BackupInspection.Failed(BackupError.WRONG_PASSWORD)
        } else {
            fileBytes
        }
        // 容忍 UTF-8 BOM（用户用编辑器另存过的明文 JSON）
        val text = jsonBytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return BackupInspection.Failed(BackupError.INVALID_FILE)
        val version = runCatching { root["schemaVersion"]?.jsonPrimitive?.intOrNull }.getOrNull()
            ?: return BackupInspection.Failed(BackupError.INVALID_FILE)
        // schemaVersion 高于当前 App 直接拒绝并提示升级（方案 6.12）
        if (version > BackupSchema.VERSION) return BackupInspection.Failed(BackupError.VERSION_TOO_NEW)
        if (version < 1) return BackupInspection.Failed(BackupError.INVALID_FILE)
        val document = runCatching { json.decodeFromString(BackupDocument.serializer(), text) }.getOrNull()
            ?: return BackupInspection.Failed(BackupError.INVALID_FILE)
        BackupValidator.validate(document)?.let { return BackupInspection.Failed(it) }
        return BackupInspection.Ready(document, BackupValidator.preview(document))
    }

    /**
     * 覆盖恢复：单事务内清空全部表并按依赖顺序导入（保留原 id 与软删除标记），
     * 收据路径一律置空；任一步失败整体回滚并返回 [RestoreOutcome.Failure]（原数据保留）。
     * 成功后清理私有目录中的旧收据文件（原流水已被覆盖，旧图不再被引用）。
     */
    suspend fun restore(document: BackupDocument): RestoreOutcome = withContext(Dispatchers.IO) {
        try {
            database.withTransaction {
                database.txnDao().deleteAll()
                database.budgetDao().deleteAll()
                database.recurringRuleDao().deleteAll()
                database.voiceAliasDao().deleteAll()
                database.accountDao().deleteAll()
                database.categoryDao().deleteAll()
                database.ledgerDao().deleteAll()
                // 依赖顺序：ledger → account / category → recurring_rule → txn（先普通后 refund 关联）→ budget → voice_alias
                document.ledgers.forEach { database.ledgerDao().insert(it) }
                document.accounts.forEach { database.accountDao().insert(it) }
                document.categories.forEach { database.categoryDao().insert(it) }
                document.recurringRules.forEach { database.recurringRuleDao().insert(it) }
                val noReceipt: (TxnEntity) -> TxnEntity = { it.copy(receiptPath = null) }
                document.txns.filter { it.refundOfTxnId == null }.forEach { database.txnDao().insert(noReceipt(it)) }
                document.txns.filter { it.refundOfTxnId != null }.forEach { database.txnDao().insert(noReceipt(it)) }
                document.budgets.forEach { database.budgetDao().insert(it) }
                document.voiceAliases.forEach { database.voiceAliasDao().insert(it) }
            }
            receiptStore.clearAll()
            RestoreOutcome.Success
        } catch (_: Exception) {
            RestoreOutcome.Failure
        }
    }

    private suspend fun loadDocument(scope: ExportScope, ledgerFilter: Long?): BackupDocument {
        val ledgers = database.ledgerDao().getAllRows().filter { ledgerFilter == null || it.id == ledgerFilter }
        val ledgerIds = ledgers.map { it.id }.toSet()
        return BackupDocument(
            schemaVersion = BackupSchema.VERSION,
            appVersion = BuildConfig.VERSION_NAME,
            exportedAt = System.currentTimeMillis(),
            scope = scope.key,
            ledgers = ledgers,
            accounts = database.accountDao().getAllRows().filter { it.ledgerId in ledgerIds },
            // 分类与语音别名是全局共享数据，不归属单个账本：始终全量导出，恢复后历史统计不丢
            categories = database.categoryDao().getAllRows(),
            txns = database.txnDao().getAllRows().filter { it.ledgerId in ledgerIds },
            budgets = database.budgetDao().getAllRows().filter { it.ledgerId in ledgerIds },
            recurringRules = database.recurringRuleDao().getAllRows().filter { it.ledgerId in ledgerIds },
            voiceAliases = database.voiceAliasDao().getAllRows(),
        )
    }
}
