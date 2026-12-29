package com.iwip.qingci.domain.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 数据库加密纯规则（方案 6.13）：口令往返、文件头判定、打开方式、开关约束与密钥封装记录格式。 */
class DbEncryptionRulesTest {

    @Test
    fun passphraseOf_roundTripsThroughKeyOf() {
        val key = ByteArray(DbEncryptionRules.KEY_BYTES) { (it * 7 + 3).toByte() }

        val passphrase = DbEncryptionRules.passphraseOf(key)

        assertEquals(DbEncryptionRules.PASSPHRASE_LENGTH, passphrase.length)
        assertTrue(passphrase.matches(Regex("[0-9a-f]{64}")))
        assertArrayEquals(key, DbEncryptionRules.keyOf(passphrase))
    }

    @Test
    fun passphraseOf_handlesAllZeroAndAllOnes() {
        val zeros = ByteArray(DbEncryptionRules.KEY_BYTES)
        assertEquals("0".repeat(64), DbEncryptionRules.passphraseOf(zeros))
        assertArrayEquals(zeros, DbEncryptionRules.keyOf("0".repeat(64)))

        val ones = ByteArray(DbEncryptionRules.KEY_BYTES) { 0xFF.toByte() }
        assertEquals("f".repeat(64), DbEncryptionRules.passphraseOf(ones))
        assertArrayEquals(ones, DbEncryptionRules.keyOf("f".repeat(64)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun passphraseOf_rejectsShortKey() {
        DbEncryptionRules.passphraseOf(ByteArray(DbEncryptionRules.KEY_BYTES - 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun passphraseOf_rejectsLongKey() {
        DbEncryptionRules.passphraseOf(ByteArray(DbEncryptionRules.KEY_BYTES + 1))
    }

    @Test
    fun keyOf_rejectsInvalidPassphrase() {
        assertNull(DbEncryptionRules.keyOf(""))
        assertNull(DbEncryptionRules.keyOf("0".repeat(63)))
        assertNull(DbEncryptionRules.keyOf("0".repeat(65)))
        assertNull(DbEncryptionRules.keyOf("z".repeat(64)))
        assertNull(DbEncryptionRules.keyOf("0".repeat(62) + "g0"))
    }

    @Test
    fun isPlainSqliteHeader_matchesOnlyStandardHeader() {
        val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        assertEquals(16, header.size)

        assertTrue(DbEncryptionRules.isPlainSqliteHeader(header))
        assertFalse(DbEncryptionRules.isPlainSqliteHeader(header.copyOf(15)))
        assertFalse(DbEncryptionRules.isPlainSqliteHeader(ByteArray(16)))
        assertFalse(DbEncryptionRules.isPlainSqliteHeader(ByteArray(0)))
        // SQLCipher 加密库前 16 字节为随机盐
        assertFalse(DbEncryptionRules.isPlainSqliteHeader(ByteArray(16) { (it + 1).toByte() }))
    }

    @Test
    fun detectFormat_distinguishesMissingPlainAndEncrypted() {
        val plain = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        assertEquals(DbFileFormat.MISSING, DbEncryptionRules.detectFormat(null, 0L))
        assertEquals(DbFileFormat.MISSING, DbEncryptionRules.detectFormat(ByteArray(0), 0L))
        assertEquals(DbFileFormat.MISSING, DbEncryptionRules.detectFormat(plain, 0L))
        assertEquals(DbFileFormat.PLAIN, DbEncryptionRules.detectFormat(plain, 4096L))
        assertEquals(DbFileFormat.ENCRYPTED, DbEncryptionRules.detectFormat(ByteArray(16) { 7 }, 4096L))
    }

    @Test
    fun planOpen_coversAllBranches() {
        assertEquals(DbCryptoMode.PLAIN, DbEncryptionRules.planOpen(DbFileFormat.MISSING, hasKey = false))
        assertEquals(DbCryptoMode.ENCRYPTED, DbEncryptionRules.planOpen(DbFileFormat.MISSING, hasKey = true))
        assertEquals(DbCryptoMode.PLAIN, DbEncryptionRules.planOpen(DbFileFormat.PLAIN, hasKey = false))
        assertEquals(DbCryptoMode.PLAIN, DbEncryptionRules.planOpen(DbFileFormat.PLAIN, hasKey = true))
        assertEquals(
            DbCryptoMode.UNRECOVERABLE,
            DbEncryptionRules.planOpen(DbFileFormat.ENCRYPTED, hasKey = false),
        )
        assertEquals(DbCryptoMode.ENCRYPTED, DbEncryptionRules.planOpen(DbFileFormat.ENCRYPTED, hasKey = true))
    }

    @Test
    fun switchConstraints_requireAppLockAndBlockDisablingIt() {
        assertFalse(DbEncryptionRules.canEnableEncryption(appLockEnabled = false))
        assertTrue(DbEncryptionRules.canEnableEncryption(appLockEnabled = true))
        assertTrue(DbEncryptionRules.canDisableAppLock(databaseEncrypted = false))
        assertFalse(DbEncryptionRules.canDisableAppLock(databaseEncrypted = true))
    }

    @Test
    fun rekeyPending_mapsKeysAndIgnoresUnknown() {
        assertEquals(DbRekeyPending.ENABLE, DbRekeyPending.fromKey("enable"))
        assertEquals(DbRekeyPending.DISABLE, DbRekeyPending.fromKey("disable"))
        assertNull(DbRekeyPending.fromKey(null))
        assertNull(DbRekeyPending.fromKey(""))
        assertNull(DbRekeyPending.fromKey("other"))
    }

    @Test
    fun keyEnvelope_roundTripsIvAndCiphertext() {
        val iv = ByteArray(12) { (it + 1).toByte() }
        val ciphertext = ByteArray(48) { (it * 3).toByte() }

        val blob = DbKeyEnvelope.encode(iv, ciphertext)

        assertTrue(blob.startsWith("v1:"))
        assertEquals(3, blob.split(':').size)
        val decoded = DbKeyEnvelope.decode(blob)
        assertNotNull(decoded)
        assertArrayEquals(iv, decoded!!.iv)
        assertArrayEquals(ciphertext, decoded.ciphertext)
    }

    @Test
    fun keyEnvelope_rejectsMalformedRecords() {
        assertNull(DbKeyEnvelope.decode(null))
        assertNull(DbKeyEnvelope.decode(""))
        assertNull(DbKeyEnvelope.decode("   "))
        assertNull(DbKeyEnvelope.decode("v1:only"))
        assertNull(DbKeyEnvelope.decode("v2:AAAA:BBBB"))
        assertNull(DbKeyEnvelope.decode("v1::"))
        assertNull(DbKeyEnvelope.decode("v1:@@@:@@@"))
        assertNull(DbKeyEnvelope.decode("v1:AAAA:"))
        assertNull(DbKeyEnvelope.decode("v1::BBBB"))
    }
}
