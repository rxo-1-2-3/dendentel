package com.dendentel.app.merge

import com.dendentel.app.data.AppContact
import com.dendentel.app.export.CsvExporter
import com.dendentel.app.importer.ImportPlanner
import java.text.Normalizer

/**
 * 名寄せ用の 1 枚を書き出す（2026-12-26 ユーザー要望・D-064）。
 *
 * **ねらい**：複数のリストに散らばった同じ相手を、外（「貯めて溜めて肥し」）の名寄せで寄せ直す。
 * すごい電話帳が**元**なので、身元の決め方もこちらに合わせる。
 *
 * **鍵の決め方（2 段）**
 * - 親キー＝[ImportPlanner.numberKey]（電話番号の正規形）。リストの寄せはここで効く。
 *   アプリ自身の顧客 ID も番号ごとなので（`customer_ids`）、体系が 1 つで済む。
 * - 枝キー＝親キー＋氏名の正規形。**同じ番号で氏名が違えば別の担当者として両方残す。**
 *   法人の代表番号に担当者が何人もいる場合に、1 人へ潰してしまうのを防ぐ。
 *   氏名を全体の親キーにすると同姓同名が混ざるが、番号の中での枝分けならまず安全。
 *
 * メールアドレスは鍵にしない（空の行が多く、穴になる）。一致の**裏付け**として持っていくだけ。
 *
 * **1 行＝1 電話番号**。番号を 2 つ持つ相手は 2 行になる（同じ `行ID` が付く）。
 * 番号ごとに寄せるので、この形がいちばん迷いがない。
 *
 * **番号の使い回しについて**：解約後に別人へ再割当されることがある。ただし既定では分けない。
 * 同じリストを何年かおきに入れ直すほうがずっと多く、既定で分けると本来の目的（散らばりを治す）を
 * 壊すため。代わりに「同番号の最古からの日数」を列として持たせ、怪しいものは外側で見分けられるようにする
 * （安全側の既定）。
 *
 * このクラスは**ファイルを書き出すだけ**。外部へ送信しない（送るかどうかは人が決める）。
 */
object MergeExport {

    /** 見出し。並びを変えると取り込み側の対応付けが狂うので、足すときは末尾に足す。 */
    val COLUMNS: List<String> = listOf(
        "親キー", "枝キー", "顧客ID", "氏名", "フリガナ", "会社", "部署",
        "電話番号", "番号の位置", "メール", "住所", "メモ",
        "取込リスト", "取込日時", "同番号の最古からの日数", "行ID",
        // ここから D-072。どの端末のどのインストールが入れた行かを肥し側で見分けるため。
        "インストールID", "インストール表示名", "インストール記号",
    )

    data class Row(
        val parentKey: String,
        val branchKey: String,
        val customerNo: String,
        val name: String,
        val furigana: String,
        val company: String,
        val department: String,
        val number: String,
        val numberIndex: Int,
        val emails: String,
        val address: String,
        val memo: String,
        val batchId: String,
        val createdAt: Long,
        val daysFromOldest: Long,
        val rowId: Long,
        /**
         * この行を入れたインストールの印（D-072）。**照合はこの値の全体で行う**。
         * 空＝この機能より前に取り込んだ分で、どのインストールか分からない。
         */
        val installId: String = "",
        /** 取り込んだ時点の端末の名前（「営業1号機」など）。空でもよい。 */
        val installLabel: String = "",
    ) {
        /** 人が見分けるための短い記号。キーではない（[installId] を使うこと）。 */
        val installShortCode: String
            get() = if (installId.isBlank()) "" else com.dendentel.app.install.InstallIdentity.shortCodeOf(installId)

        fun cells(stamp: (Long) -> String): List<String> = listOf(
            parentKey, branchKey, customerNo, name, furigana, company, department,
            number, numberIndex.toString(), emails, address, memo,
            batchId, stamp(createdAt), daysFromOldest.toString(), rowId.toString(),
            installId, installLabel, installShortCode,
        )
    }

    /** 法人格の書き方の違いを吸収するために落とす語。 */
    private val COMPANY_WORDS = listOf(
        "株式会社", "有限会社", "合同会社", "合資会社", "合名会社", "相互会社",
        "一般社団法人", "公益社団法人", "一般財団法人", "公益財団法人",
        "医療法人", "社会福祉法人", "学校法人", "宗教法人", "特定非営利活動法人", "独立行政法人",
    )

