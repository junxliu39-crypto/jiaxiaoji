package com.iwip.qingci.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 加密备份（方案 6.12 `.qingci`）：文件头布局、PBKDF2 + AES-256-GCM 往返、错误密码与篡改检测。 */
class BackupCipherTest {

    private val password = "s3cret-密码".toCharArray()

    @Test
    fun encrypt_producesExpectedHeader_thenDecryptsRoundTrip() {
        val plain = """{"schemaVersion":1,"note":"午饭·¥35.50"}""".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCipher.encrypt(plain, password)

        // 文件头：magic("QCBK", 4) + 版本(1) + 盐(16) + nonce(12)
        assertEquals(BackupCipher.HEADER_BYTES, 33)
        assertTrue(encrypted.size > BackupCipher.HEADER_BYTES)
        assertEquals("QCBK", String(encrypted.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals(BackupCipher.FORMAT_VERSION.toByte(), encrypted[4])
        assertTrue(BackupCipher.isEncrypted(encrypted))
        // 密文不含明文
        assertFalse(String(encrypted, Charsets.ISO_8859_1).contains("schemaVersion"))

        assertTrue(BackupCipher.isEncrypted(encrypted))
        val decrypted = BackupCipher.decrypt(encrypted, password)
        assertNotNull(decrypted)
        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun wrongPassword_returnsNull() {
        val encrypted = BackupCipher.encrypt("hello".toByteArray(), password)
        assertNull(BackupCipher.decrypt(encrypted, "wrong-password".toCharArray()))
        assertNull(BackupCipher.decrypt(encrypted, CharArray(0)))
    }

    @Test
    fun tamperedCiphertextOrHeader_returnsNull() {
        val encrypted = BackupCipher.encrypt("important ledger data".toByteArray(), password)

        // 篡改密文末尾（GCM 认证失败）
        val tamperedBody = encrypted.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
        assertNull(BackupCipher.decrypt(tamperedBody, password))

        // 篡改盐（派生密钥变化）
        val tamperedSalt = encrypted.copyOf().also { it[5] = (it[5].toInt() xor 0x01).toByte() }
        assertNull(BackupCipher.decrypt(tamperedSalt, password))

        // 篡改 nonce
        val tamperedNonce = encrypted.copyOf().also { it[5 + BackupCipher.SALT_BYTES] = (it[5 + BackupCipher.SALT_BYTES].toInt() xor 0x01).toByte() }
        assertNull(BackupCipher.decrypt(tamperedNonce, password))

        // 不支持的格式版本
        val badVersion = encrypted.copyOf().also { it[4] = 2 }
        assertNull(BackupCipher.decrypt(badVersion, password))

        // 截断（缺少密文 / 认证标签）
        assertNull(BackupCipher.decrypt(encrypted.copyOf(BackupCipher.HEADER_BYTES), password))
        assertNull(BackupCipher.decrypt(encrypted.copyOf(encrypted.size - 1), password))
    }

    @Test
    fun randomSaltAndNonce_makeEachCiphertextUnique() {
        val plain = "same content".toByteArray()
        val first = BackupCipher.encrypt(plain, password)
        val second = BackupCipher.encrypt(plain, password)
        assertFalse(first.contentEquals(second))
        assertFalse(first.copyOfRange(5, 5 + BackupCipher.SALT_BYTES).contentEquals(second.copyOfRange(5, 5 + BackupCipher.SALT_BYTES)))
        assertArrayEquals(plain, BackupCipher.decrypt(first, password))
        assertArrayEquals(plain, BackupCipher.decrypt(second, password))
    }

    @Test
    fun plainOrMalformedBytes_areNotRecognizedAsEncrypted() {
        val json = """{"schemaVersion":1}""".toByteArray()
        assertFalse(BackupCipher.isEncrypted(json))
        assertNull(BackupCipher.decrypt(json, password))
        assertFalse(BackupCipher.isEncrypted(ByteArray(0)))
        assertFalse(BackupCipher.isEncrypted("QCBK".toByteArray()))
        // 仅 magic 但长度不足文件头
        assertFalse(BackupCipher.isEncrypted("QCBK".toByteArray() + ByteArray(10)))
    }

    @Test
    fun emptyPassword_isRejectedForEncrypt() {
        val failed = runCatching { BackupCipher.encrypt("x".toByteArray(), CharArray(0)) }
        assertTrue(failed.isFailure)
    }
}
