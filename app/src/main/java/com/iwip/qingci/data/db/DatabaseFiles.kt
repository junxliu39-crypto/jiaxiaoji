package com.iwip.qingci.data.db

import com.iwip.qingci.domain.model.DbEncryptionRules
import com.iwip.qingci.domain.model.DbFileFormat
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 数据库文件级操作（方案 6.13，纯 JVM 便于单测）：只做文件头检测、侧车文件清理、原子替换，
 * 不打开数据库、不依赖 SQLCipher：
 * - 数据库文件旁可能带有 `-wal` / `-shm` / `-journal`，替换或删除主库时必须一并处理，避免新旧格式混用；
 * - 替换使用同目录 `Files.move(..., ATOMIC_MOVE)`（rename(2) 语义：目标要么是旧文件、要么是新文件），
 *   不支持原子移动时退回「替换目标」的普通移动。
 */
object DatabaseFiles {

    /** 重加密临时库文件名：与主库同目录，固定名（同一时刻只允许一个待收尾的切换）。 */
    fun tempFile(dbFile: File): File = File(dbFile.absoluteFile.parentFile, dbFile.name + ".rekey.tmp")

    /** 主库的 SQLite 侧车文件（WAL 日志、共享内存索引、回滚日志）。 */
    fun sidecarFiles(dbFile: File): List<File> = listOf(
        File(dbFile.path + "-wal"),
        File(dbFile.path + "-shm"),
        File(dbFile.path + "-journal"),
    )

    /** 读取数据库文件格式（只看前 16 字节文件头）；读不到文件头按 [DbFileFormat.MISSING] 处理。 */
    fun detectFormat(dbFile: File): DbFileFormat {
        if (!dbFile.isFile) return DbFileFormat.MISSING
        val length = dbFile.length()
        if (length <= 0L) return DbFileFormat.MISSING
        val header = runCatching {
            dbFile.inputStream().use { input ->
                val buffer = ByteArray(DbEncryptionRules.HEADER_BYTES)
                val read = input.read(buffer)
                if (read <= 0) ByteArray(0) else buffer.copyOf(read)
            }
        }.getOrNull() ?: return DbFileFormat.MISSING
        return DbEncryptionRules.detectFormat(header, length)
    }

    /** 删除主库与全部侧车文件（逐个尝试，文件不存在忽略；不处理临时库，替换流程需保留它）。 */
    fun deleteDatabaseFiles(dbFile: File) {
        deleteFile(dbFile)
        sidecarFiles(dbFile).forEach(::deleteQuietly)
    }

    /** 删除主库、全部侧车文件与重加密临时库（清空全部数据时使用）。 */
    fun deleteDatabaseAndTemp(dbFile: File) {
        deleteDatabaseFiles(dbFile)
        deleteQuietly(tempFile(dbFile))
    }

    /** 只删除侧车文件（替换主库前清理旧格式的 WAL / SHM / 回滚日志）。 */
    fun deleteSidecars(dbFile: File) {
        sidecarFiles(dbFile).forEach(::deleteQuietly)
    }

    /**
     * 用临时库替换主库：先原子替换主库（失败时原主库与侧车保持不动），成功后再删除旧格式的侧车文件。
     * 调用方须保证此时没有打开的主库连接。
     */
    fun replaceWith(temp: File, target: File) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        sidecarFiles(target).forEach(::deleteQuietly)
    }

    /** 删除文件，不存在或删除失败时忽略（失败由后续存在性校验兜底）。 */
    fun deleteQuietly(file: File) {
        runCatching { if (file.exists()) file.delete() }
    }

    /** 删除主库文件本身（侧车由调用方处理）；不存在时忽略。 */
    fun deleteFile(file: File) {
        deleteQuietly(file)
    }
}
