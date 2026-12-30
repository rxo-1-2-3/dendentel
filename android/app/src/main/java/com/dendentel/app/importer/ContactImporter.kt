package com.dendentel.app.importer

import com.dendentel.app.audit.ErrorLogger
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
import androidx.room.withTransaction
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.consent.ConsentBulk
import com.dendentel.app.contacts.AppContacts
import com.dendentel.app.data.AppContact
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.Consent
import com.dendentel.app.data.ContactMeta
import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.GroupMember
import com.dendentel.app.data.ImportRecord
import com.dendentel.app.importer.ImportCleanup.Account
import com.dendentel.app.importer.ImportCleanup.Candidate
import com.dendentel.app.importer.ImportCleanup.DeleteResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * 取り込み計画を端末の電話帳（Contacts Provider）へ登録する。WRITE_CONTACTS が必要。
 * - **端末内（ローカル）だけに保存する**（2026-11-30 ユーザー決定 D-013）。Google などのクラウドアカウントには保存しない。
 *   v0.2.1〜v0.3.1 は「端末の既定の保存先」に保存していたため、既定が Google の端末では 5000 件が Google に同期され、
 *   連絡先を読めるほかのアプリ（Signal など）からも見える状態になった（2026-11-30 利用者報告）。
 *   端末内に保存できない場合は、ほかの保存先に切り替えず、何も登録せずに中断して理由を返す。
 * - 登録した連絡先には「このアプリで登録した」印（[ImportCleanup.MARKER_MIME]）を付ける。アプリを入れ直しても探して削除できる。
 * - 作成した連絡先は import_records にも記録し、取り込み単位で取り消せる。
 * - グループ・タグはアプリ内の情報として設定。連絡許可は既定では設定しない（未確認のまま）。
 * - 発信・SMS 送信は一切行わない（BulkImportTest で確認）。
 */
