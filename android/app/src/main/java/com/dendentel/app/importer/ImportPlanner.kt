package com.dendentel.app.importer

import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.contacts.ContactMerger

/**
 * 取り込む表（CSV / xlsx）を解析して、登録前のプレビュー（取り込み計画）を作る。Android 非依存。
 *
 * - 1 行目の見出しから列を自動判定（名前・フリガナ・会社・部署・電話番号〔複数列可〕・メール・住所・メモ・グループ・タグ）。
 *   見出しが見つからない場合は「1 列目＝名前、2 列目＝電話番号、3 列目＝会社」とみなす。
 * - 電話番号は文字列として保持。Excel で先頭の 0 が消えた 9〜10 桁の数字は先頭に 0 を補い、警告を付ける。
 * - 重複：既存の連絡先と同じ電話番号（+81 表記も同一視）、または同じファイル内の重複は「重複」とし、既定では登録しない。
 *   重複時は「登録しない」（2026-11-30 ユーザー決定 D-008）。上書き・統合はしない。
 * - 連絡許可（自動発信の対象）は取り込みでは設定しない（常に「未確認」）。
 * - v0.7.7（2026-12-03 ユーザー指示 D-024）：スプレッドシートの A〜V 列（架電チェック・架電ステータス・最終架電・次回架電予定・
 *   担当営業・他社利用・余力・信用・架電メモ・リスト抽出元・会社名・生年月日・購入リスト・配信状況・繋がりやすい時間帯・架電回数・
 *   LINE/SMS 連携・操作コマンド）と、今のひな型（完了・名前・電話番号・ﾒｰﾙｱﾄﾞﾚｽ・ステータス・チェック時の日時・他社利用・余力・信用・
 *   メール/ライン）を見出しから読む。見出しは全角半角をそろえて判定（半角カナの「ﾒｰﾙｱﾄﾞﾚｽ」も読む）。
 *   ステータスで「除外・未使用・見込み客・重要顧客」のグループに振り分ける。操作コマンドの「更新」「削除」は既存の人に適用する
 *   （D-008 の例外・ユーザー指示）。元の行をそのまま保存し、書き出しで同じ列の並びに戻す。
 */
object ImportPlanner {

    enum class Field(val label: String) {
        NAME("名前"), LAST_NAME("姓"), FIRST_NAME("名"), FURIGANA("フリガナ"), COMPANY("会社"), DEPARTMENT("部署"),
        PHONE("電話番号"), EMAIL("メール"), ADDRESS("住所"), MEMO("メモ"), GROUP("グループ"), TAGS("タグ"),
        // スプレッドシート連携（D-024）
        CHECK("架電チェック"), STATUS("ステータス"), LAST_CALL("最終架電"), NEXT_CALL("次回架電予定"), SALES_REP("担当営業"),
        OTHER_COMPANY("他社利用"), BUDGET("余力"), CREDIT("信用"), LIST_SOURCE("リスト抽出元"), BIRTHDAY("生年月日"),
        PURCHASES("購入リスト"), DELIVERY("配信状況"), BEST_TIME("繋がりやすい時間帯"), CALL_COUNT("架電回数"),
        CHANNEL("LINE/SMS連携"), COMMAND("操作コマンド"),
    }

    /** 画面（架電中・連絡先）に出す追加の項目（元の見出しの名前で出す）。 */
    val EXTRA_FIELDS = listOf(
        Field.STATUS, Field.LAST_CALL, Field.NEXT_CALL, Field.CALL_COUNT, Field.BEST_TIME, Field.OTHER_COMPANY, Field.BUDGET, Field.CREDIT,
        Field.SALES_REP, Field.LIST_SOURCE, Field.PURCHASES, Field.DELIVERY, Field.CHANNEL, Field.BIRTHDAY, Field.CHECK,
    )

    /** 操作コマンド（V 列）。 */
    enum class Command { REGISTER, UPDATE, DELETE }

    data class ParsedContact(
        val name: String,
        val furigana: String = "",
        val company: String = "",
        val department: String = "",
        val phones: List<String> = emptyList(),
        val emails: List<String> = emptyList(),
        val address: String = "",
        val memo: String = "",
        val groups: List<String> = emptyList(),
        val tags: String = "",
        /** シートのステータス（結果コード。空・未架電・読めない言葉は null）と、元の文字。 */
        val statusCode: String? = null,
        val statusText: String = "",
        /** 追加の項目（見出し → 値）。空欄は入れない。 */
        val extras: List<Pair<String, String>> = emptyList(),
        /** 元の行のセル（書き出しで同じ並びに戻すため）。 */
        val raw: List<String> = emptyList(),
        val command: Command = Command.REGISTER,
    )

