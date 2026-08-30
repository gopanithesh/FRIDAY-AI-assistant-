package com.personal.assistant.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import com.personal.assistant.di.MIGRATION_1_2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy

class MigrationTest {

    @Test
    fun testMigration1To2CreatesConversationsTable() {
        val executedQueries = mutableListOf<String>()

        // Create a dynamic proxy for SupportSQLiteDatabase to record all SQL commands executed by the migration
        val handler = InvocationHandler { _, method: Method, args: Array<out Any>? ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedQueries.add(args[0] as String)
            }
            null
        }

        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
            handler
        ) as SupportSQLiteDatabase

        // Execute the real migration
        MIGRATION_1_2.migrate(dbProxy)

        // Verify that MIGRATION_1_2 executed the CREATE TABLE IF NOT EXISTS conversations query
        assertEquals(1, executedQueries.size)
        val sql = executedQueries[0].lowercase()

        assertTrue("Must create conversations table", sql.contains("create table if not exists conversations"))
        assertTrue("Must have id primary key", sql.contains("id text primary key not null"))
        assertTrue("Must have title", sql.contains("title text not null"))
        assertTrue("Must have createdAt", sql.contains("createdat integer not null"))
        assertTrue("Must have updatedAt", sql.contains("updatedat integer not null"))
        assertTrue("Must have previewSnippet", sql.contains("previewsnippet text"))
    }
}
