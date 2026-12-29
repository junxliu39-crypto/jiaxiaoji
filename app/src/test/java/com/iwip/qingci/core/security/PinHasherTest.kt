package com.iwip.qingci.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用锁 PIN 哈希（方案 6.13）：PBKDF2-HMAC-SHA256、随机盐、记录格式版本化与常量时间比对。
 * 多数用例使用 1,000 次迭代（迭代次数写在记录内，校验按记录重算）以保持单测快速；
 * 另单独断言生产默认迭代次数 ≥ 10 万。
 */
class PinHasherTest {

    private val fastIterations = 1_000

    @Test
    fun defaultIterationsAtLeastOneHundredThousand() {
        assertTrue(PinHasher.DEFAULT_ITERATIONS >= 100_000)
        val record = PinHasher.hash("123456")
        val parsed = PinHasher.parse(record)
        assertNotNull(parsed)
        assertEquals(PinHasher.DEFAULT_ITERATIONS, parsed!!.iterations)
        assertTrue(PinHasher.verify("123456", record))
    }

    @Test
    fun hash_recordIsVersionedAndDoesNotContainPin() {
        val record = PinHasher.hash("123456", iterations = fastIterations)
        val parts = record.split('$')
        assertEquals(4, parts.size)
        assertEquals("v1", parts[0])
        assertEquals("1000", parts[1])
        assertTrue(parts[2].isNotBlank())
        assertTrue(parts[3].isNotBlank())
        assertFalse(record.contains("123456"))
        val parsed = PinHasher.parse(record)!!
        assertEquals(16, parsed.salt.size)
        assertEquals(32, parsed.hash.size)
    }

    @Test
    fun hash_samePinTwiceUsesDifferentSalts() {
        val first = PinHasher.hash("123456", iterations = fastIterations)
        val second = PinHasher.hash("123456", iterations = fastIterations)
        assertNotEquals(first, second)
        assertTrue(PinHasher.verify("123456", first))
        assertTrue(PinHasher.verify("123456", second))
    }

    @Test
    fun verify_acceptsCorrectPinAndRejectsWrongPin() {
        val record = PinHasher.hash("123456", iterations = fastIterations)
        assertTrue(PinHasher.verify("123456", record))
        assertFalse(PinHasher.verify("123457", record))
        assertFalse(PinHasher.verify("", record))
        assertFalse(PinHasher.verify("1234567", record))
    }

    @Test
    fun verify_usesIterationsFromRecord() {
        val record = PinHasher.hash("654321", iterations = fastIterations)
        assertTrue(PinHasher.verify("654321", record))
        // 篡改记录中的迭代次数：按新迭代次数重算必然不匹配
        val tampered = record.replaceFirst("${'$'}1000${'$'}", "${'$'}2000${'$'}")
        assertFalse(PinHasher.verify("654321", tampered))
    }

    @Test
    fun verify_rejectsTamperedHash() {
        val record = PinHasher.hash("123456", iterations = fastIterations)
        val parts = record.split('$')
        val digest = parts[3]
        val flipped = (if (digest[0] == 'A') 'B' else 'A') + digest.substring(1)
        val tampered = listOf(parts[0], parts[1], parts[2], flipped).joinToString("$")
        assertFalse(PinHasher.verify("123456", tampered))
    }

    @Test
    fun verify_rejectsBlankOrMalformedRecords() {
        assertFalse(PinHasher.verify("123456", null))
        assertFalse(PinHasher.verify("123456", ""))
        assertFalse(PinHasher.verify("123456", "   "))
        assertFalse(PinHasher.verify("123456", "123456"))
        assertFalse(PinHasher.verify("123456", "v2\$1000\$AAAA\$BBBB"))
        assertFalse(PinHasher.verify("123456", "v1\$0\$AAAA\$BBBB"))
        assertFalse(PinHasher.verify("123456", "v1\$1000\$!!!\$BBBB"))
        assertFalse(PinHasher.verify("123456", "v1\$1000\$AAAA"))
        assertFalse(PinHasher.verify("123456", "v1\$99999999\$AAAA\$BBBB"))
    }
}
