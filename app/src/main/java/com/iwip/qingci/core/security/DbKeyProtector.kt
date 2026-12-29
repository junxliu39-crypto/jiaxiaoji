package com.iwip.qingci.core.security

/**
 * 数据库密钥保护器（方案 6.13）：把随机生成的 256 位数据库密钥封装成可写入 DataStore 的字符串，
 * 以及从未知来源的记录中解封。生产实现为 Android Keystore 的 AES-256-GCM（密钥不可导出、不出安全硬件）。
 */
interface DbKeyProtector {
    /** 封装密钥；失败抛 [DbKeyProtectionException]。 */
    @Throws(DbKeyProtectionException::class)
    fun wrap(key: ByteArray): String

    /** 解封密钥；记录格式错误、Keystore 密钥缺失或认证标签不匹配时抛 [DbKeyProtectionException]。 */
    @Throws(DbKeyProtectionException::class)
    fun unwrap(blob: String): ByteArray
}

/** 数据库密钥封装 / 解封失败。 */
class DbKeyProtectionException(message: String, cause: Throwable? = null) : Exception(message, cause)