    enum class Status(val label: String) {
        NEW("新規登録"),
        DUPLICATE_EXISTING("既存と重複（登録しない）"),
        DUPLICATE_IN_FILE("ファイル内で重複（登録しない）"),
        ERROR("エラー（登録しない）"),
        UPDATE_EXISTING("既存を更新（操作コマンド「更新」）"),
        DELETE_EXISTING("既存を削除（操作コマンド「削除」）"),
    }

    data class Row(val rowNumber: Int, val contact: ParsedContact, val status: Status, val warnings: List<String>)

    data class Plan(
        val rows: List<Row>,
        val headerDetected: Boolean,
        val columns: List<Pair<Field, String>>,
        val truncated: Boolean,
        /** 見出し（1 行目）と、列 → 項目の対応（書き出し用）。見出しがない表では空。 */
        val headers: List<String> = emptyList(),
        val mapping: List<Pair<Int, Field>> = emptyList(),
    ) {
        val toImport: List<Row> get() = rows.filter { it.status == Status.NEW }
        val toUpdate: List<Row> get() = rows.filter { it.status == Status.UPDATE_EXISTING }
        val toDelete: List<Row> get() = rows.filter { it.status == Status.DELETE_EXISTING }
        fun count(s: Status) = rows.count { it.status == s }
        val warningCount: Int get() = rows.count { it.status == Status.NEW && it.warnings.isNotEmpty() }
    }

    const val MAX_ROWS = 5000

    // 判定は上から順（先に当たったものを使う）。「チェック時の日時」が「架電チェック」に、「メール/ライン」が「メール」に
    // 間違って当たらないよう、長い・特有の言葉を先に置く。
    private val headerRules: List<Pair<Field, List<String>>> = listOf(
        Field.COMMAND to listOf("操作コマンド", "コマンド", "操作"),
        Field.LAST_CALL to listOf("最終架電", "チェック時の日時", "チェック時", "最終", "架電日"),
        Field.NEXT_CALL to listOf("次回架電", "次回", "コールバック"),
        Field.CALL_COUNT to listOf("架電回数", "回数"),
        Field.CHECK to listOf("架電チェック", "完了", "処理済", "架電済", "check"),
        Field.STATUS to listOf("架電ステータス", "ステータス", "status", "架電結果", "結果"),
        Field.DELIVERY to listOf("配信状況", "配信"),
        Field.CHANNEL to listOf("メール/ライン", "line/sms", "ライン", "line", "連携"),
        Field.OTHER_COMPANY to listOf("他社利用", "他社"),
        Field.BUDGET to listOf("余力", "予算"),
        Field.CREDIT to listOf("信用", "属性"),
        Field.SALES_REP to listOf("担当営業", "営業担当", "営業"),
        Field.LIST_SOURCE to listOf("リスト抽出元", "抽出元", "リスト元", "流入元"),
        Field.BIRTHDAY to listOf("生年月日", "誕生日", "birthday"),
        Field.PURCHASES to listOf("購入リスト", "購入"),
        Field.BEST_TIME to listOf("繋がりやすい", "つながりやすい", "時間帯"),
        Field.FURIGANA to listOf("フリガナ", "ふりがな", "よみがな", "読み仮名", "読み", "よみ", "カナ", "kana", "phonetic"),
        Field.LAST_NAME to listOf("姓", "苗字", "名字", "last name", "lastname", "family name"),
        Field.FIRST_NAME to listOf("名", "first name", "firstname", "given name"),
        Field.NAME to listOf("名前", "氏名", "表示名", "フルネーム", "お名前", "name", "full name", "担当者"),
        Field.DEPARTMENT to listOf("部署", "部門", "所属", "department"),
        Field.COMPANY to listOf("会社", "会社名", "企業", "企業名", "組織", "法人名", "company", "organization"),
        Field.EMAIL to listOf("メール", "メアド", "mail", "email", "e-mail"),
        Field.ADDRESS to listOf("住所", "所在地", "address"),
        Field.MEMO to listOf("メモ", "備考", "note", "notes", "memo"),
        Field.GROUP to listOf("グループ", "group", "分類"),
        Field.TAGS to listOf("タグ", "tag", "tags"),
        Field.PHONE to listOf("電話", "tel", "携帯", "phone", "mobile", "番号", "fax"),
    )

