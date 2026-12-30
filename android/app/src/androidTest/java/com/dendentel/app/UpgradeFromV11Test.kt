package com.dendentel.app

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dendentel.app.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **古い版から今の版まで、通しで上げられるかを確かめる**（2026-12-28・D-068）。
 *
 * **なぜ要るか**：これまでの移行テストは「1 段ぶんの SQL が動くか」を生の SQL で見るだけで、
 * **Room に開かせていなかった**。Room は開くときに、出来上がった形が
 * エンティティの宣言と一致するかを照合し、違えば例外を投げる。
 * その照合を一度も通していなかったため、11 → 12 が余計な索引
 * （`report_entries(day)`。エンティティは宣言していない）を作っていたことに気づけなかった。
 *
 * 実機では**起動のたびに照合で落ち、版の更新も巻き戻って v11 のまま開けなくなっていた**。
 *
 * この検査は v11 の形を作って Room に開かせる。**中のデータが残ることも確かめる。**
 */
@RunWith(AndroidJUnit4::class)
class UpgradeFromV11Test {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "upgrade_from_v11_test.db"

    /** 実機にあった v11 の形（表 15・索引 2）。 */
    private val v11 = listOf(
        "CREATE TABLE `app_contacts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `batchId` TEXT NOT NULL, `name` TEXT NOT NULL, `furigana` TEXT NOT NULL, `company` TEXT NOT NULL, `department` TEXT NOT NULL, `phones` TEXT NOT NULL, `emails` TEXT NOT NULL, `address` TEXT NOT NULL, `memo` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `sheetStatus` TEXT NOT NULL DEFAULT '', `extras` TEXT NOT NULL DEFAULT '', `rawRow` TEXT NOT NULL DEFAULT '', `layoutId` TEXT NOT NULL DEFAULT '')",
        "CREATE TABLE `appointments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `callEventId` INTEGER, `contactId` INTEGER, `name` TEXT NOT NULL, `number` TEXT NOT NULL, `company` TEXT NOT NULL, `person` TEXT NOT NULL, `email` TEXT NOT NULL, `address` TEXT NOT NULL, `scheduledAt` TEXT NOT NULL, `place` TEXT NOT NULL, `detail` TEXT NOT NULL, `groupName` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE TABLE `audit_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `at` INTEGER NOT NULL, `action` TEXT NOT NULL, `detail` TEXT NOT NULL)",
        "CREATE TABLE `call_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `callId` TEXT NOT NULL, `sessionId` TEXT, `direction` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER, `contactId` INTEGER, `contactName` TEXT NOT NULL, `number` TEXT NOT NULL, `lineLabel` TEXT NOT NULL, `device` TEXT NOT NULL, `method` TEXT NOT NULL, `result` TEXT NOT NULL, `durationSec` INTEGER, `memo` TEXT NOT NULL, `groupId` INTEGER, `groupName` TEXT)",
        "CREATE TABLE `contact_meta` (`contactId` INTEGER NOT NULL, `consent` TEXT NOT NULL, `favorite` INTEGER NOT NULL, `memo` TEXT NOT NULL, `tags` TEXT NOT NULL, `furigana` TEXT NOT NULL DEFAULT '', PRIMARY KEY(`contactId`))",
        "CREATE TABLE `customer_ids` (`numberKey` TEXT NOT NULL, `customerNo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`numberKey`))",
        "CREATE TABLE `customer_profiles` (`key` TEXT NOT NULL, `contactId` INTEGER, `number` TEXT NOT NULL, `salesRep` TEXT NOT NULL, `otherCompany` TEXT NOT NULL, `marginTrading` TEXT NOT NULL, `holdings` TEXT NOT NULL, `budget` TEXT NOT NULL, `line` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
        "CREATE TABLE `group_members` (`groupId` INTEGER NOT NULL, `contactId` INTEGER NOT NULL, PRIMARY KEY(`groupId`, `contactId`))",
        "CREATE TABLE `groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `templateId` INTEGER, `createdAt` INTEGER NOT NULL, `importBatchId` TEXT)",
        "CREATE TABLE `import_layouts` (`id` TEXT NOT NULL, `fileName` TEXT NOT NULL, `headers` TEXT NOT NULL, `mapping` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE `import_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `batchId` TEXT NOT NULL, `rawContactId` INTEGER NOT NULL, `displayName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE TABLE `mail_templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `subject` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE TABLE `message_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `messageId` TEXT NOT NULL, `sessionId` TEXT, `contactId` INTEGER, `contactName` TEXT NOT NULL, `number` TEXT NOT NULL, `plannedMethod` TEXT NOT NULL, `actualMethod` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `body` TEXT NOT NULL, `lineLabel` TEXT NOT NULL, `errorCode` TEXT)",
        "CREATE TABLE `scheduled_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `contactId` INTEGER, `name` TEXT NOT NULL, `number` TEXT NOT NULL, `body` TEXT NOT NULL, `scheduledAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `resultText` TEXT NOT NULL, `bootCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `doneAt` INTEGER)",
        "CREATE TABLE `templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX `index_app_contacts_batchId` ON `app_contacts` (`batchId`)",
        "CREATE UNIQUE INDEX `index_appointments_callEventId` ON `appointments` (`callEventId`)",
    )

