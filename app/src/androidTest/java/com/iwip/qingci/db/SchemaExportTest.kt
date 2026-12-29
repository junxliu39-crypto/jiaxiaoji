package com.iwip.qingci.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 导出的 Room schema（M0 为 v1）是迁移测试的基础：app/build.gradle.kts 把 app/schemas 挂进 androidTest assets。
 * M1 起每次升版本：新增 Migration，并在此文档化 v(n) -> v(n+1) 的验证要点（使用 MigrationTestHelper）。
 */
@RunWith(AndroidJUnit4::class)
class SchemaExportTest {

    private val schemaAsset = "com.iwip.qingci.data.db.AppDatabase/1.json"

    private fun readSchema(): String {
        val context = InstrumentationRegistry.getInstrumentation().context
        return context.assets.open(schemaAsset).bufferedReader().use { it.readText() }
    }

    @Test
    fun exportedSchemaV1_existsAndContainsAllTables() {
        val json = readSchema()
        val tables = listOf("ledger", "account", "category", "txn", "budget", "recurring_rule", "voice_alias")
        tables.forEach { table ->
            assertTrue("schema v1 缺少表 $table", json.contains("\"$table\""))
        }
        assertTrue("schema v1 应为版本 1", Regex("\"version\"\\s*:\\s*1\\b").containsMatchIn(json))
    }

    @Test
    fun exportedSchemaV1_containsSpecialIndexDeclarations() {
        val json = readSchema()
        // 这两个索引在 schema 中以普通唯一索引登记（物理定义由 AppDatabase.CALLBACK 重建），
        // 详见 AppDatabase 注释；如未来迁移改名须同步更新此断言。
        assertTrue(json.contains("idx_txn_recurring_active"))
        assertTrue(json.contains("idx_budget_scope"))
        assertTrue(json.contains("idx_txn_stats"))
    }
}
