package com.dendentel.app.audit

import com.dendentel.app.data.ErrorDao
import com.dendentel.app.data.ErrorEvent
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * エラーの記録そのものの動き（D-067）。
 *
 * 実機で「めちゃくちゃ重くなった」との報告があり、同じ失敗が繰り返し書かれると
 * それだけで重くなることが分かったので、間引きの動きをここで確かめる。
 */
class ErrorLoggerTest {

    /** 覚えておくだけの DAO。 */
    private class FakeDao : ErrorDao {
        val rows = mutableListOf<ErrorEvent>()
        override suspend fun insert(event: ErrorEvent) {
            rows += event
        }

        override fun observeRecent(limit: Int): Flow<List<ErrorEvent>> = flowOf(rows.toList())
        override suspend fun recent(limit: Int): List<ErrorEvent> = rows.takeLast(limit)
        override fun observeCount(): Flow<Int> = flowOf(rows.size)
        override suspend fun clear() = rows.clear()
        override suspend fun deleteBefore(before: Long) {
            rows.removeAll { it.at < before }
        }

        override suspend fun count(): Int = rows.size

        override suspend fun trimTo(keep: Int) {
            val left = rows.sortedByDescending { it.at }.take(keep).toSet()
            rows.removeAll { it !in left }
        }
    }

    /** 書き込みをその場で動かす（待たずに中身を見られる）。 */
    private fun logger(dao: ErrorDao, dir: File) =
        ErrorLogger(dao, CoroutineScope(Dispatchers.Unconfined), dir, Dispatchers.Unconfined)

    private fun tempDir(): File = Files.createTempDirectory("errlog").toFile()

    @Test
    fun writesTheFirstFailure() {
        val dao = FakeDao()
        logger(dao, tempDir()).record("発信", IllegalStateException("だめ"))
        assertEquals(1, dao.rows.size)
        assertEquals("発信", dao.rows.first().source)
        assertTrue(dao.rows.first().message.startsWith("IllegalStateException"))
        assertEquals("ERROR", dao.rows.first().level)
    }

    @Test
    fun doesNotWriteTheSameFailureAgainAndAgain() {
        // 自動発信の最中に同じ例外が毎回出ると、書き込みだけで端末が重くなる
        val dao = FakeDao()
        val log = logger(dao, tempDir())
        repeat(50) { log.record("発信", IllegalStateException("だめ")) }
        assertEquals("同じ失敗は 1 件にまとめる", 1, dao.rows.size)
    }

    @Test
    fun stillWritesDifferentFailures() {
        val dao = FakeDao()
        val log = logger(dao, tempDir())
        log.record("発信", IllegalStateException("だめ"))
        log.record("メールを開く", IllegalStateException("だめ")) // 場所が違う
        log.record("発信", IllegalArgumentException("だめ")) // 種類が違う
        assertEquals(3, dao.rows.size)
    }

    @Test
    fun cutsTheDetailSoItDoesNotGetHuge() {
        val dao = FakeDao()
        val deep = IllegalStateException("あ".repeat(5_000))
        logger(dao, tempDir()).record("発信", deep)
        assertTrue("説明は 400 字まで", dao.rows.first().message.length <= 400)
        assertTrue("詳しい中身は 2000 字まで", dao.rows.first().detail.length <= 2_000)
    }

    @Test
    fun warningsAreMarkedAsSuch() {
        val dao = FakeDao()
        logger(dao, tempDir()).warn("回線を選んで発信", "選べなかったので普通にかけます")
        assertEquals("WARN", dao.rows.first().level)
    }

    // ---- 落ちたときの書き置き ----

    @Test
    fun picksUpTheCrashNoteOnTheNextStart() {
        val dir = tempDir()
        val dao = FakeDao()
        // 落ちたときに書かれる形（時刻・場所・説明・中身を \u0001 で区切る）
        File(dir, "crash_pending.txt").writeText(
            "1700000000000\u0001スレッド main\u0001IllegalStateException: だめ\u0001一行目\\n二行目\n",
        )
        logger(dao, dir).importPendingCrashes()
        assertEquals(1, dao.rows.size)
        val got = dao.rows.first()
        assertEquals("CRASH", got.level)
        assertEquals("スレッド main", got.source)
        assertEquals("改行は元に戻す", "一行目\n二行目", got.detail)
        assertFalse("取り込んだら書き置きは消す", File(dir, "crash_pending.txt").exists())
    }

    @Test
    fun ignoresABrokenCrashNote() {
        val dir = tempDir()
        val dao = FakeDao()
        File(dir, "crash_pending.txt").writeText("こわれた行\n\n")
        logger(dao, dir).importPendingCrashes()
        assertEquals(0, dao.rows.size)
    }

    @Test
    fun doesNothingWhenThereIsNoCrashNote() {
        val dao = FakeDao()
        logger(dao, tempDir()).importPendingCrashes()
        assertEquals(0, dao.rows.size)
    }

    @Test
    fun hidesPersonalThingsInTheCrashNote() {
        val dir = tempDir()
        val dao = FakeDao()
        val log = logger(dao, dir)
        log.installCrashHandler()
        val thread = Thread.currentThread()
        Thread.getDefaultUncaughtExceptionHandler()?.let { handler ->
            runCatching { handler.uncaughtException(thread, IllegalStateException("090-0000-1234 にかけられません")) }
        }
        val note = File(dir, "crash_pending.txt")
        if (note.exists()) {
            assertTrue("番号は伏せる", note.readText().contains("（電話番号）"))
            assertFalse(note.readText().contains("090-0000-1234"))
        }
    }

    // ---- 掃除 ----

    @Test
    fun throwsAwayTheOldOnes() {
        val dao = FakeDao()
        val now = System.currentTimeMillis()
        runBlocking {
            dao.insert(ErrorEvent(at = now - 40L * 24 * 60 * 60 * 1000, source = "古い", message = "a"))
            dao.insert(ErrorEvent(at = now, source = "新しい", message = "b"))
        }
        logger(dao, tempDir()).prune()
        assertEquals(listOf("新しい"), dao.rows.map { it.source })
    }
}
