package com.iwip.qingci.data.db

import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 数据库已加密但密钥不可用（或数据库无法打开）：应用内无法解密，只能走「清空全部数据」的恢复路径。 */
class DatabaseUnavailableException(message: String = "数据库已加密且密钥不可用") : IllegalStateException(message)

/**
 * SQLCipher 原始库操作（方案 6.13）：只在重加密导出与启动校验时使用，不参与正常读写（正常读写走 Room）。
 * - [ensureLoaded] 幂等加载 `sqlcipher` native 库，首次调用前不得触碰 SQLCipher 类；
 * - [txnCount] 用指定口令打开数据库并返回 `txn` 表行数：既用于校验「口令 + 文件」是否匹配，也用于比对导出前后的行数；
 * - [exportTo] 用 `sqlcipher_export` 把 source 复制到 target（target 以 targetPassphrase 加密，空串表示明文）。
 * 口令均为 ASCII 字符串：明文为空串，加密库为 64 位十六进制口令（见 [com.iwip.qingci.domain.model.DbEncryptionRules]）。
 *
 * 说明：方案 6.13 写「在事务内完成数据库重加密」，SQLCipher 不支持把明文库就地重加密，
 * 官方做法是 `ATTACH 目标库 → SELECT sqlcipher_export(目标) → DETACH`；本实现导出到同目录临时库并校验行数，
 * 失败即删除临时库、保留原库，随后由下次启动原子替换文件，等价满足「失败回滚保持原库」的要求。
 */
@Singleton
class DatabaseRekeyer @Inject constructor() {

    /** 打开 [file]（口令 [passphrase]，明文用空串）并返回 `txn` 表行数；口令错误或文件非法时抛异常。 */
    fun txnCount(file: File, passphrase: String): Long {
        ensureLoaded()
        val db = open(file, passphrase)
        try {
            db.rawQuery("SELECT COUNT(*) FROM txn", null).use { cursor ->
                return if (cursor.moveToFirst()) cursor.getLong(0) else 0L
            }
        } finally {
            db.close()
        }
    }

    /**
     * 把 [source]（以 [sourcePassphrase] 打开）导出到 [target]（以 [targetPassphrase] 加密，空串为明文）。
     * 目标文件已存在时先删除；失败抛出异常，由调用方清理目标文件。
     */
    fun exportTo(source: File, sourcePassphrase: String, target: File, targetPassphrase: String) {
        ensureLoaded()
        DatabaseFiles.deleteQuietly(target)
        DatabaseFiles.deleteSidecars(target)
        val db = open(source, sourcePassphrase)
        try {
            db.rawExecSQL(
                "ATTACH DATABASE ${sqlLiteral(target.absolutePath)} AS exported KEY ${sqlLiteral(targetPassphrase)}",
            )
            db.rawExecSQL("SELECT sqlcipher_export('exported')")
            db.rawExecSQL("DETACH DATABASE exported")
        } finally {
            db.close()
        }
    }

    private fun open(file: File, passphrase: String): SQLiteDatabase =
        SQLiteDatabase.openDatabase(file.absolutePath, passphrase, null, SQLiteDatabase.OPEN_READWRITE, null)

    /** 单引号字面量转义（路径与口令中的单引号按 SQL 规则翻倍）。 */
    private fun sqlLiteral(value: String): String = "'" + value.replace("'", "''") + "'"

    companion object {
        @Volatile
        private var loaded = false

        /** 加载 SQLCipher native 库（幂等）。 */
        fun ensureLoaded() {
            if (loaded) return
            synchronized(this) {
                if (!loaded) {
                    System.loadLibrary("sqlcipher")
                    loaded = true
                }
            }
        }
    }
}