class ContactImporter(
    private val context: Context,
    private val db: AppDatabase,
    private val audit: AuditLogger,
) {
    private val resolver: ContentResolver get() = context.contentResolver
    private val customerIds = com.dendentel.app.customers.CustomerIdStore(db)

    /** このインストールの印（D-072）。取り込みごとに「どのインストールが入れたか」を残すため。 */
    private val install by lazy { com.dendentel.app.install.InstallIdentity(context) }

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** 取り込み用の一時フォルダ（アプリ専用・ほかのアプリからは読めない）。 */
    private val workDir: File get() = File(context.cacheDir, "import")

    /** 前の取り込みの一時ファイル（写したファイル・展開したファイル・圧縮した一時保存）を消す。 */
    fun clearWork() {
        workDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    /** 選んだファイルを一時フォルダに写して、読む準備をする（圧縮ファイルなら展開する・D-038）。 */
    private fun prepare(uri: Uri): Pair<ImportFiles.Source, File> {
        val dir = workDir.apply { mkdirs() }
        val copied = File(dir, "picked_${System.nanoTime()}")
        val input = resolver.openInputStream(uri) ?: throw XlsxReader.FormatException("ファイルを開けませんでした")
        try {
            input.use { ImportFiles.copy(it, copied) }
        } catch (e: ImportFiles.TooLargeException) {
            throw XlsxReader.FormatException(e.message ?: "ファイルが大きすぎます")
        }
        return try {
            ImportFiles.prepare(copied, displayName(uri), resolver.getType(uri).orEmpty(), dir) to copied
        } catch (e: ImportFiles.TooLargeException) {
            copied.delete()
            throw XlsxReader.FormatException(e.message ?: "ファイルが大きすぎます")
        } catch (e: Exception) {
            copied.delete()
            throw e
        }
    }

    /** ファイルを読み込んで表にする（小さいファイル用。大きいファイルは [planFile]）。 */
    suspend fun readTable(uri: Uri): Pair<List<List<Cell>>, String> = withContext(Dispatchers.IO) {
        val (src, copied) = prepare(uri)
        try {
            src.use {
                val rows = mutableListOf<List<Cell>>()
                it.forEachRow { r -> rows.add(r); rows.size < ImportPlanner.MAX_ROWS + 2 }
                rows to it.label
            }
        } finally {
            copied.delete()
        }
    }

    /** 読み込んだ結果：取り込み計画・ファイルの種類の説明・ファイル名。 */
    data class Loaded(val plan: ImportPlanner.Plan, val kind: String, val fileName: String)

    /**
     * ファイルを 1 行ずつ読んで取り込み計画を作る（10 万行対応・2026-12-09 ユーザー要望 D-038）。
     * - 選んだファイルを一時フォルダに写し、圧縮ファイル（.zip・.gz）なら中の CSV / Excel を取り出す。
     * - 1 行ずつ判定し、各行の全項目は圧縮した一時ファイル（[ImportStage]）に書く。メモリには画面に出す項目だけを残す。
     * onProgress：読んだ行数（1,000 行ごと）。
     */
    suspend fun planFile(
        uri: Uri,
        existingNumberKeys: Set<String>,
        existingNames: Set<String>,
        bands: com.dendentel.app.screening.BandMaster?,
        onProgress: (Int) -> Unit = {},
    ): Loaded = withContext(Dispatchers.IO) {
        clearWork()
        val scope = this
        val name = displayName(uri)
        val (src, copied) = prepare(uri)
        try {
            src.use {
                val stage = ImportStage(File(workDir, "stage_${System.nanoTime()}.gz"))
                val planner = ImportPlanner.Planner(existingNumberKeys, existingNames, bands, stage)
                try {
                    it.forEachRow { cells ->
                        scope.ensureActive()
                        val more = planner.add(cells)
                        if (planner.size % 1000 == 0) onProgress(planner.size)
                        more
                    }
                    Loaded(planner.finish(), it.label, name)
                } catch (e: Throwable) {
                    planner.close()
                    stage.delete()
                    throw e
                }
            }
        } finally {
            copied.delete()
        }
    }

    fun displayName(uri: Uri): String = try {
        resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
    } catch (e: Exception) {
        uri.lastPathSegment.orEmpty()
    }


    fun canRead() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /**
     * created：登録できた件数、failed：登録できなかった件数、error：中断・失敗の理由（画面表示用）、notLocal：端末内以外に入ってしまった件数、
     * groups：100 件ずつに分けて作ったグループの数（D-015）。
     */
    data class Result(
        val batchId: String,
        val created: Int,
        val failed: Int,
        val error: String? = null,
        val notLocal: Int = 0,
        val groups: Int = 0,
        /** 新しく顧客ID を振った電話番号の数（D-030）。 */
        val newCustomerIds: Int = 0,
    )

    /** 端末内（ローカル）の保存先。Android 11 以降は機種ごとの「端末内」アカウント（多くは null）を使う。 */
    fun localAccount(): Account =
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Account(
                    ContactsContract.RawContacts.getLocalAccountType(context),
                    ContactsContract.RawContacts.getLocalAccountName(context),
                )
            } catch (t: Throwable) {
                Account(null, null)
            }
        } else {
            Account(null, null)
        }

    private fun isLocal(a: Account, local: Account): Boolean = (a.type == null && a.name == null) || a == local

    /**
     * 端末の「新しい連絡先の既定の保存先」がクラウド（Google 等）なら、そのアカウント名を返す（Android 16 以降のみ取得できる）。
     * 既定がクラウドの端末では、端末内への登録が拒否される、または後から Google に移される可能性がある。
     * 参考：[Manage contact storage locations](https://developer.android.com/identity/providers/contacts-provider/contacts-storage-locations)（確認日 2026-11-30）
     */
    fun cloudDefaultAccountName(): String? {
        if (Build.VERSION.SDK_INT < 36) return null
        return try {
            val d = ContactsContract.RawContacts.DefaultAccount.getDefaultAccountForNewContacts(context.contentResolver)
            if (d.state == ContactsContract.RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_CLOUD) {
                d.account?.name ?: "クラウドのアカウント"
            } else {
                null
            }
        } catch (t: Throwable) {
            null
        }
    }

    private fun describe(e: Throwable?): String =
        if (e == null) "不明" else e.javaClass.simpleName + (e.message?.let { "：" + it.take(160) } ?: "")

    /** 取り込んだ表の列構成を保存する（書き出しで同じ並びに戻すため・D-024）。見出しのない表は保存しない（空文字を返す）。 */
    suspend fun saveLayout(plan: ImportPlanner.Plan, fileName: String): String = withContext(Dispatchers.IO) {
        if (plan.headers.isEmpty()) return@withContext ""
        val id = UUID.randomUUID().toString()
        db.importLayouts().insert(
            com.dendentel.app.data.ImportLayout(
                id = id,
                fileName = fileName,
                headers = com.dendentel.app.data.Packed.list(plan.headers),
                mapping = com.dendentel.app.data.Packed.list(plan.mapping.map { (i, f) -> "$i:${f.name}" }),
            )
        )
        id
    }

    /**
     * v0.7.7〜v0.9.9 で保存した「追加の項目」（担当営業・他社利用・余力 など）を作り直す（D-038 で見つけた不具合の修復）。
     * 当時は区切りが消えて読み戻せず、電話帳の詳細・架電中の画面に出ていなかった。保存済みの元の行と列構成から同じ規則で作り直す。
     * 元の行・列構成がない人はそのまま。何度呼んでも同じ結果（直した人はもう対象にならない）。戻り値：直した人数。
     */
    suspend fun repairExtras(): Int = withContext(Dispatchers.IO) {
        val layouts = HashMap<String, com.dendentel.app.data.ImportLayout?>()
        var fixed = 0
        var after = 0L
        while (true) {
            val page = db.appContacts().brokenExtrasPage(after, 500)
            if (page.isEmpty()) break
            val updates = page.mapNotNull { a ->
                val layout = if (a.layoutId.isEmpty()) null else layouts.getOrPut(a.layoutId) { db.importLayouts().get(a.layoutId) }
                val raw = com.dendentel.app.data.Packed.unlist(a.rawRow)
                if (layout == null || raw.isEmpty()) return@mapNotNull null
                val headers = com.dendentel.app.data.Packed.unlist(layout.headers)
                val mapping = com.dendentel.app.export.SheetExporter.parseMapping(com.dendentel.app.data.Packed.unlist(layout.mapping))
                a.id to com.dendentel.app.data.Packed.pairs(ImportPlanner.extrasOf(headers, mapping) { raw.getOrNull(it) })
            }
            if (updates.isNotEmpty()) db.withTransaction { updates.forEach { (id, e) -> db.appContacts().setExtras(id, e) } }
            fixed += updates.size
            after = page.last().id
        }
        if (fixed > 0) audit.log("IMPORT_EXTRAS_REPAIR", "追加の項目を作り直した人数：$fixed")
        fixed
    }

    /**
     * 書き出し・反映の材料（取り込んだときの列構成と、1 人ずつの元の行・記録）。
     * 10 万人でもメモリが足りるよう、1 人ずつの元の行は 1 つの文字列のまま持ち、表の行は書き出すときに 1 行ずつ作る（D-038）。
     */
    private class BatchSheet(
        val target: com.dendentel.app.export.SheetExporter.Layout,
        private val layouts: List<com.dendentel.app.export.SheetExporter.Layout>,
        private val layoutOf: IntArray,
        private val raws: List<String>,
        private val phonesPacked: List<String>,
        private val events: List<List<com.dendentel.app.data.CallEvent>>,
        private val previous: List<Set<Long>>,
        private val sms: BooleanArray,
    ) {
        val size: Int get() = raws.size
        fun phones(i: Int): List<String> = phonesPacked[i].split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        fun person(i: Int) = com.dendentel.app.export.SheetExporter.Person(
            layouts[layoutOf[i]], com.dendentel.app.data.Packed.unlist(raws[i]), events[i], smsSent = sms[i], previousIds = previous[i],
        )

        /** 1 行目が見出しの表（行は読むときに作る。全部をメモリに置かない）。 */
        fun rows(): List<List<com.dendentel.app.export.SheetExporter.OutCell>> {
            val header = target.headers.map { com.dendentel.app.export.SheetExporter.OutCell(it) }
            return object : AbstractList<List<com.dendentel.app.export.SheetExporter.OutCell>>() {
                override val size: Int get() = this@BatchSheet.size + 1
                override fun get(index: Int) = if (index == 0) header else com.dendentel.app.export.SheetExporter.row(target, person(index - 1))
            }
        }
    }

    private suspend fun batchSheet(batchId: String): BatchSheet {
        val layoutCache = HashMap<String, com.dendentel.app.export.SheetExporter.Layout?>()
        suspend fun layoutOf(id: String): com.dendentel.app.export.SheetExporter.Layout? {
            if (id.isEmpty()) return null
            if (!layoutCache.containsKey(id)) {
                layoutCache[id] = db.importLayouts().get(id)?.let {
                    com.dendentel.app.export.SheetExporter.Layout(
                        com.dendentel.app.data.Packed.unlist(it.headers),
                        com.dendentel.app.export.SheetExporter.parseMapping(com.dendentel.app.data.Packed.unlist(it.mapping)),
                    )
                }
            }
            return layoutCache[id]
        }
        // 前のリスト（消した一括登録を含む）で同じ番号に電話した記録もつなぐ：最終架電・架電回数・ステータスに反映（2026-12-05 ユーザー要望 D-029）
        val byNumber = db.calls().allOutgoing().groupBy { com.dendentel.app.automation.CallHistoryIndex.key(it.number) }

        // 1) 列構成の多数決のため、まず各人の列構成だけを数える（500 人ずつ読む）
        data class Slim(val id: Long, val layoutId: String, val raw: String, val phones: String, val fields: com.dendentel.app.export.SheetExporter.Fields?)
        val slims = ArrayList<Slim>()
        var after = 0L
        while (true) {
            val page = db.appContacts().byBatchPage(batchId, after, 500)
            if (page.isEmpty()) break
            page.forEach { a ->
                val hasOwn = layoutOf(a.layoutId) != null && a.rawRow.isNotEmpty()
                slims += Slim(
                    a.id, a.layoutId, if (hasOwn) a.rawRow else "", a.phones,
                    if (hasOwn) null else com.dendentel.app.export.SheetExporter.Fields(
                        name = a.name, furigana = a.furigana, phones = a.phones.split('\n').map { it.trim() }.filter { it.isNotEmpty() },
                        emails = a.emails.split('\n').map { it.trim() }.filter { it.isNotEmpty() },
                        company = a.company, department = a.department, address = a.address, memo = a.memo,
                        statusCode = a.sheetStatus, extras = com.dendentel.app.data.Packed.unpairs(a.extras),
                    ),
                )
            }
            after = page.last().id
        }
        val target = com.dendentel.app.export.SheetExporter.majority(slims.map { layoutOf(it.layoutId) })
        val layouts = ArrayList<com.dendentel.app.export.SheetExporter.Layout>().apply { add(target) }
        val layoutIndex = HashMap<com.dendentel.app.export.SheetExporter.Layout, Int>().apply { put(target, 0) }
        val ids = slims.map { AppContacts.contactId(it.id) }
        val ownEvents = ids.chunked(500).flatMap { db.calls().byContacts(it) }.groupBy { it.contactId }
        val smsSet = ids.chunked(500).flatMap { db.messages().smsSentContacts(it) }.toSet()
        val layoutOf = IntArray(slims.size)
        val raws = ArrayList<String>(slims.size)
        val phonesPacked = ArrayList<String>(slims.size)
        val events = ArrayList<List<com.dendentel.app.data.CallEvent>>(slims.size)
        val previous = ArrayList<Set<Long>>(slims.size)
        val sms = BooleanArray(slims.size)
        slims.forEachIndexed { n, sl ->
            val id = ids[n]
            val phones = sl.phones.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            val own = ownEvents[id].orEmpty()
            val evs = (own + phones.flatMap { byNumber[com.dendentel.app.automation.CallHistoryIndex.key(it)].orEmpty() }).distinctBy { it.id }.sortedBy { it.startedAt }
            val ownIds = own.map { it.id }.toSet()
            val ownLayout = layoutOf(sl.layoutId)
            if (sl.fields == null && ownLayout != null) {
                layoutOf[n] = layoutIndex.getOrPut(ownLayout) { layouts.add(ownLayout); layouts.size - 1 }
                raws += sl.raw
            } else {
                layoutOf[n] = 0
                raws += com.dendentel.app.data.Packed.list(com.dendentel.app.export.SheetExporter.fallbackRaw(target, sl.fields!!))
            }
            phonesPacked += sl.phones
            events += if (evs.isEmpty()) emptyList() else evs
            previous += evs.map { it.id }.filter { it !in ownIds }.toSet().ifEmpty { emptySet() }
            sms[n] = id in smsSet
            slims[n] = sl.copy(raw = "", fields = null) // 早めに手放す
        }
        return BatchSheet(target, layouts, layoutOf, raws, phonesPacked, events, previous, sms)
    }

    /**
     * 一括登録した人の架電結果を、取り込んだときの列の並びのまま書き出す（xlsx または CSV・D-024）。
     * 戻り値：書き出した人数。端末の電話帳に入れた古い一括登録分は対象外（アプリの中の人だけ）。
     */
    suspend fun exportBatch(batchId: String, uri: Uri, xlsx: Boolean): Int = withContext(Dispatchers.IO) {
        val b = batchSheet(batchId)
        val table = com.dendentel.app.export.TableFormats.Table("架電結果", b.rows())
        resolver.openOutputStream(uri, "wt")?.use { out ->
            com.dendentel.app.export.TableFormats.write(
                if (xlsx) com.dendentel.app.export.TableFormats.Format.XLSX else com.dendentel.app.export.TableFormats.Format.CSV, table, out, null,
            )
        } ?: error("保存先を開けませんでした")
        audit.log("SHEET_EXPORT", "一括登録の結果を書き出し：${b.size} 人（${if (xlsx) "xlsx" else "CSV"}）")
        b.size
    }

    /** 一括登録の架電結果の表（取り込んだときの列の並び・どの形式で書き出しても同じ）。行は書き出すときに 1 行ずつ作る。 */
    suspend fun batchTable(batchId: String): com.dendentel.app.export.TableFormats.Table = withContext(Dispatchers.IO) {
        val b = batchSheet(batchId)
        audit.log("SHEET_EXPORT", "一括登録の結果を書き出し：${b.size} 人")
        com.dendentel.app.export.TableFormats.Table("架電結果", b.rows())
    }

    data class SyncResult(val sent: Int, val updated: Int, val notFound: Int, val missing: List<String>, val sheet: String, val missingSheets: List<String> = emptyList(), val formulaKept: Int = 0)

    /**
     * 一括登録した人のうち、アプリで発信した人の結果を Google スプレッドシートに反映する（D-025）。
     * 送るのは電話番号と結果の列だけ。失敗したら例外（メッセージは画面に出せる文）。
     */
    suspend fun syncBatch(batchId: String, url: String, key: String): SyncResult = withContext(Dispatchers.IO) {
        val b = batchSheet(batchId)
        val phoneHeader = b.target.columnOf(ImportPlanner.Field.PHONE)?.let { b.target.headers.getOrNull(it) } ?: "電話番号"
        val changes = (0 until b.size).mapNotNull { n -> com.dendentel.app.sync.SheetSync.change(b.target, b.person(n), b.phones(n)) }
        var updated = 0
        var notFound = 0
        var sheet = ""
        val missing = linkedSetOf<String>()
        val missingSheets = linkedSetOf<String>()
        var formulaKept = 0
        changes.chunked(com.dendentel.app.sync.SheetSync.CHUNK).forEach { part ->
            val reply = com.dendentel.app.sync.SheetSync.parseReply(
                com.dendentel.app.sync.SheetSync.post(url, com.dendentel.app.sync.SheetSync.body(key, phoneHeader, part))
            )
            if (!reply.ok) throw IllegalStateException(reply.error.ifEmpty { "スプレッドシートで反映できませんでした。" })
            updated += reply.updated
            notFound += reply.notFound
            sheet = reply.sheet
            missing += reply.missing
            missingSheets += reply.missingSheets
            formulaKept += reply.formulaKept
        }
        // 監査ログには件数だけ（名前・番号は残さない）
        audit.log("SHEET_SYNC", "スプレッドシートに反映：送信 ${changes.size} 人・更新 $updated 行・見つからない $notFound 人")
        SyncResult(changes.size, updated, notFound, missing.toList(), sheet, missingSheets.toList(), formulaKept)
    }

    /** 接続の確認（合言葉・シート・電話番号の見出しを確かめるだけ。何も変えない）。 */
    suspend fun pingSheet(url: String, key: String): com.dendentel.app.sync.SheetSync.Reply = withContext(Dispatchers.IO) {
        com.dendentel.app.sync.SheetSync.parseReply(com.dendentel.app.sync.SheetSync.post(url, com.dendentel.app.sync.SheetSync.body(key, "電話番号", emptyList(), ping = true)))
    }

    data class CommandResult(val updated: Int, val deleted: Int, val skipped: Int)

    /**
     * 操作コマンド（V 列）の「更新」「削除」を、アプリの中の連絡先に適用する（2026-12-03 ユーザー指示・D-008 の例外 D-024）。
     * - 同じ電話番号（電話番号がない行は同じ名前）の人を探す。端末の電話帳の人は変えない（skipped に数える）。
     * - 更新：表の値で名前・フリガナ・会社・部署・電話番号・メール・住所・メモ・ステータス・追加の項目・元の行を上書きし、
     *   ステータスのグループ（除外・未使用・見込み客・重要顧客）を付け替える。空欄の項目は今の値を残す。
     * - 削除：その人と、アプリ内の情報（グループ・連絡許可・取り消し記録）を消す。
     */
    suspend fun applyCommands(updates: List<ImportPlanner.Row>, deletes: List<ImportPlanner.Row>, layoutId: String): CommandResult = withContext(Dispatchers.IO) {
        // 更新には全項目が要る（画面用に項目を減らした行では、元の行・追加の項目が消えてしまう）
        require(updates.none { it.contact.isLight }) { "更新の行は Plan.full で全項目を読み出してから渡してください" }
        // 照合には元の行（rawRow）は要らない。更新では rawRow を表の行で入れ直す
        val all = db.appContacts().allSlim()
        val byKey = HashMap<String, com.dendentel.app.data.AppContact>()
        val byName = HashMap<String, com.dendentel.app.data.AppContact>()
        all.forEach { a ->
            a.phones.split('\n').map { ImportPlanner.numberKey(it) }.filter { it.isNotEmpty() }.forEach { byKey.putIfAbsent(it, a) }
            byName.putIfAbsent(a.name.trim(), a)
        }
        fun find(r: ImportPlanner.Row): com.dendentel.app.data.AppContact? {
            val keys = r.contact.phones.map { ImportPlanner.numberKey(it) }.filter { it.isNotEmpty() }
            return if (keys.isNotEmpty()) keys.firstNotNullOfOrNull { byKey[it] } else byName[r.contact.name.trim()]
        }
        var updated = 0
        var skipped = 0
        val groups = db.groups().all().associateBy { it.name }.toMutableMap()
        val bucketNames = com.dendentel.app.data.SheetStatus.Bucket.entries.map { it.groupName }.toSet()
        db.withTransaction {
            updates.forEach { r ->
                val a = find(r) ?: run { skipped++; return@forEach }
                val c = r.contact
                fun keep(new: String, old: String) = new.ifBlank { old }
                db.appContacts().update(
                    a.copy(
                        name = keep(c.name, a.name), furigana = keep(c.furigana, a.furigana), company = keep(c.company, a.company),
                        department = keep(c.department, a.department),
                        phones = if (c.phones.isEmpty()) a.phones else c.phones.joinToString("\n"),
                        emails = if (c.emails.isEmpty()) a.emails else c.emails.joinToString("\n"),
                        address = keep(c.address, a.address), memo = keep(c.memo, a.memo),
                        sheetStatus = c.statusCode ?: if (c.statusText.isBlank()) a.sheetStatus else "",
                        extras = com.dendentel.app.data.Packed.pairs(c.extras),
                        rawRow = com.dendentel.app.data.Packed.list(c.raw),
                        layoutId = layoutId.ifEmpty { a.layoutId },
                    )
                )
                val contactId = AppContacts.contactId(a.id)
                // ステータスのグループを付け替える（ほかのグループはそのまま）
                groups.values.filter { it.name in bucketNames }.forEach { db.groups().removeMember(it.id, contactId) }
                c.groups.forEach { g ->
                    val gid = groups[g]?.id ?: db.groups().insert(GroupEntity(name = g)).also { groups[g] = GroupEntity(id = it, name = g) }
                    db.groups().addMember(GroupMember(gid, contactId))
                }
                updated++
            }
        }
        val deleteIds = deletes.mapNotNull { r -> find(r)?.let { AppContacts.contactId(it.id) } ?: run { skipped++; null } }.distinct()
        val deleted = deleteAppContacts(deleteIds)
        audit.log("IMPORT_COMMANDS", "更新 $updated 件・削除 $deleted 件・対象外 $skipped 件")
        CommandResult(updated, deleted, skipped)
    }

    /**
     * 登録済みの人（アプリの中の連絡先）の空欄のメールだけを追加する（2026-12-02 ユーザー指示 D-021）。
     * すでにメールがある人・端末の電話帳の人は変えない。その人のアポイントの記録のメールが空欄なら、そちらにも入れる。
     * 戻り値：メールを追加した人数。
     */
    suspend fun fillEmails(fills: List<ImportPlanner.EmailFill>): Int = withContext(Dispatchers.IO) {
        var n = 0
        db.withTransaction {
            fills.forEach { f ->
                if (!com.dendentel.app.contacts.AppContacts.isApp(f.contactId) || f.emails.isEmpty()) return@forEach
                val row = com.dendentel.app.contacts.AppContacts.rowId(f.contactId)
                if (db.appContacts().fillEmailsIfBlank(row, f.emails.joinToString("\n")) > 0) {
                    n++
                    db.appointments().fillEmailIfBlank(f.contactId, f.emails.first())
                }
            }
        }
        audit.log("IMPORT_EMAIL_FILL", "空欄のメールを追加：$n 人")
        n
    }

    /**
     * 連絡先をまとめて登録する（数千件対応）。
     * toApp = true（既定・D-016）：アプリの中だけに保存する。端末の電話帳・Google には書き込まないので、
     *   端末の「新しい連絡先の保存先」が Google でも登録できる（Android 16 では保存先がクラウドだと端末内への保存が拒否されるため）。
     * toApp = false：端末の電話帳の「端末内」に保存する（以下の手順）。
     * - 最初の 1 件を端末内に登録し、本当に端末内に入ったかを確かめる。入らなければ（拒否・別のアカウントに入った）その 1 件を消して中断。
     * - [ImportBatcher] の上限で分割し、まとまりごとに applyBatch で書き込む。
     * - まとまりの書き込みが失敗したら、そのまとまりだけ 1 件ずつ登録し直し、失敗した行だけを「失敗」に数える。
     * - 取り消し用の記録（import_records）はまとまりごとに保存する。途中でアプリが止まっても、登録済みの分は取り消せる。
     * - 最後に、登録した全件が端末内にあるかを確かめ、端末内以外に入ったものがあれば件数を返す（画面で削除を案内する）。
     */
    suspend fun import(rows: List<ImportPlanner.Row>, consentAllowed: Boolean = false, groupName: String? = null, toApp: Boolean = true, layoutId: String = "", sourceName: String = "", onProgress: (Int) -> Unit = {}): Result =
        importCore(rows, rows.map { it.contact.phones }, { block -> rows.chunked(APP_CHUNK).forEach { c -> block(c.map { it.contact }) } }, consentAllowed, groupName, toApp, layoutId, sourceName, onProgress)

    /**
     * 取り込み計画の「新規登録」の行を、アプリの中に登録する（10 万件対応・D-038）。
     * 全項目は圧縮した一時ファイルから 500 件ずつ読み出して保存する（メモリには 500 件分だけ）。終わったら一時ファイルを消す。
     */
    suspend fun import(plan: ImportPlanner.Plan, consentAllowed: Boolean = false, groupName: String? = null, layoutId: String = "", sourceName: String = "", onProgress: (Int) -> Unit = {}): Result {
        val news = plan.toImport
        return try {
            importCore(
                news, news.map { it.contact.phones },
                { block -> plan.forEachFull(APP_CHUNK, { it.status == ImportPlanner.Status.NEW }) { c -> block(c.map { it.contact }) } },
                consentAllowed, groupName, true, layoutId, sourceName, onProgress,
            )
        } finally {
            plan.stage?.delete()
        }
    }

    private suspend fun importCore(
        rows: List<ImportPlanner.Row>,
        phones: List<List<String>>,
        appChunks: suspend (suspend (List<ImportPlanner.ParsedContact>) -> Unit) -> Unit,
        consentAllowed: Boolean,
        groupName: String?,
        toApp: Boolean,
        layoutId: String,
        sourceName: String,
        onProgress: (Int) -> Unit,
    ): Result = withContext(Dispatchers.IO) {
        val total = rows.size
        val batchId = UUID.randomUUID().toString()
        val local = localAccount()
        var created = 0
        var done = 0
        var error: String? = null
        var lastError: Throwable? = null
        var notLocal = 0
        val createdIds = mutableListOf<Long>()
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
                createdIds += records.map { it.rawContactId }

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

            if (toApp) {
                // アプリの中だけに保存（D-016）。電話帳・Google には書き込まない。
                // 10 万件でも速く終わるよう、500 件ずつ 1 回の書き込み（トランザクション）にまとめる（D-038）
                appChunks { contacts ->
                    ensureActive()
                    val now = System.currentTimeMillis()
                    val contactIds = db.withTransaction {
                        val ids = db.appContacts().insertAll(
                            contacts.map { c ->
                                AppContact(
                                    batchId = batchId,
                                    name = c.name,
                                    furigana = c.furigana,
                                    company = c.company,
                                    department = c.department,
                                    phones = c.phones.joinToString("\n"),
                                    emails = c.emails.joinToString("\n"),
                                    address = c.address,
                                    memo = c.memo,
                                    sheetStatus = c.statusCode.orEmpty(),
                                    extras = com.dendentel.app.data.Packed.pairs(c.extras),
                                    rawRow = com.dendentel.app.data.Packed.list(c.raw),
                                    layoutId = layoutId,
                                )
                            }
                        ).map { AppContacts.contactId(it) }
                        db.imports().insertAll(contacts.indices.map { i -> ImportRecord(batchId = batchId, rawContactId = ids[i], displayName = contacts[i].name, createdAt = now) })
                        ids
                    }
                    created += contactIds.size
                    createdIds += contactIds
                    // グループ・タグ・連絡許可（アプリ内の情報）。ここで失敗しても登録自体は成功扱い。
                    runCatching {
                        db.withTransaction {
                            val metas = contacts.indices.filter { consentAllowed || contacts[it].tags.isNotEmpty() }.map { i ->
                                ContactMeta(contactId = contactIds[i], tags = contacts[i].tags, consent = if (consentAllowed) Consent.ALLOWED else Consent.UNKNOWN)
                            }
                            if (metas.isNotEmpty()) db.contactMeta().upsertAll(metas)
                            val members = ArrayList<GroupMember>()
                            contacts.forEachIndexed { i, c ->
                                c.groups.forEach { g ->
                                    val gid = groupIds[g] ?: db.groups().insert(GroupEntity(name = g)).also { groupIds[g] = it }
                                    members += GroupMember(gid, contactIds[i])
                                }
                            }
                            if (members.isNotEmpty()) db.groups().addMembers(members)
                        }
                    }
                    done += contacts.size
                    onProgress(done)
                }
            } else {
            // 1) 最初の 1 件で、端末内に保存できるかを確かめる
            val first = rows.firstOrNull()?.contact
            var ok = first == null
            if (first != null) {
                try {
                    val id = insertContacts(listOf(first), local, batchId).single()
                    val acc = accountsOf(listOf(id))[id]
                    if (acc != null && isLocal(acc, local)) {
                        record(listOf(first), listOf(id))
                        ok = true
                    } else {
                        // 端末内以外（Google など）に入った：すぐに消して中断する
                        runCatching { deleteIds(listOf(id)) }
                        error = "端末内に保存できなかったため、登録を中止しました（${acc?.label ?: "保存先を確認できません"}に入ろうとしました）。" + LOCAL_HELP
                    }
                } catch (e: Exception) {
                    lastError = e
                    ErrorLogger.report("一括登録：端末内に保存", e)
                    error = "端末内に保存できなかったため、登録を中止しました（${describe(e)}）。" + LOCAL_HELP
                }
                done = 1
                onProgress(done)
            }

            // 2) 残りをまとめて登録
            if (ok) {
                for (chunk in ImportBatcher.chunks(rows.drop(1)) { it.contact }) {
                    ensureActive()
                    val contacts = chunk.map { it.contact }
                    val rawIds: List<Long?> = try {
                        insertContacts(contacts, local, batchId)
                    } catch (e: Exception) {
                        lastError = e
                        ErrorLogger.report("一括登録：連絡先の書き込み", e)
                        contacts.map { c ->
                            try { insertContacts(listOf(c), local, batchId).single() } catch (e2: Exception) { lastError = e2; null }
                        }
                    }
                    record(contacts, rawIds)
                    done += chunk.size
                    onProgress(done)
                }
            }

            // 3) 全件が端末内にあるか確かめる
            if (createdIds.isNotEmpty()) {
                notLocal = accountsOf(createdIds).values.count { !isLocal(it, local) }
            }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
            error = "登録の途中でエラーが起きたため中断しました（${describe(e)}）。登録できた分は「これまでの一括登録」から取り消せます。"
        }
        // 顧客ID（D-030）：電話番号ごとに振る。前のリストと同じ番号なら同じ顧客ID。失敗しても登録自体は成功扱い。
        var newCustomerIds = 0
        if (created > 0) {
            newCustomerIds = try {
                customerIds.ensure(phones)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                0
            }
        }
        // 4) 登録できた分を、登録した順に 100 件ずつのグループに分ける（D-015）。失敗しても登録自体は成功扱い。
        var groups = 0
        if (created > 0) {
            groups = try {
                groupBatch(batchId, groupName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                0
            }
        }
        val failed = total - created
        if (error == null && failed > 0) error = "登録できなかった理由（最後のエラー）：${describe(lastError)}"
        if (notLocal > 0) {
            error = (error?.let { "$it\n" } ?: "") +
                "$notLocal 件が端末内以外（Google など）に入っています。下の「一括登録した連絡先を削除」から削除してください。"
        }
        // 監査ログには例外の種類だけ残す（メッセージに個人情報が含まれる可能性があるため）
        audit.log(
            "CONTACT_IMPORT",
            "一括登録 $created 件（未登録 $failed 件）連絡許可：${if (consentAllowed) "許可" else "未確認"}・保存先：${if (toApp) "アプリ内" else "端末内"}" +
                (if (notLocal > 0) "・端末内以外 $notLocal 件" else "") +
                (lastError?.let { "・エラー種別 ${it.javaClass.simpleName}" } ?: ""),
        )
        // 取り込み 1 回分の記録（D-072）。どのインストールが・いつ・どのファイルから入れたか。
        // 1 件も入らなかったときは記録を作らない（空の行が溜まらないように）。
        if (created > 0) {
            runCatching { noteBatch(batchId, sourceName, created) }
                .onFailure { ErrorLogger.report("取り込みの記録", it) }
        }
        Result(batchId, created, failed, error, notLocal, groups, newCustomerIds)
    }

    /**
     * 取り込み 1 回分と、このインストールの存在を記録する（D-072）。
     * 失敗しても取り込みそのものは成功として扱う（記録は後から付けられるため）。
     */
    private suspend fun noteBatch(batchId: String, sourceName: String, rowCount: Int) {
        val now = System.currentTimeMillis()
        val id = install.id
        val label = install.label
        db.importBatches().put(
            com.dendentel.app.data.ImportBatch(
                batchId = batchId,
                installId = id,
                installLabel = label,
                createdAt = now,
                sourceName = sourceName,
                rowCount = rowCount,
                appVersion = install.appVersion,
            ),
        )
        val seen = db.installs().byId(id)
        db.installs().put(
            com.dendentel.app.data.InstallRecord(
                installId = id,
                label = label,
                firstSeenAt = seen?.firstSeenAt ?: install.firstSeenAt.takeIf { it > 0 } ?: now,
                lastSeenAt = now,
                isSelf = true,
            ),
        )
    }

    /** 複数の連絡先を 1 回の applyBatch で端末内に登録し、それぞれの raw contact ID を返す。 */
    private fun insertContacts(contacts: List<ImportPlanner.ParsedContact>, local: Account, batchId: String): List<Long> {
        val ops = ArrayList<ContentProviderOperation>()
        val starts = mutableListOf<Int>()
        val now = System.currentTimeMillis().toString()
        contacts.forEach { c ->
            val start = ops.size
            starts += start
            ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                // 保存先を必ず「端末内」と明示する（指定しないと端末の既定＝Google などに入るため）
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, local.type)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, local.name)
                .withYieldAllowed(start > 0) // 連絡先の切れ目で区切りを入れる（Contacts Provider の操作数上限対策）
                .build()
            fun data(mime: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, start)
                .withValue(ContactsContract.Data.MIMETYPE, mime)

            ops += data(CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(CommonDataKinds.StructuredName.DISPLAY_NAME, c.name)
                .apply { if (c.furigana.isNotEmpty()) withValue(CommonDataKinds.StructuredName.PHONETIC_NAME, c.furigana) }
                .build()
            // このアプリで一括登録した印（アプリを入れ直しても探して削除できるように）
            ops += data(ImportCleanup.MARKER_MIME)
                .withValue(ContactsContract.Data.DATA1, batchId)
                .withValue(ContactsContract.Data.DATA2, now)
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

    private fun placeholders(n: Int) = List(n) { "?" }.joinToString(",")

    /** 削除されていない raw contact の保存先（アカウント）を引く。 */
    private fun accountsOf(rawIds: List<Long>): Map<Long, Account> {
        val map = mutableMapOf<Long, Account>()
        rawIds.chunked(500).forEach { part ->
            resolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE, ContactsContract.RawContacts.ACCOUNT_NAME),
                "${ContactsContract.RawContacts._ID} IN (${placeholders(part.size)}) AND ${ContactsContract.RawContacts.DELETED}=0",
                part.map { it.toString() }.toTypedArray(),
                null,
            )?.use { c ->
                while (c.moveToNext()) map[c.getLong(0)] = Account(c.getString(1), c.getString(2))
            }
        }
        return map
    }

    /** 削除されていない（電話帳に残っている）raw contact ID だけを返す。 */
    private fun aliveIds(rawIds: Collection<Long>): Set<Long> = accountsOf(rawIds.toList()).keys

    /** ID 指定で削除する（ほかの連絡先には触れない）。まとめて消せなければ 1 件ずつ。 */
    private fun deleteIds(ids: List<Long>) {
        ids.chunked(200).forEach { part ->
            try {
                resolver.delete(
                    ContactsContract.RawContacts.CONTENT_URI,
                    "${ContactsContract.RawContacts._ID} IN (${placeholders(part.size)})",
                    part.map { it.toString() }.toTypedArray(),
                )
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                part.forEach { id ->
                    runCatching { resolver.delete(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, id), null, null) }
                }
            }
        }
    }

    /**
     * 指定した連絡先（raw contact）を削除し、本当に消えたかを確かめる。
     * Google などのアカウントの連絡先は、端末から消えたあと同期で Google 側からも削除される（Google コンタクトのゴミ箱に 30 日残る）。
     */
    suspend fun deleteRawContacts(ids: Collection<Long>, onProgress: (Int) -> Unit = {}): DeleteResult = withContext(Dispatchers.IO) {
        if (!hasPermission() || !canRead()) {
            return@withContext DeleteResult(0, 0, 0, "連絡先の読み取りと書き込みの許可が必要です。")
        }
        val requested = ids.distinct()
        val before = aliveIds(requested)
        var error: String? = null
        var done = 0
        try {
            before.toList().chunked(200).forEach { part ->
                ensureActive()
                deleteIds(part)
                done += part.size
                onProgress(done)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "削除の途中でエラーが起きました（${e.javaClass.simpleName}）。"
        }
        val after = aliveIds(before)
        // 消えた連絡先の取り消し記録は消す（残ったものは記録を残し、もう一度取り消せるようにする）
        val gone = requested.filter { it !in after }
        gone.chunked(500).forEach { db.imports().deleteByRawIds(it) }
        val r = ImportCleanup.countResult(requested, before, after, error)
        audit.log("CONTACT_DELETE", "一括登録分の削除 ${r.deleted} 件（残り ${r.remaining} 件・見つからない ${r.missing} 件）")
        r
    }

    /**
     * 取り込みの取り消し：その取り込みで作成した連絡先だけを削除し、消えたかを確かめる。
     * 全件消えたら、その取り込みの 100 件ずつのグループ（D-015）も削除する。
     */
    suspend fun undo(batchId: String, onProgress: (Int) -> Unit = {}): DeleteResult {
        val ids = db.imports().byBatch(batchId).map { it.rawContactId }
        val (app, device) = ids.partition { AppContacts.isApp(it) }
        val appDeleted = deleteAppContacts(app)
        onProgress(appDeleted)
        val r = if (device.isEmpty()) {
            DeleteResult(appDeleted, 0, 0).also { audit.log("CONTACT_DELETE", "一括登録分（アプリ内）の削除 $appDeleted 件") }
        } else {
            deleteRawContacts(device) { n -> onProgress(appDeleted + n) }.let { it.copy(deleted = it.deleted + appDeleted) }
        }
        if (db.imports().byBatch(batchId).isEmpty()) runCatching { deleteBatchGroups(batchId) }
        return r
    }

    /**
     * その一括登録で作った連絡先を、登録した順に 100 件ずつのグループに分ける（2026-12-02 ユーザー要望 D-015）。
     * グループ名は「(name) 0001〜0100」。name が空なら「一括 12/02 09:15」（一括登録の日時）。
     * 同じ一括登録の自動グループが既にあれば、いったん削除して作り直す（削除済みの連絡先を除いて番号を振り直す）。
     * 作ったグループの数を返す。連絡先そのものは変更しない。
     */
    suspend fun groupBatch(batchId: String, name: String? = null, size: Int = ImportGrouping.SIZE): Int = withContext(Dispatchers.IO) {
        val records = db.imports().byBatch(batchId).sortedBy { it.id }
        if (records.isEmpty()) return@withContext 0
        val contactIds = contactIdsOf(records.map { it.rawContactId })
        val ordered = records.mapNotNull { contactIds[it.rawContactId] }.distinct()
        if (ordered.isEmpty()) return@withContext 0
        val prefix = ImportGrouping.prefixOf(name, records.minOf { it.createdAt })
        val parts = ImportGrouping.split(prefix, ordered, size)
        db.withTransaction {
            deleteBatchGroups(batchId)
            parts.forEach { (name, ids) ->
                val gid = db.groups().insert(GroupEntity(name = name, importBatchId = batchId))
                db.groups().addMembers(ids.map { GroupMember(gid, it) })
            }
        }
        audit.log("IMPORT_GROUPS", "一括登録分 ${ordered.size} 件を $size 件ずつ ${parts.size} グループに分けた")
        parts.size
    }

    /**
     * アプリ内の連絡先（負の連絡先 ID）を削除する。グループの所属・連絡許可などアプリ内の情報と、取り消しの記録も消す。
     * 削除した件数を返す。
     */
    suspend fun deleteAppContacts(contactIds: List<Long>): Int = withContext(Dispatchers.IO) {
        if (contactIds.isEmpty()) return@withContext 0
        var n = 0
        db.withTransaction {
            contactIds.chunked(500).forEach { part ->
                n += db.appContacts().deleteIds(part.map { AppContacts.rowId(it) })
                db.groups().removeContacts(part)
                db.contactMeta().deleteContacts(part)
                db.imports().deleteByRawIds(part)
            }
        }
        n
    }

    /** その一括登録の自動グループ（D-015）を削除する。連絡先そのものは削除しない。削除したグループ数を返す。 */
    suspend fun deleteBatchGroups(batchId: String): Int {
        val mine = db.groups().all().filter { isBatchGroup(it, batchId) }
        mine.forEach { g -> db.groups().deleteMembersOf(g.id); db.groups().delete(g.id) }
        return mine.size
    }

    /** その一括登録の自動グループの数。 */
    suspend fun batchGroupCount(batchId: String): Int =
        db.groups().all().count { isBatchGroup(it, batchId) }

    private fun isBatchGroup(g: GroupEntity, batchId: String): Boolean =
        g.importBatchId == batchId || (g.importBatchId == null && ImportGrouping.belongsTo(g.name, batchId))

    /**
     * 削除候補を探す。
     * - fileKeys = null：このアプリの印がある連絡先と、アプリ内の登録記録にある連絡先。
     * - fileKeys あり：電話番号がファイルと一致する連絡先（印のない以前の版の登録分も見つかる）。
     */
    suspend fun findCandidates(fileKeys: Set<String>?): List<Candidate> = withContext(Dispatchers.IO) {
        val marked = mutableSetOf<Long>()
        resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.RAW_CONTACT_ID),
            "${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(ImportCleanup.MARKER_MIME),
            null,
        )?.use { c -> while (c.moveToNext()) marked += c.getLong(0) }
        val recorded = db.imports().allRawIds().toSet()

        val targetIds: Set<Long> = if (fileKeys == null) {
            marked + recorded
        } else {
            val numbers = mutableMapOf<Long, MutableList<String>>()
            resolver.query(
                CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(CommonDataKinds.Phone.RAW_CONTACT_ID, CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val key = ImportPlanner.numberKey(c.getString(1).orEmpty())
                    if (key.isNotEmpty()) numbers.getOrPut(c.getLong(0)) { mutableListOf() } += key
                }
            }
            ImportCleanup.matchByNumbers(numbers, fileKeys)
        }
        if (targetIds.isEmpty()) return@withContext emptyList()

        data class Raw(val id: Long, val contactId: Long?, val name: String, val account: Account)
        val raws = mutableListOf<Raw>()
        targetIds.toList().chunked(500).forEach { part ->
            resolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts._ID, ContactsContract.RawContacts.CONTACT_ID,
                    ContactsContract.RawContacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.RawContacts.ACCOUNT_TYPE, ContactsContract.RawContacts.ACCOUNT_NAME,
                ),
                "${ContactsContract.RawContacts._ID} IN (${placeholders(part.size)}) AND ${ContactsContract.RawContacts.DELETED}=0",
                part.map { it.toString() }.toTypedArray(),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    raws += Raw(c.getLong(0), if (c.isNull(1)) null else c.getLong(1), c.getString(2).orEmpty(), Account(c.getString(3), c.getString(4)))
                }
            }
        }
        val updated = mutableMapOf<Long, Long>()
        raws.mapNotNull { it.contactId }.distinct().chunked(500).forEach { part ->
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP),
                "${ContactsContract.Contacts._ID} IN (${placeholders(part.size)})",
                part.map { it.toString() }.toTypedArray(),
                null,
            )?.use { c -> while (c.moveToNext()) if (!c.isNull(1)) updated[c.getLong(0)] = c.getLong(1) }
        }
        raws.map { r ->
            Candidate(
                rawId = r.id,
                name = r.name,
                account = r.account,
                lastUpdated = r.contactId?.let { updated[it] },
                registeredByApp = r.id in marked || r.id in recorded,
            )
        }.sortedBy { it.name }
    }

    /** raw contact ID → contact ID をまとめて引く。 */
    private fun contactIdsOf(rawIds: List<Long>): Map<Long, Long> {
        val map = mutableMapOf<Long, Long>()
        // アプリ内の連絡先（負の ID）は、記録の ID がそのまま連絡先 ID
        val (app, device) = rawIds.partition { AppContacts.isApp(it) }
        app.forEach { map[it] = it }
        device.chunked(500).forEach { part ->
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

    companion object {
        /** アプリ内に保存するときの 1 回の書き込み件数。 */
        const val APP_CHUNK = 500

        /** 端末内に保存できないときの案内。 */
        const val LOCAL_HELP =
            "連絡帳（コンタクト）アプリの設定で「新しい連絡先の保存先（デフォルトのアカウント）」を「この端末」に変えてから、もう一度お試しください。"
    }
}