    @Before
    fun setUp() {
        context.deleteDatabase(name)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    private fun openV11(extra: List<String> = emptyList()): SupportSQLiteDatabase {
        val cfg = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(11) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    v11.forEach { db.execSQL(it) }
                    extra.forEach { db.execSQL(it) }
                    // 架空のデータ（発信・送信はしない）
                    db.execSQL(
                        "INSERT INTO call_events (callId, direction, startedAt, contactName, number, lineLabel, device, method, result, memo) " +
                            "VALUES ('test-1', 'OUT', 1, '架空 太郎', '0X0-0000-0001', '回線1', '端末', '手動', '通話', '')",
                    )
                    db.execSQL(
                        "INSERT INTO customer_ids (numberKey, customerNo, createdAt) VALUES ('0X000000001', 7, 1)",
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(cfg).writableDatabase
    }

    /** いちばん大事な検査：v11 の DB を Room が開けること。照合もここで走る。 */
    @Test
    fun opensADatabaseMadeAtVersion11() {
        openV11().use { it.version = 11 }

        val room = AppDatabase.create(context, inMemory = false, name = name)
        runBlocking {
            // 開けること自体が目的（開けなければここで例外が出る）
            assertEquals("架電履歴が消えた", 1, room.calls().byPerson(null, "0X0-0000-0001").size)
            assertEquals("顧客IDが消えた", 7, room.customerIds().all().first().customerNo)
            // 新しい表も使えること
            assertEquals(0, room.errors().count())
        }
        room.close()
    }

    /**
     * v17（D-072）で足した「取り込みの記録」が、古い DB からでも埋まること。
     *
     * 既に入っている取り込みは **`installId` が空**になる。当時は記録していないので、
     * どのインストールが入れたのか分からないため。自分の印で埋めると、後で端末をまたいで
     * 集めたときに嘘の出どころになる。
     */
    @Test
    fun fillsTheImportRecordsFromWhatIsAlreadyThere() {
        openV11(
            extra = listOf(
                "INSERT INTO app_contacts (batchId, name, furigana, company, department, phones, emails, address, memo, createdAt, sheetStatus, extras, rawRow, layoutId) " +
                    "VALUES ('batch-A', '架空 太郎', '', '', '', '09000000001', '', '', '', 1000, '', '', '', '')",
                "INSERT INTO app_contacts (batchId, name, furigana, company, department, phones, emails, address, memo, createdAt, sheetStatus, extras, rawRow, layoutId) " +
                    "VALUES ('batch-A', '架空 花子', '', '', '', '09000000002', '', '', '', 2000, '', '', '', '')",
                "INSERT INTO app_contacts (batchId, name, furigana, company, department, phones, emails, address, memo, createdAt, sheetStatus, extras, rawRow, layoutId) " +
                    "VALUES ('batch-B', '架空 次郎', '', '', '', '09000000003', '', '', '', 5000, '', '', '', '')",
            ),
        ).use { it.version = 11 }

        val room = AppDatabase.create(context, inMemory = false, name = name)
        runBlocking {
            val all = room.importBatches().all()
            assertEquals("取り込みの記録が 2 件できる", 2, all.size)
            val a = all.first { it.batchId == "batch-A" }
            assertEquals("件数が入る", 2, a.rowCount)
            assertEquals("いちばん古い時刻が入る", 1000L, a.createdAt)
            assertEquals("どのインストールかは不明のまま", "", a.installId)
            assertEquals(1, all.count { it.batchId == "batch-B" && it.rowCount == 1 })
            assertTrue("インストールの一覧は空から始まる", room.installs().all().isEmpty())
        }
        room.close()
    }

    /**
     * 以前の 11 → 12 が作ってしまった索引が付いたままの DB も開けること。
     * （その状態の端末を v15 → v16 で直す）
     */
    @Test
    fun repairsADatabaseThatAlreadyHasTheStrayIndex() {
        openV11(
            extra = listOf(
                "CREATE TABLE report_entries (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, day TEXT NOT NULL, section TEXT NOT NULL, name TEXT NOT NULL, tags TEXT NOT NULL, position INTEGER NOT NULL, updatedAt INTEGER NOT NULL)",
                "CREATE INDEX index_report_entries_day ON report_entries (day)",
            ),
        ).use { it.version = 11 }

        val room = AppDatabase.create(context, inMemory = false, name = name)
        runBlocking { assertEquals(1, room.calls().byPerson(null, "0X0-0000-0001").size) }
        // 余計な索引は落ちている
        room.openHelper.writableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type='index' AND name='index_report_entries_day'",
        ).use { c -> assertTrue("余計な索引が残っている", !c.moveToFirst()) }
        room.close()
    }
}