    /** 見出し文字列から項目を判定する。郵便番号は電話番号にしない。 */
    fun detectField(header: String): Field? {
        // 全角・半角をそろえる（半角カナの「ﾒｰﾙｱﾄﾞﾚｽ」→「メールアドレス」、全角英数→半角）
        val h = java.text.Normalizer.normalize(header, java.text.Normalizer.Form.NFKC).trim().lowercase()
        if (h.isEmpty()) return null
        if (h.contains("郵便") || h.contains("zip") || h.contains("postal") || h.contains("〒")) return null
        for ((field, words) in headerRules) {
            val exact = words.any { h == it }
            val partial = field != Field.FIRST_NAME && field != Field.LAST_NAME && words.any { it.length >= 2 && h.contains(it) }
            if (exact || partial) {
                if (field == Field.PHONE && h.contains("fax")) return null // FAX は取り込まない
                if (field == Field.NAME && (h.contains("会社") || h.contains("企業") || h.contains("company"))) return Field.COMPANY
                return field
            }
        }
        return null
    }

    /** 比較用の番号キー（数字のみ・+81→0）。 */
    fun numberKey(number: String): String = AutomationPolicy.toDomestic(ContactMerger.normalize(number))

    /**
     * 電話番号セルの整形（自動クレンジング・2026-12-03 ユーザー指示）。戻り値：番号のリストと警告。
     * 全角数字→半角、ハイフン・空白・括弧などを除去、+81 → 0、Excel で消えた先頭の 0 を補う（例：9012345678 → 09012345678）。
     * 「*」「#」を含むものはそのまま（警告を付ける）。
     */
    fun cleanPhones(cell: Cell, bands: com.dendentel.app.screening.BandMaster? = null): Pair<List<String>, List<String>> {
        val warnings = mutableListOf<String>()
        val text = java.text.Normalizer.normalize(cell.text, java.text.Normalizer.Form.NFKC)
        val parts = text.split('\n', '/', '、', ';', '|').map { it.trim().removePrefix("'").trim() }.filter { it.isNotEmpty() }
        val result = parts.map { p ->
            if (p.any { it == '*' || it == '#' }) return@map p
            val digits = p.filter { it.isDigit() }
            var n = if (p.startsWith("+")) "+$digits" else digits
            if (n.startsWith("+81")) n = "0" + n.removePrefix("+81").removePrefix("0")
            if (n.all { it.isDigit() } && (n.length == 9 || n.length == 10) && !n.startsWith("0")) {
                warnings.add("「$p」の先頭に 0 を補いました（Excel で消えた可能性）")
                n = "0$n"
            }
            n.ifEmpty { p }
        }
        result.forEach { n ->
            when (AutomationPolicy.checkNumber(n)) {
                AutomationPolicy.NumberCheck.OK -> {
                    // 番号スクリーニング（F23 第 1 段階・D-032）。番号計画との食い違いを警告にする（登録は止めない）。
                    val s = com.dendentel.app.screening.NumberScreener.screen(n, bands)
                    s.issues.forEach { issue ->
                        when (issue) {
                            com.dendentel.app.screening.Issue.LENGTH ->
                                warnings.add("「$n」は${s.type.label}の桁数と合いません")
                            com.dendentel.app.screening.Issue.RESERVED_CODE ->
                                warnings.add("「$n」は実際には使われない番号です（番号計画では ${s.type.label} の 4 桁目に 0 は使いません）")
                            com.dendentel.app.screening.Issue.UNASSIGNED ->
                                warnings.add("「$n」は指定されていない番号帯です（基準日 ${s.basis.ifEmpty { "不明" }}）")
                            else -> Unit
                        }
                    }
                }
                AutomationPolicy.NumberCheck.INVALID -> warnings.add("「$n」は電話番号の形式か確認してください")
                else -> warnings.add("「$n」は緊急・特殊番号です（自動発信の対象外）")
            }
        }
        return result to warnings
    }

    private val DATE_FIELDS = setOf(Field.LAST_CALL, Field.NEXT_CALL, Field.BIRTHDAY)

    /** Excel の日付のシリアル値（1900 年方式）→「yyyy/MM/dd」または「yyyy/MM/dd HH:mm」。数でなければそのまま。 */
    fun excelDate(v: String): String {
        val d = v.toDoubleOrNull() ?: return v
        if (d < 1 || d > 200000) return v
        val days = kotlin.math.floor(d).toLong()
        val date = java.time.LocalDate.of(1899, 12, 30).plusDays(days)
        val minutes = kotlin.math.round((d - days) * 24 * 60).toInt()
        val ds = "%04d/%02d/%02d".format(date.year, date.monthValue, date.dayOfMonth)
        return if (minutes in 1 until 1440) ds + " %02d:%02d".format(minutes / 60, minutes % 60) else ds
    }

