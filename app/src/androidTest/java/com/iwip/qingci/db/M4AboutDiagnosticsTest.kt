package com.iwip.qingci.db

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iwip.qingci.data.db.AppDatabase
import com.iwip.qingci.data.db.DatabaseDiagnostics
import com.iwip.qingci.data.db.DatabaseFiles
import com.iwip.qingci.domain.model.IntegrityOutcome
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * M4 关于页诊断设备测试（真实 Room + 本机文件）：
 * `PRAGMA integrity_check`、`REINDEX`、数据库与收据体积统计。
 */
@RunWith(AndroidJUnit4::class)
class M4AboutDiagnosticsTest {

    private lateinit var db: AppDatabase
    private lateinit var diagnostics: DatabaseDiagnostics
    private lateinit var dbFile: File

    @Before
    fun setUp() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        // 将 Room 数据库文件重定向到 cacheDir，避免触碰应用真实数据库
        val context = object : ContextWrapper(base) {
            override fun getDatabasePath(name: String?): File = File(cacheDir, "m4_diag_$name")
        }
        dbFile = context.getDatabasePath(AppDatabase.NAME)
        DatabaseFiles.deleteDatabaseAndTemp(dbFile)
        db = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addCallback(AppDatabase.CALLBACK)
            .allowMainThreadQueries()
            .build()
        diagnostics = DatabaseDiagnostics({ db }, context)
    }

    @After
    fun tearDown() {
        db.close()
        DatabaseFiles.deleteDatabaseAndTemp(dbFile)
    }

    @Test
    fun integrityCheck_passesOnFreshDatabase() = runBlocking {
        assertEquals(IntegrityOutcome.Ok, diagnostics.integrityCheck())
    }

    @Test
    fun reindex_keepsDatabaseHealthy() = runBlocking {
        assertTrue(diagnostics.reindex())
        assertEquals(IntegrityOutcome.Ok, diagnostics.integrityCheck())
    }

    @Test
    fun sizeReport_reflectsDatabaseFileAndTxnCount() = runBlocking {
        val report = diagnostics.sizeReport()
        assertTrue(report.dbBytes > 0L)
        assertEquals(db.txnDao().count(), report.txnCount)
        assertEquals(report.dbBytes + report.sidecarBytes + report.tempBytes + report.receiptsBytes, report.totalBytes)
        assertTrue(report.receiptFiles >= 0)
    }
}
