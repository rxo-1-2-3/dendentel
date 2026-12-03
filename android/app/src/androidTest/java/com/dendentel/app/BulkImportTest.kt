package com.dendentel.app

import android.Manifest
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.dendentel.app.importer.ImportPlanner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 5000 件の CSV 一括登録 → 取り消し をエミュレーターの電話帳で確認する（2026-11-30 不具合報告への対応）。
 * - 登録先が端末内だけであること（2026-11-30 D-013）
 * - 登録中に発信・SMS の記録が増えないこと
 * - アプリ内の記録が消えても（入れ直し相当）、印とファイル照合で探して削除できること
 * - 既定（D-016）はアプリの中だけに保存し、端末の電話帳には書き込まないこと
 * 架空のデータのみ（番号 070-98xx-xxxx・example.com）。発信・SMS は行わない。
 */
@RunWith(AndroidJUnit4::class)
class BulkImportTest {

    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

    private val app get() = ApplicationProvider.getApplicationContext<CommunicationApp>()

    @Test
    fun import5000ContactsFromCsvAndUndo() = runBlocking {
        val c = app.container
        val n = ImportPlanner.MAX_ROWS
        val file = java.io.File(app.cacheDir, "bulk_5000.csv")
        file.writeText(
            buildString {
                append("﻿名前,会社,部署,電話番号,メール,住所,メモ,グループ\r\n")
                for (i in 0 until n) {
                    append("Bulk$i,架空商事$i,営業部,070-98${"%02d".format(i / 10000)}-${"%04d".format(i % 10000)},b$i@example.com,東京都千代田区,メモ$i,")
                    append(if (i % 10 == 0) "一括テスト群" else "")
                    append("\r\n")
                }
            },
            Charsets.UTF_8,
        )
        c.contacts.refresh()
        val before = c.contacts.contacts.size
        val (table, _) = c.importer.readTable(android.net.Uri.fromFile(file))
        val existing = c.contacts.contacts
        val keys = existing.flatMap { x -> x.phoneNumbers.map { ImportPlanner.numberKey(it) } }.toSet()
        val plan = ImportPlanner.plan(table, keys, existing.map { it.displayName }.toSet())
        assertFalse(plan.truncated)
        assertEquals(n, plan.toImport.size)

        var lastProgress = 0
        val t0 = System.currentTimeMillis()
        val result = c.importer.import(plan.toImport, toApp = false) { lastProgress = it }
        val elapsed = System.currentTimeMillis() - t0
        Log.i("BulkImportTest", "imported ${result.created}/$n in ${elapsed} ms")
        assertNull(result.error)
        assertEquals(n, result.created)
        assertEquals(0, result.failed)
        assertEquals(0, result.notLocal)
        // 登録した順に 100 件ずつのグループ（D-015）
        assertEquals(n / 100, result.groups)
        assertEquals(n / 100, c.importer.batchGroupCount(result.batchId))
        assertEquals(n, lastProgress)

        // 登録中に発信・SMS の記録が増えていない
        val t1end = System.currentTimeMillis() + 1
        assertTrue(c.db.calls().between(t0, t1end).isEmpty())
        assertTrue(c.db.messages().observeRecent(100).first().none { it.createdAt in t0..t1end })

        // 全件が端末内（アカウントなし／端末内アカウント）にあり、このアプリの印が付いている
        val found = c.importer.findCandidates(null).filter { it.name.startsWith("Bulk") }
        assertEquals(n, found.size)
        val local = c.importer.localAccount()
        assertTrue(found.all { (it.account.type == null && it.account.name == null) || it.account == local })
        assertTrue(found.all { it.registeredByApp })

        c.contacts.refresh()
        val after = c.contacts.contacts
        assertEquals(before + n, after.size)
        val sample = after.first { it.displayName == "Bulk4999" }
        assertEquals("架空商事4999", sample.company)
        assertTrue(sample.phoneNumbers.any { ImportPlanner.numberKey(it) == "07098004999" })
        val records = c.db.imports().byBatch(result.batchId)
        assertEquals(n, records.size)
        val group = c.db.groups().observeAll().first().first { it.name == "一括テスト群" }
        assertEquals(n / 10, c.db.groups().memberIds(group.id).size)

        // まとめて連絡許可（一括登録分）
        val sampleMetaBefore = c.db.contactMeta().get(sample.id)
        assertTrue(sampleMetaBefore == null || sampleMetaBefore.consent == com.dendentel.app.data.Consent.UNKNOWN)
        assertEquals(n, c.importer.setBatchConsent(result.batchId, com.dendentel.app.data.Consent.ALLOWED))
        assertEquals(com.dendentel.app.data.Consent.ALLOWED, c.db.contactMeta().get(sample.id)?.consent)

        val t1 = System.currentTimeMillis()
        val deleted = c.importer.undo(result.batchId)
        Log.i("BulkImportTest", "undo $deleted in ${System.currentTimeMillis() - t1} ms")
        assertEquals(n, deleted.deleted)
        assertEquals(0, deleted.remaining)
        assertEquals(0, deleted.missing)
        assertEquals("取り消すと自動グループも消える", 0, c.importer.batchGroupCount(result.batchId))
        assertTrue(c.db.imports().byBatch(result.batchId).isEmpty())
        c.contacts.refresh()
        assertEquals(before, c.contacts.contacts.size)
        assertTrue(c.contacts.contacts.none { it.displayName.startsWith("Bulk") })
        c.db.groups().deleteMembersOf(group.id)
        c.db.groups().delete(group.id)
    }