    /**
     * 氏名の正規形。枝分けに使う。
     * 全角と半角、空白、法人格の書き方、大文字小文字の違いを吸収する。
     */
    fun nameKey(name: String): String {
        var s = Normalizer.normalize(name.trim(), Normalizer.Form.NFKC)
        // ㈱ などは NFKC で「(株)」になるので、そのあとで落とす
        s = s.replace("(株)", "").replace("(有)", "").replace("(名)", "").replace("(資)", "")
        COMPANY_WORDS.forEach { s = s.replace(it, "") }
        return s.filterNot { it.isWhitespace() || it == '・' || it == '-' || it == '_' }.lowercase()
    }

    /** 枝キー。番号の中だけで人を分ける。 */
    fun branchKey(parentKey: String, name: String): String {
        val n = nameKey(name)
        return if (n.isEmpty()) parentKey else "$parentKey|$n"
    }

    /** 改行区切りで 1 列に詰めてあるものを 1 件ずつに展開する。 */
    fun unpack(packed: String): List<String> =
        packed.split('\n', '\r', ';').map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * 書き出す行を組み立てる。
     *
     * @param contacts `app_contacts` の全件
     * @param customerIds `customer_ids`（番号の正規形 → 顧客番号）
     * @param batches `import_batches`（取込リスト → どのインストールが入れたか・D-072）。
     *   渡さないとインストールの列は空になる。
     */
    fun rows(
        contacts: List<AppContact>,
        customerIds: Map<String, Int>,
        batches: Map<String, com.dendentel.app.data.ImportBatch> = emptyMap(),
    ): List<Row> {
        // まず「番号ごとの最古の取込日時」を出す（日数の列に使う）
        val oldest = HashMap<String, Long>()
        contacts.forEach { c ->
            unpack(c.phones).forEach { raw ->
                val key = ImportPlanner.numberKey(raw)
                if (key.isNotEmpty()) {
                    val prev = oldest[key]
                    if (prev == null || c.createdAt < prev) oldest[key] = c.createdAt
                }
            }
        }

        val out = ArrayList<Row>()
        contacts.forEach { c ->
            val numbers = unpack(c.phones)
            val mails = unpack(c.emails).joinToString(";")
            if (numbers.isEmpty()) {
                // 番号が無い行も落とさない（データを失わせない）。親キーは空のまま出し、外側で弾く
                out += row(c, "", "", 0, mails, 0L, customerIds, batches[c.batchId])
                return@forEach
            }
            numbers.forEachIndexed { i, raw ->
                val key = ImportPlanner.numberKey(raw)
                val days = oldest[key]?.let { (c.createdAt - it) / DAY_MS } ?: 0L
                out += row(c, key, raw, i + 1, mails, days, customerIds, batches[c.batchId])
            }
        }
        return out
    }

    private fun row(
        c: AppContact,
        key: String,
        raw: String,
        index: Int,
        mails: String,
        days: Long,
        customerIds: Map<String, Int>,
        batch: com.dendentel.app.data.ImportBatch? = null,
    ) = Row(
        parentKey = key,
        branchKey = if (key.isEmpty()) "" else branchKey(key, c.name),
        customerNo = customerIds[key]?.toString().orEmpty(),
        name = flat(c.name),
        furigana = flat(c.furigana),
        company = flat(c.company),
        department = flat(c.department),
        number = flat(raw),
        numberIndex = index,
        emails = mails,
        address = flat(c.address),
        memo = flat(c.memo),
        batchId = c.batchId,
        createdAt = c.createdAt,
        daysFromOldest = days,
        rowId = c.id,
        installId = batch?.installId.orEmpty(),
        installLabel = batch?.installLabel.orEmpty(),
    )

    /**
     * CSV にする。書き出しは既存の [CsvExporter.csvOf] に任せる（BOM・CRLF・引用符の処理と、
     * `+81…` のような値が表計算で数式として扱われないようにする細工が入っている）。
     */
    fun csv(rows: List<Row>, stamp: (Long) -> String): String =
        CsvExporter.csvOf(listOf(COLUMNS) + rows.map { it.cells(stamp) })

    /** 1 行に収めるため、改行とタブは空白にする。 */
    fun flat(value: String): String =
        value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim()

    private const val DAY_MS = 24L * 60 * 60 * 1000

    const val MIME = "text/csv"

    fun fileName(stamp: String): String = "nayose_$stamp.csv"
}
