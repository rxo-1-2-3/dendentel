package com.dendentel.app.importer

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds
import androidx.core.content.ContextCompat
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.consent.ConsentBulk
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.Consent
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
 * - 端末の既定の保存先（Google 等のアカウントまたは端末内）に作成する。保存先は [candidateTargets] の順に試す。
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

    /** created：登録できた件数、failed：登録できなかった件数、error：中断・失敗の理由（画面表示用）、target：保存先。 */
    data class Result(val batchId: String, val created: Int, val failed: Int, val error: String? = null, val target: String = "")

    /**
     * 連絡先の保存先（アカウント）。specify=false はアカウント欄を指定しない（端末の既定の保存先に任せる）。
     *
     * v0.2.0 では常に「アカウントなし（ACCOUNT_TYPE/NAME = null）」で登録していたが、既定の保存先が
     * Google 等のクラウドアカウントに設定された端末では、端末内（ローカル）への作成が拒否され全件失敗しうる
     * （2026-11-30 実機で 5000 件全件失敗の報告）。公式資料では、既定がクラウドの場合はクラウドに作成し、
     * ローカルや SIM には作成しないよう求めている。
     * 参考：[Manage contact storage locations](https://developer.android.com/identity/providers/contacts-provider/contacts-storage-locations)（確認日 2026-11-30）
     */
    data class Target(val type: String?, val name: String?, val label: String, val specify: Boolean)

    /** 試す順番の保存先。1) 端末の既定（Android 16 以降で取得できる場合）、2) 指定なし、3) アカウントなし（旧動作）。 */
    fun candidateTargets(): List<Target> {
        val list = mutableListOf<Target>()
        if (Build.VERSION.SDK_INT >= 36) {
            try {
                val d = ContactsContract.RawContacts.DefaultAccount.getDefaultAccountForNewContacts(resolver)
                val local = Target(
                    ContactsContract.RawContacts.getLocalAccountType(context), ContactsContract.RawContacts.getLocalAccountName(context),
                    "端末内", true,
                )
                when (d.state) {
                    ContactsContract.RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_CLOUD ->
                        d.account?.let { list += Target(it.type, it.name, "端末の既定の保存先（${it.name}）", true) }
                    // SIM は容量・項目が少ないため使わず、端末内に保存する
                    ContactsContract.RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_SIM,
                    ContactsContract.RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_LOCAL -> list += local
                    else -> Unit
                }
            } catch (t: Throwable) {
                // 取得できない端末では次の候補へ
            }
        }
        list += Target(null, null, "端末の既定の保存先", false)
        list += Target(null, null, "端末内（アカウントなし）", true)
        return list.distinctBy { Triple(it.type, it.name, it.specify) }
    }

    /** 確認画面に出す保存先の説明。 */
    fun targetLabel(): String = candidateTargets().first().label

    private fun describe(e: Throwable?): String =
        if (e == null) "不明" else e.javaClass.simpleName + (e.message?.let { "：" + it.take(160) } ?: "")

    /**
     * 連絡先をまとめて登録する（数千件対応）。
     * - 最初の 1 件で保存先（[candidateTargets]）を順に試し、書き込めた保存先で残りを登録する。どれもだめなら理由を返して中断。
     * - [ImportBatcher] の上限で分割し、まとまりごとに applyBatch で書き込む（1 件ずつより大幅に速い）。
     * - まとまりの書き込みが失敗したら、そのまとまりだけ 1 件ずつ登録し直し、失敗した行だけを「失敗」に数える。
     * - 取り消し用の記録（import_records）はまとまりごとに保存する。途中でアプリが止まっても、登録済みの分は取り消せる。
     * - 想定外のエラーでも例外を外へ出さず、それまでの結果と理由を返す（アプリが落ちないようにする）。
     */
    suspend fun import(rows: List<ImportPlanner.Row>, consentAllowed: Boolean = false, onProgress: (Int) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val batchId = UUID.randomUUID().toString()
        var created = 0
        var done = 0
        var error: String? = null
        var lastError: Throwable? = null
        var target: Target? = null
        try {
            val groupIds = mutableMapOf<String, Long>()
            db.groups().observeAll().first().forEach { groupIds[it.name] = it.id }

            suspend fun record(contacts: List<ImportPlanner.ParsedContact>, rawIds: List<Long?>) {
                val now = System.currentTimeMillis()
                val records = contacts.indices.mapNotNull { i ->
                    rawIds[i]?.let { ImportRecord(batchId = batchId, rawContactId = it, displayName = contacts[i].name, createdAt = now) }
                }
                if (records.isNotEmpty()) db.imports().insertAll(records)
                created += records.size

                // グループ・タグ（アプリ内の情報）。ここで失敗しても電話帳への登録自体は成功扱い。
                val needsMeta = contacts.indices.filter { rawIds[it] != null && (consentAllowed || contacts[it].groups.isNotEmpty() || contacts[it].tags.isNotEmpty()) }
                if (needsMeta.isNotEmpty()) {
                    val contactIds = runCatching { contactIdsOf(needsMeta.mapNotNull { rawIds[it] }) }.getOrDefault(emptyMap())
                    needsMeta.forEach { i ->
                        val contactId = contactIds[rawIds[i]] ?: return@forEach
                        val c = contacts[i]
                        runCatching {
                            if (c.tags.isNotEmpty() || consentAllowed) {
                                db.contactMeta().upsert(
                                    ContactMeta(contactId = contactId, tags = c.tags, consent = if (consentAllowed) Consent.ALLOWED else Consent.UNKNOWN)
                                )
                            }
                            c.groups.forEach { g ->
                                val gid = groupIds[g] ?: db.groups().insert(GroupEntity(name = g)).also { groupIds[g] = it }
                                db.groups().addMember(GroupMember(gid, contactId))
                            }
                        }
                    }
                }
            }

            // 1) 最初の 1 件で保存先を決める
            val first = rows.firstOrNull()?.contact
            if (first != null) {
                for (cand in candidateTargets()) {
                    try {
                        val id = insertContacts(listOf(first), cand).single()
                        target = cand
                        record(listOf(first), listOf(id))
                        break
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
                done = 1
                onProgress(done)
            }
            val t = target
            if (first != null && t == null) {
                error = "電話帳に書き込めませんでした。理由：${describe(lastError)}"
            } else if (t != null) {
                // 2) 残りをまとめて登録
                for (chunk in ImportBatcher.chunks(rows.drop(1)) { it.contact }) {
                    ensureActive()
                    val contacts = chunk.map { it.contact }
                    val rawIds: List<Long?> = try {
                        insertContacts(contacts, t)
                    } catch (e: Exception) {
                        lastError = e
                        contacts.map { c ->
                            try { insertContacts(listOf(c), t).single() } catch (e2: Exception) { lastError = e2; null }
                        }
                    }
                    record(contacts, rawIds)
                    done += chunk.size
                    onProgress(done)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
            error = "登録の途中でエラーが起きたため中断しました（${describe(e)}）。登録できた分は「これまでの一括登録」から取り消せます。"
        }
        val failed = rows.size - created
        if (error == null && failed > 0) error = "登録できなかった理由（最後のエラー）：${describe(lastError)}"
        // 監査ログには例外の種類だけ残す（メッセージに個人情報が含まれる可能性があるため）
        audit.log(
            "CONTACT_IMPORT",
            "一括登録 $created 件（未登録 $failed 件）連絡許可：${if (consentAllowed) "許可" else "未確認"}・保存先：${target?.label?.substringBefore("（") ?: "なし"}" +
                (lastError?.let { "・エラー種別 ${it.javaClass.simpleName}" } ?: ""),
        )
        Result(batchId, created, failed, error, target?.label.orEmpty())
    }

    /** 複数の連絡先を 1 回の applyBatch で登録し、それぞれの raw contact ID を返す。 */
    private fun insertContacts(contacts: List<ImportPlanner.ParsedContact>, target: Target): List<Long> {
        val ops = ArrayList<ContentProviderOperation>()
        val starts = mutableListOf<Int>()
        contacts.forEach { c ->
            val start = ops.size
            starts += start
            ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .apply {
                    if (target.specify) {
                        withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, target.type)
                        withValue(ContactsContract.RawContacts.ACCOUNT_NAME, target.name)
                    }
                }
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

    /** その一括登録で作った連絡先の連絡許可をまとめて変更する（拒否の連絡先は変更しない）。変更件数を返す。 */
    suspend fun setBatchConsent(batchId: String, consent: String): Int = withContext(Dispatchers.IO) {
        val rawIds = db.imports().byBatch(batchId).map { it.rawContactId }
        val ids = contactIdsOf(rawIds).values
        val n = ConsentBulk.set(db, ids, consent)
        audit.log("CONSENT_BULK", "一括登録分の連絡許可を ${if (consent == Consent.ALLOWED) "許可" else "未確認"} に変更 $n 件")
        n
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
