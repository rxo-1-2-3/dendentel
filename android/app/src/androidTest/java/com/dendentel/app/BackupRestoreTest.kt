package com.dendentel.app

import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.backup.AppBackup
import com.dendentel.app.backup.BackupException
import com.dendentel.app.data.AppContact
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.Consent
import com.dendentel.app.data.ContactMeta
import com.dendentel.app.data.CustomerProfile
import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.GroupMember
import com.dendentel.app.data.ImportRecord
import com.dendentel.app.data.ScheduledMessage
import com.dendentel.app.data.ScheduledStatus
import com.dendentel.app.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * バックアップと復元（v0.9.16）を、本物の Room の DB（メモリ上）で確かめる。架空のデータだけを使う。発信・送信はしない。
 * 端末の電話帳を指す ID（999999 など）はエミュレーターに存在しない人なので、戻すときは「同じ人と確かめられない」扱いになる。
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.READ_CONTACTS)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs get() = context.getSharedPreferences(SettingsRepository.PREFS_NAME, Context.MODE_PRIVATE)
    private lateinit var savedPrefs: Map<String, *>
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var backup: AppBackup

    @Before
    fun setUp() {
        // ほかの画面テストの設定を壊さないよう、今の設定を覚えておいて最後に戻す
        savedPrefs = HashMap(prefs.all)
        db = AppDatabase.create(context, inMemory = true)
        settings = SettingsRepository(context)
        backup = AppBackup(context, db, settings, AuditLogger(db.audit()))
    }

    @After
    fun tearDown() {
        db.close()
        val e = prefs.edit().clear()
        savedPrefs.forEach { (k, v) ->
            when (v) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is String -> e.putString(k, v)
            }
        }
        e.commit()
        ApplicationProvider.getApplicationContext<CommunicationApp>().container.settings.reload()
    }

    private fun count(sql: String): Long = db.openHelper.writableDatabase.query(sql).use { c -> if (c.moveToFirst()) c.getLong(0) else -1 }

    @Test
    fun restoreReplacesEverythingAndStaysSafe() = runBlocking {
        val ids = db.appContacts().insertAll(
            listOf(
                AppContact(batchId = "b1", name = "架空 太郎", phones = "09000000001", memo = "メモ1"),
                AppContact(batchId = "b1", name = "架空 花子", phones = "09000000002"),
            ),
        )
        val taro = -ids[0]
        db.contactMeta().upsert(ContactMeta(taro, consent = Consent.ALLOWED, tags = "CALLBACK", memo = "折り返し"))
        // 端末の電話帳の人（この端末にはいない ID）
        db.contactMeta().upsert(ContactMeta(999_999L, consent = Consent.ALLOWED, memo = "別の端末の人"))
        val gid = db.groups().insert(GroupEntity(name = "テスト群"))
        db.groups().addMembers(listOf(GroupMember(gid, taro), GroupMember(gid, 999_999L)))
        db.calls().insert(CallEvent(callId = "c1", startedAt = 1L, contactId = taro, contactName = "架空 太郎", number = "09000000001", method = "TEST"))
        db.calls().insert(CallEvent(callId = "c2", startedAt = 2L, contactId = 999_999L, contactName = "別の端末の人", number = "09099999999", method = "TEST"))
        val smsId = db.scheduledMessages().insertAll(listOf(ScheduledMessage(contactId = taro, name = "架空 太郎", number = "09000000001", body = "架空", scheduledAt = Long.MAX_VALUE / 2))).single()
        db.customerProfiles().upsert(CustomerProfile(key = "c:999999", contactId = 999_999L, number = "090-9999-9999", salesRep = "担当A"))
        db.imports().insertAll(listOf(ImportRecord(batchId = "old", rawContactId = 888_888L, displayName = "x", createdAt = 1L)))
        settings.update { it.copy(intervalSec = 77, sheetUrl = "https://example.invalid/s", sheetKey = "secret-key") }

        val out = ByteArrayOutputStream()
        val saved = backup.save(out, password = null)
        assertEquals(2L, saved.manifest.rows("app_contacts"))
        assertTrue(backup.lastSavedAt > 0)
        val bytes = out.toByteArray()
        assertTrue("パスワードなしのファイルには合言葉を入れない", !String(bytes, Charsets.ISO_8859_1).contains("secret-key"))

        // 保存したあとに変えたもの（戻すと消える）
        db.appContacts().insertAll(listOf(AppContact(batchId = "b2", name = "あとで足した人", phones = "09000000003")))
        settings.update { it.copy(intervalSec = 5, sheetKey = "now-key") }

        val preview = backup.preview({ ByteArrayInputStream(bytes) }, null)
        assertEquals(2L, preview.manifest.rows("app_contacts"))
        val r = backup.restore({ ByteArrayInputStream(bytes) }, preview)

        // アプリの中の連絡先・タグ・メモは元どおり（あとで足した人は消える）
        assertEquals(listOf("架空 太郎", "架空 花子"), db.appContacts().all().map { it.name })
        assertEquals("折り返し", db.contactMeta().get(taro)?.memo)
        assertEquals(Consent.ALLOWED, db.contactMeta().get(taro)?.consent)
        // 端末の電話帳の人：同じ人と確かめられないので、連絡許可・メモ・グループは戻さない。記録は残して連絡先 ID だけ空にする
        assertNull(db.contactMeta().get(999_999L))
        assertEquals(listOf(taro), db.groups().memberIds(gid))
        assertEquals(1L, count("SELECT COUNT(*) FROM call_events WHERE callId = 'c2' AND contactId IS NULL"))
        assertEquals(1L, count("SELECT COUNT(*) FROM call_events WHERE callId = 'c1' AND contactId = $taro"))
        assertEquals("担当A", db.customerProfiles().get("n:09099999999")?.salesRep)
        assertNull(db.customerProfiles().get("c:999999"))
        assertEquals(1, r.deviceDropped)
        // 印のない端末の連絡先を指す取り消し記録は外す
        assertEquals(0L, count("SELECT COUNT(*) FROM import_records"))
        // 予約中の SMS は送らずに止める
        assertEquals(ScheduledStatus.STOPPED, db.scheduledMessages().get(smsId)?.status)
        assertEquals(1, r.stoppedSchedules)
        // 設定は戻る。合言葉はファイルに入っていないので今の値のまま
        assertEquals(77, settings.current.intervalSec)
        assertEquals("https://example.invalid/s", settings.current.sheetUrl)
        assertEquals("now-key", settings.current.sheetKey)
    }

    @Test
    fun brokenFileChangesNothing() = runBlocking {
        db.appContacts().insertAll(listOf(AppContact(batchId = "b1", name = "架空 太郎", phones = "09000000001")))
        val out = ByteArrayOutputStream()
        backup.save(out, password = null)
        val bytes = out.toByteArray()
        db.appContacts().insertAll(listOf(AppContact(batchId = "b2", name = "今の人", phones = "09000000005")))
        val preview = backup.preview({ ByteArrayInputStream(bytes) }, null)
        try {
            backup.restore({ ByteArrayInputStream(bytes.copyOf(bytes.size - 5)) }, preview)
            fail("途中で切れたファイルで戻せてしまった")
        } catch (e: BackupException.Corrupt) {
            // OK
        }
        // トランザクションが取り消され、今のデータはそのまま
        assertEquals(listOf("架空 太郎", "今の人"), db.appContacts().all().map { it.name })
    }
}