    @Test
    fun importWithConsentAllowedOption() = runBlocking {
        val c = app.container
        val table = com.dendentel.app.importer.CsvReader.parse("名前,電話番号\r\nConsentA,070-9700-0001\r\nConsentB,070-9700-0002\r\n")
        val plan = ImportPlanner.plan(table, emptySet(), emptySet())
        val result = c.importer.import(plan.toImport, consentAllowed = true, toApp = false)
        assertEquals(2, result.created)
        c.contacts.refresh()
        val a = c.contacts.contacts.first { it.displayName == "ConsentA" }
        assertEquals(com.dendentel.app.data.Consent.ALLOWED, c.db.contactMeta().get(a.id)?.consent)
        assertEquals(2, c.importer.undo(result.batchId).deleted)
    }

    /** アプリ内の記録が消えても（アプリを入れ直した場合など）、印とファイル照合で探して削除できる。 */
    @Test
    fun deleteImportedContactsAfterRecordsAreLost() = runBlocking {
        val c = app.container
        val csv = "名前,電話番号\r\nCleanupA,070-9600-0001\r\nCleanupB,070-9600-0002\r\nCleanupC,070-9600-0003\r\n"
        val table = com.dendentel.app.importer.CsvReader.parse(csv)
        val plan = ImportPlanner.plan(table, emptySet(), emptySet())
        val result = c.importer.import(plan.toImport, toApp = false)
        assertEquals(3, result.created)

        // 入れ直し相当：アプリ内の記録を消す
        c.db.imports().deleteBatch(result.batchId)

        // 印で見つかる
        val byMarker = c.importer.findCandidates(null).filter { it.name.startsWith("Cleanup") }
        assertEquals(3, byMarker.size)

        // ファイル照合で見つかる（1 件だけ番号が一致するファイル）
        val oneKey = com.dendentel.app.importer.ImportCleanup.fileNumberKeys(
            com.dendentel.app.importer.CsvReader.parse("名前,電話番号\r\nX,07096000002\r\n")
        )
        val byFile = c.importer.findCandidates(oneKey)
        assertEquals(listOf("CleanupB"), byFile.map { it.name })

        // 削除して、本当に消えたかを確かめる
        val r = c.importer.deleteRawContacts(byMarker.map { it.rawId })
        assertEquals(3, r.deleted)
        assertEquals(0, r.remaining)
        assertTrue(c.importer.findCandidates(null).none { it.name.startsWith("Cleanup") })
        // もう一度消しても「見つからない」と数える
        assertEquals(3, c.importer.deleteRawContacts(byMarker.map { it.rawId }).missing)
    }

