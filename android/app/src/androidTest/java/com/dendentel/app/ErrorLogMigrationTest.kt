package com.dendentel.app

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.ErrorEvent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * DB v13 → v14（エラーログ・D-065）の移行と、[com.dendentel.app.data.ErrorDao] の動きを確かめる。
 * 架空のデータだけを使う。発信・送信はしない。
 */
@RunWith(AndroidJUnit4::class)
class ErrorLogMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration_13_14_test.db"

    @Before
    fun setUp() {
        context.deleteDatabase(name)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    /** v13 の形で作って、中身を 1 件入れる。 */
    private fun createV13(): SupportSQLiteDatabase {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `audit_events` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`at` INTEGER NOT NULL, `action` TEXT NOT NULL, `detail` TEXT NOT NULL)",
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }

    @Test
    fun addsTheErrorTableAndKeepsTheOldRecords() {
        createV13().use { db ->
            db.execSQL("INSERT INTO audit_events (at, action, detail) VALUES (1, '自動発信を開始', '20 件')")
            db.version = 13
        }

        AppDatabase.MIGRATION_13_14.let { migration ->
            val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(migration)
                .build()
            runBlocking {
                // 前からの記録が残っている
                assertEquals(1, room.audit().recent(10).size)
                assertEquals("自動発信を開始", room.audit().recent(10).first().action)

                // 新しい表が使える
                room.errors().insert(
                    ErrorEvent(where = "発信", level = "ERROR", message = "SecurityException", detail = "行1\n行2"),
                )
                val got = room.errors().recent(10)
                assertEquals(1, got.size)
                assertEquals("発信", got.first().where)
                assertEquals("行1\n行2", got.first().detail)
            }
            room.close()
        }
    }

    @Test
    fun keepsOnlyTheRecentOnesWhenPruning() {
        createV13().use { it.version = 13 }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_13_14)
            .build()
        runBlocking {
            val now = System.currentTimeMillis()
            val old = now - 40L * 24 * 60 * 60 * 1000
            room.errors().insert(ErrorEvent(at = old, where = "古い", message = "ふるい"))
            room.errors().insert(ErrorEvent(at = now, where = "新しい", message = "あたらしい"))
            room.errors().deleteBefore(now - 30L * 24 * 60 * 60 * 1000)
            val left = room.errors().recent(10)
            assertEquals(1, left.size)
            assertEquals("新しい", left.first().where)
        }
        room.close()
    }

    @Test
    fun returnsTheNewestFirst() {
        createV13().use { it.version = 13 }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_13_14)
            .build()
        runBlocking {
            room.errors().insert(ErrorEvent(at = 1_000, where = "さき", message = "a"))
            room.errors().insert(ErrorEvent(at = 2_000, where = "あと", message = "b"))
            assertEquals(listOf("あと", "さき"), room.errors().recent(10).map { it.where })
            assertTrue(room.errors().recent(1).size == 1)
        }
        room.close()
    }
}
