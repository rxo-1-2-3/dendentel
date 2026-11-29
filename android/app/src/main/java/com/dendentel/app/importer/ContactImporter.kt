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
import kotlinx.coroutines.Dispatchers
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
                XlsxReader.read(s, ImportPlanner.MAX_ROWS + 1) to "Excel（.xlsx・最初のシート）"
            } else {
                val bytes = s.readBytesLimited(10L * 1024 * 1024)
                if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                    XlsxReader.read(bytes.inputStream(), ImportPlanner.MAX_ROWS + 1) to "Excel（.xlsx・最初のシート）"
                } else {
                    val (text, enc) = CsvReader.decode(bytes)
                    CsvReader.parse(text, ImportPlanner.MAX_ROWS + 1) to "CSV（$enc）"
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

    data class Result(val batchId: String, val created: Int, val failed: Int)

    suspend fun import(rows: List<ImportPlanner.Row>, onProgress: (Int) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val batchId = UUID.randomUUID().toString()
        var created = 0
        var failed = 0
        val records = mutableListOf<ImportRecord>()
        val groupIds = mutableMapOf<String, Long>()
        db.groups().observeAll().first().forEach { groupIds[it.name] = it.id }

        rows.forEachIndexed { index, row ->
            val c = row.contact
            try {
                val rawId = insertContact(c)
                records += ImportRecord(batchId = batchId, rawContactId = rawId, displayName = c.name, createdAt = System.currentTimeMillis())
                val contactId = contactIdOf(rawId)
                if (contactId != null && (c.groups.isNotEmpty() || c.tags.isNotEmpty())) {
                    if (c.tags.isNotEmpty()) db.contactMeta().upsert(ContactMeta(contactId = contactId, tags = c.tags))
                    c.groups.forEach { g ->
                        val gid = groupIds[g] ?: db.groups().insert(GroupEntity(name = g)).also { groupIds[g] = it }
                        db.groups().addMember(GroupMember(gid, contactId))
                    }
                }
                created++
            } catch (e: Exception) {
                // 個人情報を含む可能性があるため例外内容は記録しない
                failed++
            }
            onProgress(index + 1)
        }
        if (records.isNotEmpty()) db.imports().insertAll(records)
        audit.log("CONTACT_IMPORT", "一括登録 $created 件（失敗 $failed 件）")
        Result(batchId, created, failed)
    }

    private fun insertContact(c: ImportPlanner.ParsedContact): Long {
        val ops = ArrayList<ContentProviderOperation>()
        ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .build()
        fun data(mime: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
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
        val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        val uri = results[0].uri ?: throw IllegalStateException("raw contact not created")
        return ContentUris.parseId(uri)
    }

    private fun contactIdOf(rawId: Long): Long? =
        resolver.query(
            ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, rawId),
            arrayOf(ContactsContract.RawContacts.CONTACT_ID), null, null, null,
        )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }

    /** 取り込みの取り消し：その取り込みで作成した連絡先だけを削除する。 */
    suspend fun undo(batchId: String): Int = withContext(Dispatchers.IO) {
        val records = db.imports().byBatch(batchId)
        var deleted = 0
        records.forEach { r ->
            deleted += runCatching {
                resolver.delete(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, r.rawContactId), null, null)
            }.getOrDefault(0)
        }
        db.imports().deleteBatch(batchId)
        audit.log("CONTACT_IMPORT_UNDO", "取り消し $deleted 件")
        deleted
    }
}
