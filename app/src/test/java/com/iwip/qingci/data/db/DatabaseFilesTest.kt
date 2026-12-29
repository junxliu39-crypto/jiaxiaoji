package com.iwip.qingci.data.db

import com.iwip.qingci.domain.model.DbEncryptionRules
import com.iwip.qingci.domain.model.DbFileFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 数据库文件级操作（方案 6.13）：临时库命名、文件头检测、侧车文件清理与原子替换。 */
class DatabaseFilesTest {

    private val tempDir: File = Files.createTempDirectory("qingci-db-files").toFile()

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun dbFile(name: String = "qingci.db"): File = File(tempDir, name)

    private fun writePlain(file: File, extra: String = "payload") {
        file.parentFile?.mkdirs()
        file.outputStream().use { out ->
            out.write("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))
            out.write(extra.toByteArray(Charsets.UTF_8))
        }
    }

    private fun writeEncrypted(file: File) {
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(64) { (it * 5 + 1).toByte() })
    }

    private fun createSidecars(file: File): List<File> =
        DatabaseFiles.sidecarFiles(file).onEach { it.writeText("sidecar") }

    @Test
    fun tempFile_isSiblingWithFixedSuffix() {
        val db = dbFile()
        val temp = DatabaseFiles.tempFile(db)

        assertEquals(tempDir.absoluteFile, temp.parentFile)
        assertEquals("qingci.db.rekey.tmp", temp.name)
    }

    @Test
    fun sidecarFiles_listsWalShmAndJournal() {
        val db = dbFile()
        val names = DatabaseFiles.sidecarFiles(db).map { it.name }

        assertEquals(listOf("qingci.db-wal", "qingci.db-shm", "qingci.db-journal"), names)
    }

    @Test
    fun detectFormat_handlesMissingEmptyPlainAndEncrypted() {
        val missing = dbFile("missing.db")
        assertEquals(DbFileFormat.MISSING, DatabaseFiles.detectFormat(missing))

        val empty = dbFile("empty.db").apply { writeBytes(ByteArray(0)) }
        assertEquals(DbFileFormat.MISSING, DatabaseFiles.detectFormat(empty))

        val plain = dbFile("plain.db").also { writePlain(it) }
        assertEquals(DbFileFormat.PLAIN, DatabaseFiles.detectFormat(plain))

        val encrypted = dbFile("encrypted.db").also { writeEncrypted(it) }
        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(encrypted))
    }

    @Test
    fun deleteDatabaseFiles_removesMainAndSidecars_butKeepsTemp() {
        val db = dbFile().also { writePlain(it) }
        val sidecars = createSidecars(db)
        val temp = DatabaseFiles.tempFile(db).also { writeEncrypted(it) }

        DatabaseFiles.deleteDatabaseFiles(db)

        assertFalse(db.exists())
        assertTrue(sidecars.none { it.exists() })
        assertTrue(temp.isFile)
    }

    @Test
    fun deleteDatabaseAndTemp_removesEverything() {
        val db = dbFile().also { writePlain(it) }
        createSidecars(db)
        val temp = DatabaseFiles.tempFile(db).also { writeEncrypted(it) }

        DatabaseFiles.deleteDatabaseAndTemp(db)

        assertFalse(db.exists())
        assertTrue(DatabaseFiles.sidecarFiles(db).none { it.exists() })
        assertFalse(temp.exists())
    }

    @Test
    fun deleteSidecars_keepsMainDatabase() {
        val db = dbFile().also { writePlain(it) }
        createSidecars(db)

        DatabaseFiles.deleteSidecars(db)

        assertTrue(db.isFile)
        assertTrue(DatabaseFiles.sidecarFiles(db).none { it.exists() })
    }

    @Test
    fun replaceWith_swapsContentAndDropsOldSidecars() {
        val db = dbFile().also { writePlain(it, "old") }
        val sidecars = createSidecars(db)
        val temp = DatabaseFiles.tempFile(db).also { writeEncrypted(it) }
        val expected = temp.readBytes()

        DatabaseFiles.replaceWith(temp, db)

        assertFalse(temp.exists())
        assertTrue(db.isFile)
        assertTrue(expected.contentEquals(db.readBytes()))
        // 旧格式的 WAL / SHM / 回滚日志必须一并清除，避免与新库混用
        assertEquals(DbFileFormat.ENCRYPTED, DatabaseFiles.detectFormat(db))
        assertTrue(sidecars.none { it.exists() })
    }

    @Test
    fun replaceWith_createsTargetWhenMissing() {
        val db = dbFile()
        val temp = DatabaseFiles.tempFile(db).also { writeEncrypted(it) }
        val expected = temp.readBytes()

        DatabaseFiles.replaceWith(temp, db)

        assertTrue(db.isFile)
        assertTrue(expected.contentEquals(db.readBytes()))
        assertFalse(temp.exists())
    }

    @Test
    fun deleteQuietly_ignoresMissingFile() {
        DatabaseFiles.deleteQuietly(dbFile("nope.db"))
        DatabaseFiles.deleteSidecars(dbFile("nope.db"))
    }

    @Test
    fun headerConstant_matchesSqliteMagic() {
        val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        assertTrue(DbEncryptionRules.isPlainSqliteHeader(header))
    }
}
