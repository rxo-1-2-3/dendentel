package com.dendentel.app.backup

import android.Manifest
import android.content.Context
import com.dendentel.app.audit.ErrorLogger
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.automation.CallHistoryIndex
import com.dendentel.app.contacts.ContactsRepository
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.ScheduledStatus
import com.dendentel.app.importer.ImportCleanup
import com.dendentel.app.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Callable
import javax.crypto.SecretKey

/**
 * アプリの中のデータのバックアップと復元（2026-12-10 ユーザー要望・v0.9.16）。
 *
 * - 入るもの：アプリの DB の全部の表（一括登録した連絡先・通話とメッセージの記録・アポイント・タグとメモ・連絡許可・グループ・
 *   テンプレート・お客さんの詳細・SMS の送信予約・顧客ID・取り込みの列構成・操作ログ）と設定。
 * - 入らないもの：端末の電話帳そのもの・端末の通話履歴・SMS・**インストールの印**（[com.dendentel.app.install.InstallIdentity]。
 *   専用の設定ファイルに置いてあり、ここでは読み書きしない。印が端末をまたいで同じになると出どころが分からなくなるため）。パスワードなしで保存したときはスプレッドシートの合言葉（[EXCLUDED_SETTINGS]）も入れない。
 * - パスワードは付けない（2026-12-10 ユーザー選択 D-059）。開けば中身を読めるので、画面で置き場所の注意を出す。
 *   ファイルの形はパスワード付き（[BackupFormat.MODE_PASSWORD]）にも対応していて、戻すほうはどちらも読める。
 * - 保存先は利用者がファイルの選択画面で選ぶ。アプリが自分でクラウドなどへ送ることはない（INTERNET は使わない）。
 *   Android の自動バックアップは引き続きオフ（allowBackup=false）。
 * - 戻すときは「今のデータを全部、バックアップの中身に置き換える」（足し合わせない）。
 *   1 つのトランザクションの中で消して入れ直し、ファイルが壊れていた・パスワードが違うなどで途中で止まったら全部元に戻す。
 * - 安全のため、戻したときに次のことをする：
 *   ① 予約中の SMS は送らない（「止まりました」にする）。戻した直後に勝手に送らないため。
 *   ② 端末の電話帳の人に付けたタグ・メモ・連絡許可・グループは [DeviceLinks] で同じ人か確かめ、確かめられないものは戻さない。
 *   ③ 一括登録の取り消し記録のうち、端末の電話帳を指すものは、このアプリの印がある連絡先だけ残す（別の人の連絡先を取り消しで消さないため）。
 *   ④ 戻したインストールの一覧（`install_records`）は、どれも「この端末自身」ではない印にする（D-072）。
 */