    /** 操作コマンドの文字 → コマンド。空は「登録」。読めない言葉は null。 */
    fun parseCommand(text: String): Command? {
        val t = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC).trim()
        return when (t) {
            "", "登録", "新規", "追加" -> Command.REGISTER
            "更新", "上書き" -> Command.UPDATE
            "削除" -> Command.DELETE
            else -> null
        }
    }

    fun plan(
        table: List<List<Cell>>,
        existingNumberKeys: Set<String>,
        existingNames: Set<String>,
        /** 番号帯マスター（F23 第 1 段階・D-032）。null なら番号帯の判定をしない。 */
        bands: com.dendentel.app.screening.BandMaster? = null,
    ): Plan {
        if (table.isEmpty()) return Plan(emptyList(), false, emptyList(), false)
        val header = table.first()
        val detected = header.mapIndexed { i, c -> i to detectField(c.text) }.filter { it.second != null }
            .map { it.first to it.second!! }
        val hasHeader = detected.any { it.second == Field.NAME || it.second == Field.PHONE || it.second == Field.LAST_NAME || it.second == Field.COMPANY }
        val mapping: List<Pair<Int, Field>> = if (hasHeader) detected else listOf(0 to Field.NAME, 1 to Field.PHONE, 2 to Field.COMPANY)
        val dataRows = if (hasHeader) table.drop(1) else table
        val truncated = dataRows.size > MAX_ROWS
        val seen = mutableSetOf<String>()
        val seenNames = mutableSetOf<String>()

        val dateCols = mapping.filter { it.second in DATE_FIELDS }.map { it.first }.toSet()
        val rows = dataRows.take(MAX_ROWS).mapIndexed { idx, rawCells ->
            // Excel の日付（シリアル値）は「2026/11/17」の形に直す（元の行にも直した値を残す）
            val cells = rawCells.mapIndexed { i, c -> if (i in dateCols && c.numeric) Cell(excelDate(c.text)) else c }
            val rowNumber = idx + if (hasHeader) 2 else 1
            fun values(f: Field) = mapping.filter { it.second == f }.mapNotNull { cells.getOrNull(it.first) }
            fun text(f: Field) = values(f).joinToString(" ") { it.text.trim() }.trim()
            val warnings = mutableListOf<String>()
            val phones = mutableListOf<String>()
            values(Field.PHONE).forEach { c -> val (p, w) = cleanPhones(c, bands); phones += p; warnings += w }
            val distinctPhones = phones.distinctBy { numberKey(it) }
            var name = text(Field.NAME).ifEmpty { listOf(text(Field.LAST_NAME), text(Field.FIRST_NAME)).filter { it.isNotEmpty() }.joinToString(" ") }
            val company = text(Field.COMPANY)
            if (name.isEmpty() && company.isNotEmpty()) {
                name = company
                warnings.add("名前が空のため会社名を名前にしました")
            }
            // メール：「@」を含むものだけ登録する（v0.7.0。架電中の小窓・電話帳に表示する）
            val mailParts = values(Field.EMAIL).flatMap { it.text.split('\n', ';', ',', '、', ' ', '　', '/', '／') }.map { it.trim() }.filter { it.isNotEmpty() }
            val emails = mailParts.filter { it.contains('@') }.distinctBy { it.lowercase() }
            mailParts.filterNot { it.contains('@') }.forEach { warnings.add("「$it」はメールアドレスではないため登録しません") }
            // シートのステータス・追加の項目・操作コマンド（D-024）
            val statusText = text(Field.STATUS)
            val statusCode = com.dendentel.app.data.SheetStatus.parse(statusText)
            if (statusText.isNotEmpty() && statusCode == null && java.text.Normalizer.normalize(statusText, java.text.Normalizer.Form.NFKC).trim() != com.dendentel.app.data.SheetStatus.NOT_CALLED) {
                warnings.add("ステータス「$statusText」は読めませんでした（表示だけ残します）")
            }
            val extras = EXTRA_FIELDS.flatMap { f ->
                mapping.filter { it.second == f }.mapNotNull { (i, _) ->
                    val v = cells.getOrNull(i)?.text?.trim().orEmpty()
                    val label = if (hasHeader) header.getOrNull(i)?.text?.trim().orEmpty().ifEmpty { f.label } else f.label
                    if (v.isEmpty()) null else label to v
                }
            }
            val commandText = text(Field.COMMAND)
            val command = parseCommand(commandText) ?: Command.REGISTER.also { warnings.add("操作コマンド「$commandText」は読めないため「登録」として扱います") }
            val bucketGroup = com.dendentel.app.data.SheetStatus.bucket(statusCode)?.groupName
            val contact = ParsedContact(
                name = name,
                furigana = text(Field.FURIGANA),
                company = company,
                department = text(Field.DEPARTMENT),
                phones = distinctPhones,
                emails = emails,
                address = text(Field.ADDRESS),
                memo = values(Field.MEMO).joinToString("\n") { it.text.trim() }.trim(),
                groups = (values(Field.GROUP).flatMap { it.text.split(',', '、', ';', '/') }.map { it.trim() }.filter { it.isNotEmpty() } + listOfNotNull(bucketGroup)).distinct(),
                tags = values(Field.TAGS).joinToString(",") { it.text.trim() }.trim(','),
                statusCode = statusCode,
                statusText = statusText,
                extras = extras,
                raw = cells.map { it.text },
                command = command,
            )
            val keys = distinctPhones.map { numberKey(it) }.filter { it.isNotEmpty() }
            val existsAlready = keys.any { it in existingNumberKeys } || (keys.isEmpty() && name in existingNames)
            val status = when {
                command == Command.DELETE && existsAlready -> Status.DELETE_EXISTING
                command == Command.DELETE -> { warnings.add("削除する相手が見つかりません"); Status.ERROR }
                name.isEmpty() -> { warnings.add("名前がありません"); Status.ERROR }
                command == Command.UPDATE && existsAlready -> Status.UPDATE_EXISTING
                keys.any { it in existingNumberKeys } -> Status.DUPLICATE_EXISTING
                keys.isEmpty() && name in existingNames -> Status.DUPLICATE_EXISTING
                keys.any { it in seen } -> Status.DUPLICATE_IN_FILE
                keys.isEmpty() && name in seenNames -> Status.DUPLICATE_IN_FILE
                else -> Status.NEW
            }
            if (status == Status.NEW) { seen += keys; seenNames += name }
            if (status == Status.NEW && distinctPhones.isEmpty()) warnings.add("電話番号がありません")
            Row(rowNumber, contact, status, warnings)
        }
        val columns = mapping.map { (i, f) -> f to (if (hasHeader) header.getOrNull(i)?.text.orEmpty() else "${i + 1}列目") }
        return Plan(rows, hasHeader, columns, truncated, headers = if (hasHeader) header.map { it.text } else emptyList(), mapping = mapping)
    }

    /** 登録済みの人に追加するメール（空欄のときだけ・2026-12-02 ユーザー指示 D-021）。 */
    data class EmailFill(val contactId: Long, val name: String, val emails: List<String>)

    /**
     * 「既存と重複」の行のうち、登録済みの人（アプリの中の連絡先）のメールが空欄で、表にメールがあるものを選ぶ。
     * - 端末の電話帳の連絡先は変更しない（書き込むと Google に同期されることがあるため）。
     * - すでにメールがある人は変更しない（上書きしない）。名前・電話番号など他の項目も変えない。
     * - 同じ人に複数の行が当たったときは、先の行を使う。
     */
    fun emailFills(rows: List<Row>, existing: List<com.dendentel.app.contacts.Contact>): List<EmailFill> {
        val byKey = HashMap<String, com.dendentel.app.contacts.Contact>()
        val byName = HashMap<String, com.dendentel.app.contacts.Contact>()
        existing.filter { it.inApp }.forEach { c ->
            c.phoneNumbers.forEach { n -> numberKey(n).takeIf { it.isNotEmpty() }?.let { byKey.putIfAbsent(it, c) } }
            byName.putIfAbsent(c.displayName.trim(), c)
        }
        val done = mutableSetOf<Long>()
        return rows.filter { it.status == Status.DUPLICATE_EXISTING && it.contact.emails.isNotEmpty() }.mapNotNull { r ->
            val keys = r.contact.phones.map { numberKey(it) }.filter { it.isNotEmpty() }
            val c = if (keys.isNotEmpty()) keys.firstNotNullOfOrNull { byKey[it] } else byName[r.contact.name.trim()]
            if (c == null || c.emails.isNotEmpty() || !done.add(c.id)) null else EmailFill(c.id, c.displayName, r.contact.emails)
        }
    }

    /** 見本 CSV（架空のデータ）。 */
    fun sampleCsv(): String = "﻿" + listOf(
        "名前,フリガナ,会社,部署,電話番号,電話番号2,メール,住所,メモ,グループ,タグ",
        "山田 太郎,ヤマダ タロウ,サンプル株式会社,営業部,090-0000-0001,03-0000-0001,taro@example.com,東京都千代田区,初回訪問済み,既存顧客,重要",
        "佐藤 花子,サトウ ハナコ,テスト商事,,080-0000-0002,,,,,見込み客,",
    ).joinToString("\r\n") + "\r\n"
}