    /** 既定（D-016）：アプリの中だけに保存する。端末の電話帳は増えず、発信・グループ・連絡許可・取り消しが使える。 */
    @Test
    fun import5000ContactsIntoAppAndUndo() = runBlocking {
        val c = app.container
        val n = ImportPlanner.MAX_ROWS
        val csv = buildString {
            append("名前,会社,電話番号,グループ\r\n")
            for (i in 0 until n) append("InApp$i,架空商事$i,070-95${"%02d".format(i / 10000)}-${"%04d".format(i % 10000)},${if (i % 10 == 0) "アプリ内テスト群" else ""}\r\n")
        }
        val plan = ImportPlanner.plan(com.dendentel.app.importer.CsvReader.parse(csv), emptySet(), emptySet())
        assertEquals(n, plan.toImport.size)
        val deviceBefore = c.importer.findCandidates(null).size
        c.contacts.refresh()
        val before = c.contacts.contacts.size

        val t0 = System.currentTimeMillis()
        val result = c.importer.import(plan.toImport, groupName = "アプリ内")
        Log.i("BulkImportTest", "imported into app ${result.created}/$n in ${System.currentTimeMillis() - t0} ms")
        assertNull(result.error)
        assertEquals(n, result.created)
        assertEquals(n / 100, result.groups)
        // 端末の電話帳には書き込んでいない
        assertEquals(deviceBefore, c.importer.findCandidates(null).size)
        assertEquals(n, c.db.appContacts().all().count { it.name.startsWith("InApp") })

        // 画面の連絡先一覧に出る（負の ID・アプリ内の印）
        c.contacts.refresh()
        assertEquals(before + n, c.contacts.contacts.size)
        val sample = c.contacts.contacts.first { it.displayName == "InApp4999" }
        assertTrue(sample.inApp)
        assertTrue(sample.id < 0)
        assertEquals("架空商事4999", sample.company)
        assertEquals(listOf("07095004999"), sample.phoneNumbers)  // 取り込み時の自動クレンジングで数字だけになる（D-024）

        // 100 件ずつのグループと CSV のグループに入っている
        val groups = c.db.groups().observeAll().first()
        val first = groups.first { it.name.startsWith("アプリ内 ") && it.importBatchId == result.batchId && it.name.endsWith("0001〜0100") }
        assertEquals(100, c.db.groups().memberIds(first.id).size)
        val csvGroup = groups.first { it.name == "アプリ内テスト群" }
        assertEquals(n / 10, c.db.groups().memberIds(csvGroup.id).size)

        // まとめて連絡許可
        assertEquals(n, c.importer.setBatchConsent(result.batchId, com.dendentel.app.data.Consent.ALLOWED))
        assertEquals(com.dendentel.app.data.Consent.ALLOWED, c.db.contactMeta().get(sample.id)?.consent)

        // 取り消し：アプリ内の連絡先・グループの所属・連絡許可・自動グループが消える
        val deleted = c.importer.undo(result.batchId)
        assertEquals(n, deleted.deleted)
        assertEquals(0, c.importer.batchGroupCount(result.batchId))
        assertTrue(c.db.imports().byBatch(result.batchId).isEmpty())
        assertTrue(c.db.appContacts().all().none { it.name.startsWith("InApp") })
        assertNull(c.db.contactMeta().get(sample.id))
        assertTrue(c.db.groups().memberIds(csvGroup.id).isEmpty())
        c.contacts.refresh()
        assertEquals(before, c.contacts.contacts.size)
        c.db.groups().delete(csvGroup.id)
    }
}
