package com.iwip.qingci.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 应用锁 PIN 的 PBKDF2-HMAC-SHA256 哈希（方案 6.13）：不存明文。
 * 记录格式 `v1$迭代次数$盐$哈希`（盐与哈希为无填充 Base64）：盐 16 字节随机、派生 256 位。
 * 校验按记录内迭代次数重算并以常量时间比较；记录为空、版本不认识或格式非法一律视为不通过。
 */
object PinHasher {
    /** 默认迭代次数（≥ 10 万，与加密备份同一量级）。 */
    const val DEFAULT_ITERATIONS = 100_000

    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val SCHEME = "PBKDF2WithHmacSHA256"
    private const val VERSION = "v1"
    private const val MAX_ITERATIONS = 10_000_000
    private val encoder: Base64.Encoder = Base64.getEncoder().withoutPadding()
    private val decoder: Base64.Decoder = Base64.getDecoder()

    /** 生成新的 PIN 记录（每次随机 16 字节盐，同一 PIN 两次结果不同）。 */
    fun hash(
        pin: String,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): String {
        require(iterations >= 1) { "iterations must be positive" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val derived = derive(pin, salt, iterations)
        return buildString {
            append(VERSION).append('$')
            append(iterations).append('$')
            append(encoder.encodeToString(salt)).append('$')
            append(encoder.encodeToString(derived))
        }
    }

    /** 校验 PIN 是否与记录匹配；任何解析 / 算法异常均返回 false。 */
    fun verify(pin: String, record: String?): Boolean {
        val parsed = parse(record) ?: return false
        val candidate = runCatching { derive(pin, parsed.salt, parsed.iterations) }.getOrNull() ?: return false
        return MessageDigest.isEqual(candidate, parsed.hash)
    }

    /** 解析记录；版本不匹配、字段缺失、迭代次数越界或 Base64 非法返回 null。 */
    internal fun parse(record: String?): ParsedPin? {
        if (record.isNullOrBlank()) return null
        val parts = record.split('$')
        if (parts.size != 4 || parts[0] != VERSION) return null
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 1..MAX_ITERATIONS } ?: return null
        val salt = runCatching { decoder.decode(parts[2]) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val hash = runCatching { decoder.decode(parts[3]) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        return ParsedPin(iterations, salt, hash)
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(SCHEME).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    internal data class ParsedPin(
        val iterations: Int,
        val salt: ByteArray,
        val hash: ByteArray,
    )
}
