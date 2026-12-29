package com.iwip.qingci.domain.model

/** 数据库打开模式（方案 6.13）：由 [DbEncryptionRules.planOpen] 依文件头与密钥可得性决定。 */
enum class DbCryptoMode {
    /** 明文 SQLite 数据库 */
    PLAIN,

    /** SQLCipher 加密数据库（密钥可用） */
    ENCRYPTED,

    /** 数据库文件已加密但密钥不可用（换机迁移 / 系统密钥库重置 / 文件损坏），应用内无法解密 */
    UNRECOVERABLE,
}

/** 数据库文件格式（只看文件头前 16 字节，不解析内容）。 */
enum class DbFileFormat {
    /** 文件不存在或为空 */
    MISSING,

    /** 标准 SQLite 明文文件（`SQLite format 3\0` 开头） */
    PLAIN,

    /** 非明文 SQLite 头（SQLCipher 加密库前 16 字节为随机盐） */
    ENCRYPTED,
}

/**
 * 待收尾的数据库重加密动作（存 DataStore）：重加密的导出与校验在设置页完成并写入本标记，
 * 进程退出后于下次启动、打开数据库之前先完成文件替换，再按新状态打开。
 */
enum class DbRekeyPending(val key: String) {
    ENABLE("enable"),
    DISABLE("disable"),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): DbRekeyPending? = key?.let(byKey::get)
    }
}

/** 清空全部数据的结果（方案 6.16）：加密状态下数据库文件被直接删除，需要退出并重新打开应用。 */
enum class ClearAllDataResult {
    /** 已在单事务内清空并重置设置，可直接重建页面回到首次引导 */
    CLEARED,

    /** 已清空并删除数据库文件 / 重置设置，调用方应退出进程，下次启动按全新安装进入引导 */
    CLEARED_NEED_RESTART,

    /** 失败，数据保持不变 */
    FAILED,
}

/**
 * 数据库加密纯规则（方案 6.13，纯 JVM 便于单测）：
 * - 需先开启应用锁才能开启数据库加密（PIN 作为开关凭证，也是「忘记 PIN 只能清空全部数据」的前提）；
 * - 数据库加密开启期间禁止关闭应用锁，需先关闭数据库加密；
 * - 数据库密钥为 256 位随机数，以 64 位小写十六进制字符串作为 SQLCipher 口令（全 ASCII，避免字符集歧义）；
 * - 文件格式只看文件头：明文 SQLite 以 `SQLite format 3\0` 开头，加密库前 16 字节为随机盐；
 * - 切换采用「导出到临时库 + 校验 → 写待切换标记 → 退出进程 → 下次启动原子替换文件」，
 *   任何一步失败都保留原数据库与原来的开关状态。
 */
object DbEncryptionRules {
    const val KEY_BYTES = 32
    const val PASSPHRASE_LENGTH = 64
    const val HEADER_BYTES = 16
    private const val SQLITE_HEADER = "SQLite format 3\u0000"

    /** 32 字节密钥 → 64 位小写十六进制口令。 */
    fun passphraseOf(key: ByteArray): String {
        require(key.size == KEY_BYTES) { "数据库密钥必须为 $KEY_BYTES 字节" }
        return buildString(PASSPHRASE_LENGTH) {
            key.forEach { byte ->
                val value = byte.toInt() and 0xFF
                append(HEX[value ushr 4])
                append(HEX[value and 0x0F])
            }
        }
    }

    /** 口令 → 32 字节密钥；长度或字符非法返回 null。 */
    fun keyOf(passphrase: String): ByteArray? {
        if (passphrase.length != PASSPHRASE_LENGTH) return null
        val out = ByteArray(KEY_BYTES)
        for (index in 0 until KEY_BYTES) {
            val high = hexValue(passphrase[index * 2])
            val low = hexValue(passphrase[index * 2 + 1])
            if (high < 0 || low < 0) return null
            out[index] = ((high shl 4) or low).toByte()
        }
        return out
    }

    /** 文件头前 16 字节是否为明文 SQLite 文件头。 */
    fun isPlainSqliteHeader(header: ByteArray): Boolean {
        val expected = SQLITE_HEADER.toByteArray(Charsets.US_ASCII)
        if (header.size < expected.size) return false
        return expected.indices.all { header[it] == expected[it] }
    }

    /**
     * 由文件头与文件长度判断格式：不存在 / 空文件 → [DbFileFormat.MISSING]；
     * 标准 SQLite 头 → [DbFileFormat.PLAIN]；其余非空内容 → [DbFileFormat.ENCRYPTED]。
     */
    fun detectFormat(header: ByteArray?, length: Long): DbFileFormat = when {
        header == null || length <= 0L || header.isEmpty() -> DbFileFormat.MISSING
        isPlainSqliteHeader(header) -> DbFileFormat.PLAIN
        else -> DbFileFormat.ENCRYPTED
    }

    /**
     * 决定打开方式：
     * - 文件缺失：有可用加密配置 → 按加密库新建（全新加密库），否则按明文新建；
     * - 明文文件：始终按明文打开（开关为开时视为上次开启未完成，由调用方把开关回写为关）；
     * - 加密文件：密钥可用 → 加密打开，否则 [DbCryptoMode.UNRECOVERABLE]。
     *
     * [hasKey]：DataStore 中加密开关为开且密钥封装记录可成功解封。
     */
    fun planOpen(format: DbFileFormat, hasKey: Boolean): DbCryptoMode = when (format) {
        DbFileFormat.MISSING -> if (hasKey) DbCryptoMode.ENCRYPTED else DbCryptoMode.PLAIN
        DbFileFormat.PLAIN -> DbCryptoMode.PLAIN
        DbFileFormat.ENCRYPTED -> if (hasKey) DbCryptoMode.ENCRYPTED else DbCryptoMode.UNRECOVERABLE
    }

    /** 能否开启数据库加密：必须已开启应用锁。 */
    fun canEnableEncryption(appLockEnabled: Boolean): Boolean = appLockEnabled

    /** 能否关闭应用锁：数据库加密开启时禁止（需先关闭数据库加密）。 */
    fun canDisableAppLock(databaseEncrypted: Boolean): Boolean = !databaseEncrypted

    private const val HEX = "0123456789abcdef"

    private fun hexValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}

/**
 * 数据库密钥封装记录格式（纯 JVM，便于单测）：`v1:<iv 的 Base64>:<密文的 Base64>`（无填充）。
 * 由 Android Keystore 中不可导出的 AES-256-GCM 密钥封装 32 字节数据库密钥：
 * iv 12 字节、密文 48 字节（32 字节密钥 + 16 字节认证标签）；任何解析失败都返回 null。
 */
object DbKeyEnvelope {
    private const val VERSION = "v1"
    private val encoder = java.util.Base64.getEncoder().withoutPadding()
    private val decoder = java.util.Base64.getDecoder()

    fun encode(iv: ByteArray, ciphertext: ByteArray): String =
        "$VERSION:${encoder.encodeToString(iv)}:${encoder.encodeToString(ciphertext)}"

    data class Decoded(val iv: ByteArray, val ciphertext: ByteArray)

    fun decode(blob: String?): Decoded? {
        if (blob.isNullOrBlank()) return null
        val parts = blob.split(':')
        if (parts.size != 3 || parts[0] != VERSION) return null
        val iv = runCatching { decoder.decode(parts[1]) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val ciphertext = runCatching { decoder.decode(parts[2]) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        return Decoded(iv, ciphertext)
    }
}
