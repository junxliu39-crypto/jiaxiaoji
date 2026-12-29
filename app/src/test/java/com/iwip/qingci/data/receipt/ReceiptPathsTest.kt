package com.iwip.qingci.data.receipt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** 收据相对路径规则（方案 5.3）：receipts/yyyy-MM/<uuid>.webp，拒绝越权路径与非 WebP。 */
class ReceiptPathsTest {

    @Test
    fun relativePath_usesYearMonthDirectoryAndWebp() {
        assertEquals(
            "receipts/2026-12/abc.webp",
            ReceiptPaths.relativePath(YearMonth.of(2026, 12), "abc"),
        )
    }

    @Test
    fun relativePath_padsSingleDigitMonth() {
        assertEquals(
            "receipts/2026-01/x.webp",
            ReceiptPaths.relativePath(YearMonth.of(2026, 1), "x"),
        )
        assertEquals(
            "receipts/2026-09/x.webp",
            ReceiptPaths.relativePath(YearMonth.of(2026, 9), "x"),
        )
    }

    @Test
    fun isValid_acceptsOnlyOwnReceiptsWebp() {
        assertTrue(ReceiptPaths.isValid("receipts/2026-12/a.webp"))
        assertFalse(ReceiptPaths.isValid(null))
        assertFalse(ReceiptPaths.isValid(""))
        assertFalse(ReceiptPaths.isValid("receipts/2026-12/a.jpg"))
        assertFalse(ReceiptPaths.isValid("other/2026-12/a.webp"))
        assertFalse(ReceiptPaths.isValid("receipts/../secret.webp"))
        assertFalse(ReceiptPaths.isValid("receipts/2026-12/a.webp.bak"))
    }
}