class AppBackup(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val audit: AuditLogger,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val sdb: SupportSQLiteDatabase get() = db.openHelper.writableDatabase
    private val prefs get() = context.getSharedPreferences(SettingsRepository.PREFS_NAME, Context.MODE_PRIVATE)
    private val info get() = context.getSharedPreferences(INFO_PREFS, Context.MODE_PRIVATE)

    /** 最後にバックアップを保存した時刻（0＝まだ）。この記録はバックアップに入れない。 */
    val lastSavedAt: Long get() = info.getLong("lastSavedAt", 0L)

    private fun canReadContacts(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    // ---------------- 保存 ----------------

    data class Saved(val manifest: BackupFormat.Manifest, val encrypted: Boolean, val deviceChecked: Boolean)

    /**
     * バックアップを out に書く（out は閉じる）。password が null なら暗号化しない。
     * DB は 1 つのトランザクションの中で読むので、途中で記録が増えても表どうしが食い違わない。
     */
    suspend fun save(out: OutputStream, password: CharArray?, progress: (Long) -> Unit = {}): Saved = withContext(Dispatchers.IO) {
        // 鍵作り（1 秒前後）は DB を読む前に済ませる
        val protection = BackupFormat.protect(password)
        val deviceOk = canReadContacts()
        val manifest = try {
            db.runInTransaction(Callable {
                val source = DbSource(deviceOk, encrypted = protection.header.encrypted)
                BackupFormat.write(out, source, protection, progress)
                source.manifest
            })
        } finally {
            runCatching { out.close() }
        }
        info.edit().putLong("lastSavedAt", now()).apply()
        audit.log(
            "BACKUP_SAVED",
            "バックアップを保存（行 ${manifest.totalRows}・設定 ${manifest.settingsCount}・" + (if (protection.header.encrypted) "パスワードあり" else "パスワードなし") + "）",
        )
        Saved(manifest, protection.header.encrypted, deviceOk)
    }

    private fun tables(): List<String> = sdb.query(
        "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite\\_%' ESCAPE '\\' ORDER BY name",
    ).use { c -> buildList { while (c.moveToNext()) c.getString(0).takeIf { it !in SKIP_TABLES }?.let(::add) } }

    private data class Column(val name: String, val type: String, val notNull: Boolean, val hasDefault: Boolean, val pk: Boolean)

    private fun columnsOf(table: String): List<Column> = sdb.query("PRAGMA table_info(${q(table)})").use { c ->
        val name = c.getColumnIndexOrThrow("name")
        val type = c.getColumnIndexOrThrow("type")
        val notNull = c.getColumnIndexOrThrow("notnull")
        val dflt = c.getColumnIndexOrThrow("dflt_value")
        val pk = c.getColumnIndexOrThrow("pk")
        buildList {
            while (c.moveToNext()) add(Column(c.getString(name), c.getString(type).orEmpty(), c.getInt(notNull) != 0, !c.isNull(dflt), c.getInt(pk) != 0))
        }
    }

    private fun count(table: String): Long = sdb.query("SELECT COUNT(*) FROM ${q(table)}").use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    /** 戻したデータ・今のデータの中で使われている、端末の電話帳の連絡先 ID（正の数）。 */
    private fun referencedDeviceIds(existing: Set<String>): Set<Long> {
        val parts = CONTACT_ID_TABLES.keys.filter { it in existing }.map { "SELECT contactId AS id FROM ${q(it)} WHERE contactId > 0" }
        if (parts.isEmpty()) return emptySet()
        return sdb.query(parts.joinToString(" UNION ")).use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
    }

    /** 端末の電話帳の人の印（[DeviceLinks.fingerprint]）。ids が null なら全員。読めなければ null。 */
    private fun deviceFingerprints(ids: Set<Long>?): Map<Long, Set<String>>? {
        if (!canReadContacts()) return null
        return try {
            ContactsRepository(context.contentResolver).loadContacts()
                .filter { ids == null || it.id in ids }
                .associate { it.id to DeviceLinks.fingerprint(it.displayName, it.phoneNumbers) }
        } catch (e: SecurityException) {
            ErrorLogger.report("バックアップ：端末の電話帳を読む", e, ErrorLogger.WARN)
            null
        }
    }

    private inner class DbSource(deviceOk: Boolean, encrypted: Boolean) : BackupFormat.Source {
        private val names = tables()
        private val device: Map<Long, Set<String>> =
            if (deviceOk) deviceFingerprints(referencedDeviceIds(names.toSet())).orEmpty() else emptyMap()
        private val settingValues: Map<String, Any> = buildMap {
            // パスワードなしのファイルには合言葉を入れない
            prefs.all.forEach { (k, v) -> if (v != null && (encrypted || k !in EXCLUDED_SETTINGS)) put(k, v) }
        }

        override val manifest = BackupFormat.Manifest(
            createdAt = now(),
            appVersionName = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty(),
            appVersionCode = runCatching {
                PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()
            }.getOrDefault(0),
            dbVersion = sdb.version,
            tables = names.map { BackupFormat.TableInfo(it, count(it)) },
            settingsCount = settingValues.size,
            deviceContacts = device.size,
        )

        override fun columns(table: String): List<String> = columnsOf(table).map { it.name }

        override fun forEachRow(table: String, row: (Array<Any?>) -> Unit) {
            sdb.query("SELECT * FROM ${q(table)}").use { c ->
                val n = c.columnCount
                while (c.moveToNext()) row(Array(n) { i -> value(c, i) })
            }
        }

        override fun settings(): Map<String, Any> = settingValues

        override fun deviceContacts(): Map<Long, Set<String>> = device
    }

    private fun value(c: Cursor, i: Int): Any? = when (c.getType(i)) {
        Cursor.FIELD_TYPE_NULL -> null
        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
        Cursor.FIELD_TYPE_BLOB -> c.getBlob(i)
        else -> c.getString(i)
    }

    // ---------------- 確認（戻す前） ----------------

    /** 戻す前の確認。key は戻すときにもう一度使う（鍵作りを 2 回しない）。 */
    class Preview(val manifest: BackupFormat.Manifest, val header: BackupFormat.Header, internal val key: SecretKey?) {
        val encrypted: Boolean get() = header.encrypted
    }

    /** ヘッダーだけ読んで、パスワードが要るか確かめる。 */
    suspend fun needsPassword(open: () -> InputStream): Boolean = withContext(Dispatchers.IO) {
        open().use { BackupFormat.readHeader(it).encrypted }
    }

    /** 目録を読む。新しい版のアプリで作ったものは [BackupException.TooNew]。 */
    suspend fun preview(open: () -> InputStream, password: CharArray?): Preview = withContext(Dispatchers.IO) {
        open().use { input ->
            val header = BackupFormat.readHeader(input)
            val key = BackupFormat.keyFor(header, password)
            val m = BackupFormat.readManifest(input, header, key)
            if (m.dbVersion > sdb.version) throw BackupException.TooNew(m.dbVersion)
            Preview(m, header, key)
        }
    }

    // ---------------- 戻す ----------------

    data class Restored(
        val manifest: BackupFormat.Manifest,
        /** 端末の電話帳の人：そのまま／付け替え／戻さなかった。 */
        val deviceKept: Int,
        val deviceMoved: Int,
        val deviceDropped: Int,
        /** 端末の電話帳を読む許可がなかった（端末の電話帳の人の分は戻していない）。 */
        val noContactsPermission: Boolean,
        /** 送らずに止めた SMS の予約。 */
        val stoppedSchedules: Int,
        /** 外した一括登録の取り消し記録（端末の電話帳の分）。 */
        val droppedImportRecords: Int,
    )

    /**
     * 今のデータを全部、バックアップの中身に置き換える。失敗したら何も変えない（例外を投げる）。
     * 設定は DB の置き換えが成功してから書く。
     */
    suspend fun restore(open: () -> InputStream, preview: Preview, progress: (Long) -> Unit = {}): Restored = withContext(Dispatchers.IO) {
        val current = deviceFingerprints(null)
        val markers = if (current != null) importMarkers() else null
        var restoredSettings: Map<String, Any> = emptyMap()
        var plan = DeviceLinks.Plan(emptyMap())
        var stopped = 0
        var droppedRecords = 0
        val statements = mutableListOf<androidx.sqlite.db.SupportSQLiteStatement>()
        val manifest = try {
            db.runInTransaction(Callable {
                val existing = tables()
                val existingSet = existing.toSet()
                existing.forEach { sdb.execSQL("DELETE FROM ${q(it)}") }
                var saved: Map<Long, Set<String>> = emptyMap()
                val sink = object : BackupFormat.Sink {
                    override fun deviceContacts(map: Map<Long, Set<String>>) { saved = map }

                    override fun table(name: String, columns: List<String>): ((Array<Any?>) -> Unit)? {
                        if (name !in existingSet) return null
                        return inserter(name, columns, statements)
                    }

                    override fun settings(values: Map<String, Any>) { restoredSettings = values }
                }
                val m = open().use { BackupFormat.read(it, preview.key, sink, expected = preview.header, progress = progress) }
                if (m.dbVersion > sdb.version) throw BackupException.TooNew(m.dbVersion)

                plan = DeviceLinks.plan(referencedDeviceIds(existingSet), saved, current)
                if (!plan.identity) relink(plan, existingSet)
                droppedRecords = filterImportRecords(markers, existingSet)
                if ("scheduled_messages" in existingSet) {
                    stopped = sdb.update(
                        "scheduled_messages", 0,
                        android.content.ContentValues().apply {
                            put("status", ScheduledStatus.STOPPED)
                            put("resultText", "バックアップから戻したため止めました（未送信）")
                            put("doneAt", now())
                        },
                        "status = ?", arrayOf(ScheduledStatus.PENDING),
                    )
                }
                // ④ 戻したインストールの一覧は、どれも「この端末自身」ではない印に直す（D-072）。
                //    バックアップを作った端末では自分の印が isSelf=1 で入っているので、
                //    そのまま戻すと「2 つのインストールがどちらも自分」になってしまう。
                //    自分の分は次に取り込んだときに isSelf=1 で入れ直される。
                if ("install_records" in existingSet) {
                    sdb.update(
                        "install_records", 0,
                        android.content.ContentValues().apply { put("isSelf", 0) },
                        null, null,
                    )
                }
                m
            })
        } finally {
            statements.forEach { runCatching { it.close() } }
        }
        applySettings(restoredSettings)
        audit.log(
            "BACKUP_RESTORED",
            "バックアップから戻した（行 ${manifest.totalRows}・端末の電話帳の人 そのまま ${plan.kept}／付け替え ${plan.moved}／戻さず ${plan.dropped}・止めた予約 $stopped）",
        )
        Restored(manifest, plan.kept, plan.moved, plan.dropped, current == null, stopped, droppedRecords)
    }

    /**
     * 1 つの表に行を入れる関数を作る。今の表にない列は捨て、今の表にあってバックアップにない列は
     * 既定値（なければ 0 / 空文字）を入れる（古い版のバックアップも戻せるように）。
     * [注意] 今後の DB の版上げで「列を足す・表を足す」以外の変え方（中身の書き換え）をしたら、ここにも同じ変換が要る。
     */
    private fun inserter(table: String, backupCols: List<String>, opened: MutableList<androidx.sqlite.db.SupportSQLiteStatement>): (Array<Any?>) -> Unit {
        val cols = columnsOf(table)
        val currentNames = cols.map { it.name }.toSet()
        val use = backupCols.withIndex().filter { it.value in currentNames }
        val fill = cols.filter { it.name !in backupCols && it.notNull && !it.hasDefault && !it.pk }
        val names = use.map { it.value } + fill.map { it.name }
        if (names.isEmpty()) return {}
        val stmt = sdb.compileStatement(
            "INSERT INTO ${q(table)} (" + names.joinToString(",") { q(it) } + ") VALUES (" + names.joinToString(",") { "?" } + ")",
        )
        opened += stmt
        val fillValues = fill.map { zeroFor(it.type) }
        return { row ->
            stmt.clearBindings()
            var i = 1
            use.forEach { (idx, _) -> bind(stmt, i++, row[idx]) }
            fillValues.forEach { bind(stmt, i++, it) }
            stmt.executeInsert()
        }
    }

    private fun bind(stmt: androidx.sqlite.db.SupportSQLiteStatement, i: Int, v: Any?) {
        when (v) {
            null -> stmt.bindNull(i)
            is Long -> stmt.bindLong(i, v)
            is Double -> stmt.bindDouble(i, v)
            is String -> stmt.bindString(i, v)
            is ByteArray -> stmt.bindBlob(i, v)
            else -> stmt.bindString(i, v.toString())
        }
    }

    private fun zeroFor(type: String): Any {
        val t = type.uppercase()
        return when {
            t.contains("INT") -> 0L
            t.contains("REAL") || t.contains("FLOA") || t.contains("DOUB") -> 0.0
            t.contains("BLOB") -> ByteArray(0)
            else -> ""
        }
    }

    /**
     * 端末の電話帳の連絡先 ID を、[DeviceLinks.plan] のとおりに付け替える（null は外す）。
     * - 行ごと消す表（タグ・メモ・連絡許可、グループの所属）：付け替え先に同じ人の行がすでにあれば、そちらを残す。
     * - 記録の表（通話・メッセージ・アポイント・SMS 予約）：記録は残し、連絡先 ID だけ付け替える／空にする（番号と名前は記録に残っている）。
     */
    private fun relink(plan: DeviceLinks.Plan, existing: Set<String>) {
        val changes = plan.changes()
        if (changes.isEmpty()) return
        sdb.execSQL("DROP TABLE IF EXISTS temp.backup_relink")
        sdb.execSQL("CREATE TEMP TABLE backup_relink (old INTEGER PRIMARY KEY, new INTEGER)")
        val ins = sdb.compileStatement("INSERT INTO temp.backup_relink (old, new) VALUES (?, ?)")
        changes.forEach { (old, new) ->
            ins.clearBindings()
            ins.bindLong(1, old)
            if (new == null) ins.bindNull(2) else ins.bindLong(2, new)
            ins.executeInsert()
        }
        val moving = "SELECT old FROM temp.backup_relink"
        // お客さんの詳細は key にも連絡先 ID が入っているので別に扱う（連絡先 ID を変える前に）
        if ("customer_profiles" in existing) relinkProfiles(changes)
        CONTACT_ID_TABLES.forEach { (table, dropRow) ->
            if (table !in existing || table == "customer_profiles") return@forEach
            val t = q(table)
            if (!dropRow) {
                sdb.execSQL("UPDATE $t SET contactId = (SELECT new FROM temp.backup_relink WHERE old = $t.contactId) WHERE contactId IN ($moving)")
            } else {
                sdb.execSQL("DELETE FROM $t WHERE contactId IN (SELECT old FROM temp.backup_relink WHERE new IS NULL)")
                // いったん重ならない仮の ID（大きな負の数）に移してから付け替える（入れ替わり・同じ人への付け替えで重ならないように）
                sdb.execSQL("UPDATE $t SET contactId = -($TEMP_OFFSET + contactId) WHERE contactId IN ($moving)")
                sdb.execSQL(
                    "UPDATE OR IGNORE $t SET contactId = (SELECT new FROM temp.backup_relink WHERE old = -($t.contactId) - $TEMP_OFFSET) " +
                        "WHERE contactId <= -$TEMP_OFFSET",
                )
                sdb.execSQL("DELETE FROM $t WHERE contactId <= -$TEMP_OFFSET")
            }
        }
        sdb.execSQL("DROP TABLE IF EXISTS temp.backup_relink")
    }

    /** お客さんの詳細の key は「c:連絡先 ID」。付け替え先がなければ「n:電話番号」にする（番号もなければ外す）。 */
    private fun relinkProfiles(changes: Map<Long, Long?>) {
        data class Row(val key: String, val contactId: Long, val number: String)
        val rows = sdb.query("SELECT `key`, contactId, number FROM customer_profiles WHERE contactId > 0").use { c ->
            buildList { while (c.moveToNext()) add(Row(c.getString(0), c.getLong(1), c.getString(2).orEmpty())) }
        }.filter { it.contactId in changes }
        if (rows.isEmpty()) return
        rows.forEach { r -> sdb.execSQL("UPDATE customer_profiles SET `key` = ? WHERE `key` = ?", arrayOf<Any?>("~" + r.key, r.key)) }
        rows.forEach { r ->
            val new = changes[r.contactId]
            val (key, id) = when {
                new != null -> "c:$new" to new
                CallHistoryIndex.key(r.number).isNotEmpty() -> ("n:" + CallHistoryIndex.key(r.number)) to null
                else -> return@forEach
            }
            sdb.execSQL("UPDATE OR IGNORE customer_profiles SET `key` = ?, contactId = ? WHERE `key` = ?", arrayOf<Any?>(key, id, "~" + r.key))
        }
        sdb.execSQL("DELETE FROM customer_profiles WHERE `key` LIKE '~%'")
    }

    /** このアプリで登録した印がある、端末の電話帳の連絡先（raw contact の ID）。読めなければ null。 */
    private fun importMarkers(): Set<Long>? = try {
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.RAW_CONTACT_ID),
            "${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(ImportCleanup.MARKER_MIME),
            null,
        )?.use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
    } catch (e: SecurityException) {
        ErrorLogger.report("復元：端末の電話帳を読む", e, ErrorLogger.WARN)
        null
    }

    /** 一括登録の取り消し記録のうち、端末の電話帳を指すもの（正の ID）は、このアプリの印がある連絡先だけ残す。外した数を返す。 */
    private fun filterImportRecords(markers: Set<Long>?, existing: Set<String>): Int {
        if ("import_records" !in existing) return 0
        val ids = sdb.query("SELECT DISTINCT rawContactId FROM import_records WHERE rawContactId > 0").use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }
        val drop = ids.filter { markers == null || it !in markers }
        var n = 0
        drop.chunked(500).forEach { part ->
            n += sdb.delete("import_records", "rawContactId IN (" + part.joinToString(",") { "?" } + ")", part.toTypedArray())
        }
        return n
    }

    /** 設定を置き換える（バックアップに合言葉が入っていなければ、今の端末の合言葉のまま）。 */
    private fun applySettings(values: Map<String, Any>) {
        val keep = prefs.all.filterKeys { it in EXCLUDED_SETTINGS && it !in values }
        val e = prefs.edit().clear()
        (values + keep).forEach { (k, v) ->
            when (v) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is String -> e.putString(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
        }
        e.commit()
        settings.reload()
    }

    companion object {
        /** パスワードなしのファイルには入れない設定：スプレッドシートの合言葉（D-025）。 */
        val EXCLUDED_SETTINGS = setOf("sheetKey")
        private val SKIP_TABLES = setOf("android_metadata", "room_master_table")
        private const val INFO_PREFS = "backup_info"
        private const val TEMP_OFFSET = 4_000_000_000_000_000L

        /** 連絡先 ID を持つ表。true は「確かめられなければ行ごと外す」表、false は「連絡先 ID だけ空にする」記録の表。 */
        private val CONTACT_ID_TABLES = linkedMapOf(
            "contact_meta" to true,
            "group_members" to true,
            "call_events" to false,
            "message_events" to false,
            "appointments" to false,
            "scheduled_messages" to false,
            "customer_profiles" to false,
        )

        private fun q(name: String) = "`" + name.replace("`", "``") + "`"
    }
}
