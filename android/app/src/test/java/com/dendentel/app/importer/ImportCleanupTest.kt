package com.dendentel.app.importer

import com.dendentel.app.importer.ImportCleanup.Account
import com.dendentel.app.importer.ImportCleanup.Candidate
import com.dendentel.app.importer.ImportCleanup.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 一括登録した連絡先の削除で使う判定のテスト（架空のデータのみ）。 */
class ImportCleanupTest {
    private val local = Account(null, null)
    private val google = Account(ImportCleanup.GOOGLE_TYPE, "test@example.com")
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun cand(id: Long, account: Account, updated: Long?, byApp: Boolean = false) =
        Candidate(rawId = id, name = "架空$id", account = account, lastUpdated = updated, registeredByApp = byApp)

    @Test
    fun fileNumberKeysIncludesAllRowsAndNormalizes() {
        val table = CsvReader.parse(
            "名前,電話番号\r\n" +
                "架空A,070-9000-0001\r\n" +
                "架空B,+81 70 9000 0002\r\n" +
                "架空B重複,07090000002\r\n" + // ファイル内の重複行の番号も含める
                ",070-9000-0003\r\n" // 名前なし（エラー行）でも番号は照合に使う
        )
        val keys = ImportCleanup.fileNumberKeys(table)
        assertTrue("07090000001" in keys)
        assertTrue("07090000002" in keys)
        assertTrue("07090000003" in keys)
        assertEquals(3, keys.size)
    }

    @Test
    fun matchByNumbersPicksOnlyContactsWithAMatchingNumber() {
        val numbers = mapOf(
            1L to listOf("07090000001"),
            2L to listOf("0312345678", "07090000002"),
            3L to listOf("0312345678"),
            4L to emptyList(),
        )
        assertEquals(setOf(1L, 2L), ImportCleanup.matchByNumbers(numbers, setOf("07090000001", "07090000002")))
    }

    @Test
    fun selectFiltersByAccountAndPeriod() {
        val list = listOf(
            cand(1, google, now - 1 * 60 * 60 * 1000), // 1 時間前・Google
            cand(2, local, now - 2 * day), // 2 日前・端末内
            cand(3, local, now - 10 * day), // 10 日前（前から登録していた人の想定）
            cand(4, google, null), // 更新日時が分からない
        )
        assertEquals(listOf(1L, 2L, 3L, 4L), ImportCleanup.select(list, setOf(local, google), Period.ALL, now).map { it.rawId })
        assertEquals(listOf(1L, 2L), ImportCleanup.select(list, setOf(local, google), Period.THREE_DAYS, now).map { it.rawId })
        assertEquals(listOf(1L), ImportCleanup.select(list, setOf(local, google), Period.DAY, now).map { it.rawId })
        assertEquals(listOf(1L, 4L), ImportCleanup.select(list, setOf(google), Period.ALL, now).map { it.rawId })
        assertTrue(ImportCleanup.select(list, emptySet(), Period.ALL, now).isEmpty())
    }

    @Test
    fun countByAccountSortsByCount() {
        val list = listOf(cand(1, google, now), cand(2, google, now), cand(3, local, now))
        assertEquals(listOf(google to 2, local to 1), ImportCleanup.countByAccount(list))
    }

    @Test
    fun countResultSeparatesDeletedRemainingAndMissing() {
        // 5 件を削除：1〜4 は電話帳にあった、5 は最初から無い。削除後に 4 が残った
        val r = ImportCleanup.countResult(listOf(1L, 2L, 3L, 4L, 5L), aliveBefore = setOf(1L, 2L, 3L, 4L), aliveAfter = setOf(4L))
        assertEquals(3, r.deleted)
        assertEquals(1, r.remaining)
        assertEquals(1, r.missing)
        assertTrue(r.message.contains("3 件を削除しました"))
        assertTrue(r.message.contains("1 件は削除できずに残っています"))
    }

    @Test
    fun accountLabels() {
        assertEquals("端末内（アカウントなし）", local.label)
        assertEquals("Google アカウント（test@example.com）", google.label)
        assertTrue(google.isCloud)
        assertFalse(local.isCloud)
    }
}
