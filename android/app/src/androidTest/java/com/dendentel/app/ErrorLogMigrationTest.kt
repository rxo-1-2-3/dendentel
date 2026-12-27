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
 *
 * 移行そのものは Room を通さず生の SQL で確かめる（既存の `CallbackMigrationTest` と同じやり方）。
 * Room を開くと全部の表の形を見に行くので、ここで作った一部だけの DB では通らない。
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

    /** v13 までにあった表（操作ログ）を作り、1 行入れる。 */
    private fun openV13(): SupportSQLiteDatabase {
        val cfg = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS audit_events (" +
                            "id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                            "at INTEGER NOT NULL, action TEXT NOT NULL, detail TEXT NOT NULL)",
                    )
                    db.execSQL(
                        "INSERT INTO audit_events (at, action, detail) VALUES (1, '自動発信を開始', '20 件')",
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(cfg).writableDatabase
    }

    @Test
    fun keepsTheOldLogAndAddsTheErrorTable() {
        val db = openV13()
        AppDatabase.MIGRATION_13_14.migrate(db)

        // 前からあった操作ログは消えない
        db.query("SELECT action FROM audit_events").use { c ->
            assertTrue("操作ログの行が消えた", c.moveToFirst())
            assertEquals("自動発信を開始", c.getString(0))
            assertEquals(1, c.count)
        }
        // 新しい表に書けて読める
        db.execSQL(
            "INSERT INTO error_events (at, `source`, level, message, detail) " +
                "VALUES (123, '発信', 'ERROR', 'SecurityException', '行1\n行2')",
        )
        db.query("SELECT source, level, detail FROM error_events").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("発信", c.getString(0))
            assertEquals("ERROR", c.getString(1))
            assertEquals("行1\n行2", c.getString(2))
        }
        // 索引も作られている
        db.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_error_events_at'").use { c ->
            assertTrue("索引が無い", c.moveToFirst())
        }
        db.close()
    }

    /** v14 → v15：操作ログの索引（D-067）。 */
    @Test
    fun addsTheIndexOnTheOperationLog() {
        val db = openV13()
        AppDatabase.MIGRATION_13_14.migrate(db)
        AppDatabase.MIGRATION_14_15.migrate(db)
        db.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_audit_events_at'").use { c ->
            assertTrue("操作ログの索引が無い", c.moveToFirst())
        }
        // 前からあった記録は消えない
        db.query("SELECT COUNT(*) FROM audit_events").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        AppDatabase.MIGRATION_14_15.migrate(db) // 2 回でも落ちない
        db.close()
    }

    @Test
    fun runningTheMigrationTwiceIsSafe() {
        val db = openV13()
        AppDatabase.MIGRATION_13_14.migrate(db)
        AppDatabase.MIGRATION_13_14.migrate(db) // IF NOT EXISTS なので 2 回でも落ちない
        db.query("SELECT COUNT(*) FROM error_events").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }

    /** 掃除と並び順は、今の形の DB（メモリ上）で確かめる。 */
    @Test
    fun keepsTheNewestAndThrowsAwayTheOldOnes() {
        val room = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        runBlocking {
            val now = System.currentTimeMillis()
            val old = now - 40L * 24 * 60 * 60 * 1000
            room.errors().insert(ErrorEvent(at = old, source = "古い", message = "ふるい"))
            room.errors().insert(ErrorEvent(at = now, source = "新しい", message = "あたらしい"))
            room.errors().insert(ErrorEvent(at = now - 1_000, source = "少し前", message = "すこしまえ"))

            // 新しい順で返る
            assertEquals(listOf("新しい", "少し前", "古い"), room.errors().recent(10).map { it.source })

            // 30 日より前は捨てる
            room.errors().deleteBefore(now - 30L * 24 * 60 * 60 * 1000)
            assertEquals(listOf("新しい", "少し前"), room.errors().recent(10).map { it.source })

            // 全部消せる
            room.errors().clear()
            assertEquals(0, room.errors().recent(10).size)
        }
        room.close()
    }
}
