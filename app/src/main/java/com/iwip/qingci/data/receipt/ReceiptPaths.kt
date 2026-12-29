package com.iwip.qingci.data.receipt

import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * 收据文件的路径规则（方案 5.3 / 6.1）：数据库只存 `filesDir` 下的相对路径，
 * 形如 `receipts/2026-12/<uuid>.webp`；拍摄临时文件放 `cacheDir/receipts_tmp/`（不进库）。
 * 纯 Kotlin，便于 JVM 单测。
 */
object ReceiptPaths {
    const val DIR = "receipts"
    const val CAPTURE_DIR = "receipts_tmp"
    const val EXT = "webp"

    private val MONTH_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM")

    /** 生成相对路径；[fileName] 不含扩展名。 */
    fun relativePath(month: YearMonth, fileName: String): String =
        "$DIR/${month.format(MONTH_FORMAT)}/$fileName.$EXT"

    /** 仅接受 `receipts/` 开头、`.webp` 结尾且不含上跳段（`..`）的相对路径。 */
    fun isValid(relativePath: String?): Boolean =
        relativePath != null &&
            relativePath.startsWith("$DIR/") &&
            relativePath.endsWith(".$EXT") &&
            !relativePath.contains("..")
}
