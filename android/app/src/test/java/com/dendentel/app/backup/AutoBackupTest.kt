package com.dendentel.app.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * 毎日の自動バックアップ（D-073）のうち、端末がなくても確かめられる部分。
 *
 * **消す判断をここで固定する。** 間違えると利用者のファイルを消してしまうので、
 * 「自分が作った物だけを、新しい方から数えて残す」ことを細かく見る。
 */
class AutoBackupTest {

    private val jst = ZoneId.of("Asia/Tokyo")

    private fun mine(stamp: String) = AutoBackup.PREFIX + stamp + "." + BackupFormat.EXTENSION

    // ---- ファイル名 ----

    @Test
    fun theFileNameCarriesTheDateAndTime() {
        // 2026-12-30 09:05 JST
        val at = java.time.LocalDateTime.of(2026, 12, 30, 9, 5).atZone(jst).toInstant().toEpochMilli()
        assertEquals("dendentel_auto_20261230_0905.sdbk", AutoBackup.fileName(at, jst))
    }

    @Test
    fun theFileNameStartsWithThePrefixUsedForDeleting() {
        val name = AutoBackup.fileName(System.currentTimeMillis(), jst)
        assertTrue(name, name.startsWith(AutoBackup.PREFIX))
        assertTrue(name, name.endsWith("." + BackupFormat.EXTENSION))
    }

    // ---- 消す分の選び方 ----

    @Test
    fun nothingIsDeletedWhileThereAreFewerThanWeKeep() {
        val files = listOf(mine("20261228_0900") to 3L, mine("20261229_0900") to 4L)
        assertEquals(emptyList<String>(), AutoBackup.toDelete(files, keep = 7))
    }

    @Test
    fun nothingIsDeletedAtExactlyTheLimit() {
        val files = (1..7).map { mine("2026123%d_0900".format(it % 10)) to it.toLong() }
        assertEquals(emptyList<String>(), AutoBackup.toDelete(files, keep = 7))
    }

    @Test
    fun theOldestGoFirstAndTheNewestAreKept() {
        val files = listOf(
            mine("20261225_0900") to 1L,
            mine("20261226_0900") to 2L,
            mine("20261227_0900") to 3L,
            mine("20261228_0900") to 4L,
        )
        val gone = AutoBackup.toDelete(files, keep = 2)
        assertEquals(listOf(mine("20261226_0900"), mine("20261225_0900")), gone)
    }

    @Test
    fun otherPeoplesFilesAreNeverTouched() {
        val files = listOf(
            "家計簿.xlsx" to 1L,
            "すごい電話帳_バックアップ_20261201_0900.sdbk" to 2L, // 手で保存した分
            "写真.jpg" to 3L,
            mine("20261228_0900") to 4L,
            mine("20261229_0900") to 5L,
            mine("20261230_0900") to 6L,
        )
        val gone = AutoBackup.toDelete(files, keep = 1)
        assertEquals("自動で作った分だけ消す", listOf(mine("20261229_0900"), mine("20261228_0900")), gone)
    }

    @Test
    fun handSavedBackupsAreNotCountedAsOurs() {
        // 手で保存した分しか無いときは、1 個も消さない
        val files = listOf(
            "すごい電話帳_バックアップ_20261201_0900.sdbk" to 1L,
            "すごい電話帳_バックアップ_20261202_0900.sdbk" to 2L,
            "すごい電話帳_バックアップ_20261203_0900.sdbk" to 3L,
        )
        assertEquals(emptyList<String>(), AutoBackup.toDelete(files, keep = 1))
    }

    @Test
    fun aFileWithOurPrefixButAnotherExtensionIsLeftAlone() {
        val files = listOf(
            AutoBackup.PREFIX + "20261228_0900.txt" to 1L,
            mine("20261229_0900") to 2L,
            mine("20261230_0900") to 3L,
        )
        assertEquals(listOf(mine("20261229_0900")), AutoBackup.toDelete(files, keep = 1))
    }

    @Test
    fun theOrderIsSettledEvenWhenTimesAreEqual() {
        // 時刻が取れない（0）フォルダもあるので、名前で決まるようにしておく。
        // 決まらないと、走るたびに消す物が変わってしまう
        val files = listOf(
            mine("20261228_0900") to 0L,
            mine("20261229_0900") to 0L,
            mine("20261230_0900") to 0L,
        )
        assertEquals(
            listOf(mine("20261229_0900"), mine("20261228_0900")),
            AutoBackup.toDelete(files, keep = 1),
        )
    }

    @Test
    fun keepIsNeverZeroSoTheLatestAlwaysSurvives() {
        val files = listOf(mine("20261229_0900") to 1L, mine("20261230_0900") to 2L)
        assertEquals("最新は必ず残す", listOf(mine("20261229_0900")), AutoBackup.toDelete(files, keep = 0))
    }

    @Test
    fun anEmptyFolderIsFine() {
        assertEquals(emptyList<String>(), AutoBackup.toDelete(emptyList(), keep = 7))
    }

    // ---- 既定値 ----

    @Test
    fun theDefaultIsOff() {
        // 勝手に書き出さない。フォルダを選んでから入にする
        val d = AutoBackup.Settings()
        assertEquals(false, d.enabled)
        assertEquals("", d.folder)
        assertEquals(7, d.keep)
    }
}
