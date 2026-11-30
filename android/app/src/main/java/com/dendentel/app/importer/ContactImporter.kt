package com.dendentel.app.importer

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds
import androidx.core.content.ContextCompat
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.ContactMeta
import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.GroupMember
import com.dendentel.app.data.ImportRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 取り込み計画を端末の電話帳（Contacts Provider）へ登録する。WRITE_CONTACTS が必要。
 * - 端末内（アカウントなし）の連絡先として作成する。
 * - 作成した連絡先は import_records に記録し、取り込み単位で取り消せる。
 * - グループ・タグはアプリ内の情報として設定。連絡許可は設定しない（未確認のまま）。
 */
class ContactImporter(
    private val context: Context,
    private val db: AppDatabase,
    private val audit: AuditLogger,
) {
    private val resolver: ContentResolver get() = context.contentResolver

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** ファイルを読み込んで表にする。 */
    suspend fun readTable(uri: Uri): Pair<List<List<Cell>>, String> = withContext(Dispatchers.IO) {
        val name = displayName(uri).lowercase()
        val type = resolver.getType(uri).orEmpty()
        val isXlsx = name.endsWith(".xlsx") || type.contains("spreadsheetml")
        if (name.endsWith(".xls") || type == "application/vnd.ms-excel" && !name.endsWith(".csv")) {
            throw XlsxReader.FormatException("古い Excel 形式（.xls）には対応していません。.xlsx または CSV で保存してください")
        }
        val stream = resolver.openInputStream(uri) ?: throw XlsxReader.FormatException("ファイルを開けませんでした")
        stream.use { s ->
            if (isXlsx) {
                XlsxReader.read(s, ImportPlanner.MAX_ROWS + 2) to "Excel（.xlsx・最初のシート）"
            } else {
                val bytes = s.readBytesLimited(10L * 1024 * 1024)
                if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                    XlsxReader.read(bytes.inputStream(), ImportPlanner.MAX_ROWS + 2) to "Excel（.xlsx・最初のシート）"
                } else {
                    val (text, enc) = CsvReader.decode(bytes)
                    CsvReader.parse(text, ImportPlanner.MAX_ROWS + 2) to "CSV（$enc）"
                }
            }
        }
    }

    private fun java.io.InputStream.readBytesLimited(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw XlsxReader.FormatException("ファイルが大きすぎます（10MB まで）")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun displayName(uri: Uri): String = try {
        resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
    } catch (e: Exception) {
        uri.lastPathSegment.orEmpty()
    }

    /** created：登録できた件数、failed：登録できなかった件数、error：途中で中断した場合の理由（画面表示用）。 */
    data class Result(val batchId: String, val created: Int, val failed: Int, val error: String? = null)

    /**
     * 連絡先をまとめて登録する（数千件対応）。
     * - [ImportBatcher] の上限で分割し、まとまりごとに applyBatch で書き込む（1 件ずつより大幅に速い）。
     * - まとまりの書き込みが失敗したら、そのまとまりだけ 1 件ずつ登録し直し、失敗した行だけを「失敗」に数える。
     * - 取り消し用の記録（import_records）はまとまりごとに保存する。途中でアプリが止まっても、登録済みの分は取り消せる。
     * - 想定外のエラーでも例外を外へ出さず、それまでの結果と理由を返す（アプリが落ちないようにする）。
     */
    suspend fun import(rows: List<ImportPlanner.Row>, onProgress: (Int) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val batchId = UUID.randomUUID().toString()
        var created = 0
        var done = 0
        var error: String? = null
        try {
            val groupIds = mutableMapOf<String, Long>()
            db.groups().observeAll().first().forEach { groupIds[it.name] = it.id }
            for (chunk in ImportBatcher.chunks(rows) { it.contact }) {
                ensureActive()
                val contacts = chunk.map { it.contact }
                val rawIds: List<Long?> = try {
                    insertContacts(contacts)
                } catch (e: Exception) {
                    // 個人情報を含む可能性があるため例外内容は記録しない。1 件ずつ登録し直す。
                    contacts.map { c -> runCatching { insertContacts(listOf(c)).single() }.getOrNull() }
                }
                val now = System.currentTimeMillis()
                val records = contacts.indices.mapNotNull { i ->
                    rawIds[i]?.let { ImportRecord(batchId = batchId, rawContactId = it, displayName = contacts[i].name, createdAt = now) }
                }
                if (records.isNotEmpty()) db.imports().insertAll(records)
                created += records.size

                // グループ・タグ（アプリ内の情報）。ここで失敗しても電話帳への登録自体は成功扱い。
                val needsMeta = contacts.indices.filter { rawIds[it] != null && (contacts[it].groups.isNotEmpty() || contacts[it].tags.isNotEmpty()) }
                if (needsMeta.isNotEmpty()) {
                    val contactIds = runCatching { contactIdsOf(needsMeta.mapNotNull { rawIds[it] }) }.getOrDefault(emptyMap())
                    needsMeta.forEach { i ->
                        val contactId = contactIds[rawIds[i]] ?: return@forEach
                        val c = contacts[i]
                        runCatching {
                            if (c.tags.isNotEmpty()) db.contactMeta().upsert(ContactMeta(contactId = contactId, tags = c.tags))
                            c.groups.forEach { g ->
                                val gid = groupIds[g] ?: db.groups().insert(GroupEntity(name = g)).also { groupIds[g] = it }
                                db.groups().addMember(GroupMember(gid, contactId))
                            }
                        }
                    }
                }
                done += chunk.size
                onProgress(done)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 個人情報を含む可能性があるため例外内容は記録しない（種類のみ）。
            error = "登録の途中でエラーが起きたため中断しました（${e.javaClass.simpleName}）。登録できた分は「これまでの一括登録」から取り消せます。"
        }
        val failed = rows.size - created
        audit.log("CONTACT_IMPORT", "一括登録 $created 件（未登録 $failed 件）" + if (error != null) "・中断" else "")
        Result(batchId, created, failed, error)
    }

    /** 複数の連絡先を 1 回の applyBatch で登録し、それぞれの raw contact ID を返す。 */
    private fun insertContacts(contacts: List<ImportPlanner.ParsedContact>): List<Long> {
        val ops = ArrayList<ContentProviderOperation>()
        val starts = mutableListOf<Int>()
        contacts.forEach { c ->
            val start = ops.size
            starts += start
            ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .withYieldAllowed(start > 0) // 連絡先の切れ目で区切りを入れる（Contacts Provider の操作数上限対策）
                .build()
            fun data(mime: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, start)
                .withValue(ContactsContract.Data.MIMETYPE, mime)

            ops += data(CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(CommonDataKinds.StructuredName.DISPLAY_NAME, c.name)
                .apply { if (c.furigana.isNotEmpty()) withValue(CommonDataKinds.StructuredName.PHONETIC_NAME, c.furigana) }
                .build()
            c.phones.forEach { p ->
                val mobile = Regex("^0[789]0").containsMatchIn(ImportPlanner.numberKey(p))
                ops += data(CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(CommonDataKinds.Phone.NUMBER, p)
                    .withValue(CommonDataKinds.Phone.TYPE, if (mobile) CommonDataKinds.Phone.TYPE_MOBILE else CommonDataKinds.Phone.TYPE_WORK)
                    .build()
            }
            c.emails.forEach { e ->
                ops += data(CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(CommonDataKinds.Email.ADDRESS, e)
                    .withValue(CommonDataKinds.Email.TYPE, CommonDataKinds.Email.TYPE_WORK)
                    .build()
            }
            if (c.company.isNotEmpty() || c.department.isNotEmpty()) {
                ops += data(CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                    .withValue(CommonDataKinds.Organization.COMPANY, c.company)
                    .withValue(CommonDataKinds.Organization.DEPARTMENT, c.department)
                    .build()
            }
            if (c.address.isNotEmpty()) {
                ops += data(CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, c.address)
                    .build()
            }
            if (c.memo.isNotEmpty()) {
                ops += data(CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                    .withValue(CommonDataKinds.Note.NOTE, c.memo)
                    .build()
            }
        }
        val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return starts.map { i ->
            val uri = results[i].uri ?: throw IllegalStateException("raw contact not created")
            ContentUris.parseId(uri)
        }
    }

    /** raw contact ID → contact ID をまとめて引く。 */
    private fun contactIdsOf(rawIds: List<Long>): Map<Long, Long> {
        val map = mutableMapOf<Long, Long>()
        rawIds.chunked(500).forEach { part ->
            resolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.CONTACT_ID),
                "${ContactsContract.RawContacts._ID} IN (${part.joinToString(",") { "?" }})",
                part.map { it.toString() }.toTypedArray(),
                null,
            )?.use { c ->
                while (c.moveToNext()) if (!c.isNull(1)) map[c.getLong(0)] = c.getLong(1)
            }
        }
        return map
    }

    /** 取り込みの取り消し：その取り込みで作成した連絡先だけを削除する。 */
    suspend fun undo(batchId: String): Int = withContext(Dispatchers.IO) {
        val records = db.imports().byBatch(batchId)
        var deleted = 0
        // 数千件でも速く消せるよう、まとめて削除する（ID 指定のみ。ほかの連絡先には触れない）。
        records.map { it.rawContactId }.chunked(200).forEach { part ->
            deleted += runCatching {
                resolver.delete(
                    ContactsContract.RawContacts.CONTENT_URI,
                    "${ContactsContract.RawContacts._ID} IN (${part.joinToString(",") { "?" }})",
                    part.map { it.toString() }.toTypedArray(),
                )
            }.getOrElse {
                // まとめて消せなければ 1 件ずつ
                part.sumOf { id ->
                    runCatching { resolver.delete(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, id), null, null) }.getOrDefault(0)
                }
            }
        }
        db.imports().deleteBatch(batchId)
        audit.log("CONTACT_IMPORT_UNDO", "取り消し $deleted 件")
        deleted
    }
}
