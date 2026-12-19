package com.dendentel.app

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.CallbackReservation
import com.dendentel.app.data.CallbackStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * DB v12 → v13（再コール予約・D-061）の移行と、[com.dendentel.app.data.CallbackDao] の動きを確かめる。
 * 架空のデータだけを使う。発信・送信はしない。
 */
@RunWith(AndroidJUnit4::class)
class CallbackMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration_12_13_test.db"

    @Before
    fun setUp() {
        context.deleteDatabase(name)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    /** v12 までにあった表（日報）を作り、データを 1 行入れる。 */
    private fun openV12(): SupportSQLiteDatabase {
        val cfg = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(12) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS report_entries (" +
                            "id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                            "day TEXT NOT NULL, section TEXT NOT NULL, name TEXT NOT NULL, " +
                            "tags TEXT NOT NULL, position INTEGER NOT NULL, updatedAt INTEGER NOT NULL)",
                    )
                    db.execSQL(
                        "INSERT INTO report_entries (day, section, name, tags, position, updatedAt) " +
                            "VALUES ('2026-12-19', 'appo', '架空 太郎', 'エルメ登録済', 0, 1)",
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(cfg).writableDatabase
    }

    @Test
    fun keepsTheOldDataAndAddsTheCallbacksTable() {
        val db = openV12()
        AppDatabase.MIGRATION_12_13.migrate(db)

        // 前からあったデータはそのまま
        db.query("SELECT name FROM report_entries").use { c ->
            assertTrue("日報の行が消えた", c.moveToFirst())
            assertEquals("架空 太郎", c.getString(0))
            assertEquals(1, c.count)
        }
        // 新しい表に書けて読める
        db.execSQL(
            "INSERT INTO callbacks (contactId, callEventId, name, number, scheduledAt, note, status, resultText, snoozeCount, createdAt, updatedAt, doneAt) " +
                "VALUES (NULL, NULL, '架空 花子', '0X00000001', 123, '', 'PENDING', '', 0, 1, 1, NULL)",
        )
        db.query("SELECT name, status FROM callbacks").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("架空 花子", c.getString(0))
            assertEquals(CallbackStatus.PENDING, c.getString(1))
        }
        // 索引も作られている
        db.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_callbacks_scheduledAt'").use { c ->
            assertTrue("索引が無い", c.moveToFirst())
        }
        db.close()
    }

    @Test
    fun runningTheMigrationTwiceIsSafe() {
        val db = openV12()
        AppDatabase.MIGRATION_12_13.migrate(db)
        db.execSQL(
            "INSERT INTO callbacks (contactId, callEventId, name, number, scheduledAt, note, status, resultText, snoozeCount, createdAt, updatedAt, doneAt) " +
                "VALUES (NULL, NULL, '架空 次郎', '0X00000002', 123, '', 'PENDING', '', 0, 1, 1, NULL)",
        )
        AppDatabase.MIGRATION_12_13.migrate(db)
        db.query("SELECT COUNT(*) FROM callbacks").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("2 回目の移行で行が消えた", 1, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun theDaoKeepsOnlyOneOpenReservationPerNumber() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val dao = db.callbacks()
        val base = CallbackReservation(name = "架空 太郎", number = "0X00000001", scheduledAt = 1_000)
        val id = dao.insert(base)
        assertNotNull(dao.openFor("0X00000001"))
        assertNull("別の番号まで拾っている", dao.openFor("0X00000009"))

        // あと回しにすると時刻がずれて、回数が増える
        dao.snooze(id, 5_000, 2_000)
        dao.get(id)!!.let {
            assertEquals(5_000L, it.scheduledAt)
            assertEquals(1, it.snoozeCount)
            assertEquals(CallbackStatus.PENDING, it.status)
        }
        // 知らせた印
        assertEquals(1, dao.markNotified(id, 3_000))
        assertEquals(CallbackStatus.NOTIFIED, dao.get(id)!!.status)
        assertEquals("知らせた印は 1 回だけ", 0, dao.markNotified(id, 4_000))

        // 対応済みにすると一覧から外れ、もう状態は変わらない
        assertEquals(1, dao.changeOpen(id, CallbackStatus.DONE, "対応済みにしました", 5_000))
        assertTrue(dao.open().isEmpty())
        assertNull(dao.openFor("0X00000001"))
        assertEquals("済んだものを取り消しに戻せてしまう", 0, dao.changeOpen(id, CallbackStatus.CANCELLED, "", 6_000))
        assertEquals(CallbackStatus.DONE, dao.get(id)!!.status)

        // 片付いたものだけ消える
        dao.insert(base.copy(number = "0X00000003"))
        assertEquals(1, dao.clearFinished())
        assertEquals(1, dao.open().size)
        db.close()
    }
}
