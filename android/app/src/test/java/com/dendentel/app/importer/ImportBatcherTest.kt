package com.dendentel.app.importer

import com.dendentel.app.importer.ImportPlanner.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 大量登録（5000 件）の分割と取り込み計画のテスト。架空のデータのみ使用。 */
class ImportBatcherTest {

    private fun bulkCsv(n: Int): String = buildString {
        append("﻿名前,フリガナ,会社,電話番号,メール,メモ,グループ\r\n")
        for (i in 0 until n) {
            // 架空の番号（070-9xxx-xxxx）・架空のドメイン（example.com）
            append("テスト$i,テスト,架空商事$i,070-9${"%03d".format(i / 10000)}-${"%04d".format(i % 10000)},t$i@example.com,メモ$i,一括テスト\r\n")
        }
    }

    @Test
    fun plans5000RowsWithoutTruncation() {
        val table = CsvReader.parse(CsvReader.decode(bulkCsv(5000).toByteArray()).first, ImportPlanner.MAX_ROWS + 2)
        val plan = ImportPlanner.plan(table, emptySet(), emptySet())
        assertFalse(plan.truncated)
        assertEquals(5000, plan.rows.size)
        assertEquals(5000, plan.count(Status.NEW))
        assertEquals(5002, plan.rows.last().rowNumber + 1)
    }

    @Test
    fun over5000RowsIsNoLongerTruncated() {
        // 2026-12-09 ユーザー指示で上限を 5,000 → 100,000 件に引き上げ（D-038）。上限を超えたときは LargeImportTest で確かめる
        val table = CsvReader.parse(bulkCsv(5001), ImportPlanner.MAX_ROWS + 2)
        val plan = ImportPlanner.plan(table, emptySet(), emptySet())
        assertFalse(plan.truncated)
        assertEquals(5001, plan.rows.size)
    }

    @Test
    fun chunksRespectLimitsAndKeepOrder() {
        val table = CsvReader.parse(bulkCsv(5000), ImportPlanner.MAX_ROWS + 2)
        val rows = ImportPlanner.plan(table, emptySet(), emptySet()).toImport
        val chunks = ImportBatcher.chunks(rows) { it.contact }
        assertEquals(rows, chunks.flatten())
        assertEquals(100, chunks.size)
        chunks.forEach { c ->
            assertTrue(c.size <= ImportBatcher.MAX_CONTACTS)
            assertTrue(c.sumOf { ImportBatcher.opsFor(it.contact) } <= ImportBatcher.MAX_OPS)
            assertTrue(c.sumOf { ImportBatcher.charsFor(it.contact) } <= ImportBatcher.MAX_CHARS)
        }
    }

    @Test
    fun largeContactsAreSplitByOpsAndChars() {
        val manyPhones = ImportPlanner.ParsedContact(name = "多番号", phones = List(100) { "070-0000-%04d".format(it) })
        assertEquals(103, ImportBatcher.opsFor(manyPhones))
        val chunks = ImportBatcher.chunks(List(10) { manyPhones }) { it }
        assertTrue(chunks.all { c -> c.sumOf { ImportBatcher.opsFor(it) } <= ImportBatcher.MAX_OPS })
        assertEquals(10, chunks.sumOf { it.size })

        val longMemo = ImportPlanner.ParsedContact(name = "長いメモ", memo = "あ".repeat(60_000))
        val memoChunks = ImportBatcher.chunks(List(3) { longMemo }) { it }
        assertEquals(3, memoChunks.size) // 1 件ずつ

        val huge = ImportPlanner.ParsedContact(name = "巨大", memo = "あ".repeat(200_000))
        assertEquals(listOf(listOf(huge)), ImportBatcher.chunks(listOf(huge)) { it }) // 上限超えでも単独で扱う
    }
}
