package com.iwip.qingci.data.backup

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 备份加密（方案 6.12 / `.qingci` 格式）：
 * - 密钥派生：PBKDF2-HMAC-SHA256，[ITERATIONS] 次迭代，16 字节随机盐，输出 256 位密钥；
 * - 加密：AES-256-GCM，12 字节随机 nonce，128 位认证标签；
 * - 文件布局（明文头 + 密文）：`magic("QCBK", 4) + 格式版本(1) + 盐(16) + nonce(12) + 密文(含标签)`；
 * - 解密失败（密码错误、密文被篡改、文件头损坏、格式版本不识别）统一返回 null，
 *   由调用方提示「密码错误或文件已损坏」，不区分原因以避免泄露信息。
 *
 * 纯 JVM 实现（javax.crypto），JVM 单测与设备测试均可直接验证。
 */
object BackupCipher {
    const val MAGIC = "QCBK"
    const val FORMAT_VERSION = 1
    const val SALT_BYTES = 16
    const val NONCE_BYTES = 12
    const val ITERATIONS = 120_000
    const val KEY_BITS = 256
    const val GCM_TAG_BITS = 128
    const val HEADER_BYTES = 4 + 1 + SALT_BYTES + NONCE_BYTES

    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"

    /** 文件头是否为本应用的加密备份（前 4 字节为 magic 且长度足够）。 */
    fun isEncrypted(file: ByteArray): Boolean {
        if (file.size < HEADER_BYTES) return false
        val magic = MAGIC.toByteArray(Charsets.US_ASCII)
        return magic.indices.all { file[it] == magic[it] }
    }

    /** 加密为 `.qingci` 字节。 */
    fun encrypt(plain: ByteArray, password: CharArray, random: SecureRandom = SecureRandom()): ByteArray {
        require(password.isNotEmpty()) { "密码不能为空" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        val cipherText = cipher.doFinal(plain)
        return ByteArray(HEADER_BYTES + cipherText.size).also { out ->
            MAGIC.toByteArray(Charsets.US_ASCII).copyInto(out, 0)
            out[4] = FORMAT_VERSION.toByte()
            salt.copyInto(out, 5)
            nonce.copyInto(out, 5 + SALT_BYTES)
            cipherText.copyInto(out, HEADER_BYTES)
        }
    }

    /** 解密 `.qingci` 字节；失败返回 null（密码错误、被篡改、文件损坏或不识别的格式版本）。 */
    fun decrypt(file: ByteArray, password: CharArray): ByteArray? {
        if (!isEncrypted(file)) return null
        if (password.isEmpty()) return null
        if ((file[4].toInt() and 0xFF) != FORMAT_VERSION) return null
        val salt = file.copyOfRange(5, 5 + SALT_BYTES)
        val nonce = file.copyOfRange(5 + SALT_BYTES, HEADER_BYTES)
        val cipherText = file.copyOfRange(HEADER_BYTES, file.size)
        if (cipherText.isEmpty()) return null
        return try {
            val key = deriveKey(password, salt)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.doFinal(cipherText)
        } catch (_: Exception) {
            null
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        return try {
            val keyBytes = SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
