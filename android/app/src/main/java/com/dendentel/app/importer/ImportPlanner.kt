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
 */
object ImportPlanner {

    enum class Field(val label: String) {
        NAME("名前"), LAST_NAME("姓"), FIRST_NAME("名"), FURIGANA("フリガナ"), COMPANY("会社"), DEPARTMENT("部署"),
        PHONE("電話番号"), EMAIL("メール"), ADDRESS("住所"), MEMO("メモ"), GROUP("グループ"), TAGS("タグ"),
    }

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
    )

    enum class Status(val label: String) {
        NEW("新規登録"),
        DUPLICATE_EXISTING("既存と重複（登録しない）"),
        DUPLICATE_IN_FILE("ファイル内で重複（登録しない）"),
        ERROR("エラー（登録しない）"),
    }

    data class Row(val rowNumber: Int, val contact: ParsedContact, val status: Status, val warnings: List<String>)

    data class Plan(
        val rows: List<Row>,
        val headerDetected: Boolean,
        val columns: List<Pair<Field, String>>,
        val truncated: Boolean,
    ) {
        val toImport: List<Row> get() = rows.filter { it.status == Status.NEW }
        fun count(s: Status) = rows.count { it.status == s }
        val warningCount: Int get() = rows.count { it.status == Status.NEW && it.warnings.isNotEmpty() }
    }

    const val MAX_ROWS = 5000

    private val headerRules: List<Pair<Field, List<String>>> = listOf(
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
        val h = header.trim().lowercase().replace("　", " ")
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

    /** 電話番号セルの整形。戻り値：番号のリストと警告。 */
    fun cleanPhones(cell: Cell): Pair<List<String>, List<String>> {
        val warnings = mutableListOf<String>()
        val parts = cell.text.split('\n', '/', '／', '、', ';', '；', '|').map { it.trim().removePrefix("'").trim() }.filter { it.isNotEmpty() }
        val result = parts.map { p ->
            val digitsOnly = p.all { it.isDigit() }
            if (digitsOnly && (p.length == 9 || p.length == 10) && !p.startsWith("0")) {
                warnings.add("「$p」の先頭に 0 を補いました（Excel で消えた可能性）")
                "0$p"
            } else p
        }
        result.forEach { n ->
            when (AutomationPolicy.checkNumber(n)) {
                AutomationPolicy.NumberCheck.OK -> Unit
                AutomationPolicy.NumberCheck.INVALID -> warnings.add("「$n」は電話番号の形式か確認してください")
                else -> warnings.add("「$n」は緊急・特殊番号です（自動発信の対象外）")
            }
        }
        return result to warnings
    }

    fun plan(
        table: List<List<Cell>>,
        existingNumberKeys: Set<String>,
        existingNames: Set<String>,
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

        val rows = dataRows.take(MAX_ROWS).mapIndexed { idx, cells ->
            val rowNumber = idx + if (hasHeader) 2 else 1
            fun values(f: Field) = mapping.filter { it.second == f }.mapNotNull { cells.getOrNull(it.first) }
            fun text(f: Field) = values(f).joinToString(" ") { it.text.trim() }.trim()
            val warnings = mutableListOf<String>()
            val phones = mutableListOf<String>()
            values(Field.PHONE).forEach { c -> val (p, w) = cleanPhones(c); phones += p; warnings += w }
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
            val contact = ParsedContact(
                name = name,
                furigana = text(Field.FURIGANA),
                company = company,
                department = text(Field.DEPARTMENT),
                phones = distinctPhones,
                emails = emails,
                address = text(Field.ADDRESS),
                memo = values(Field.MEMO).joinToString("\n") { it.text.trim() }.trim(),
                groups = values(Field.GROUP).flatMap { it.text.split(',', '、', ';', '/') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                tags = values(Field.TAGS).joinToString(",") { it.text.trim() }.trim(','),
            )
            val keys = distinctPhones.map { numberKey(it) }.filter { it.isNotEmpty() }
            val status = when {
                name.isEmpty() -> { warnings.add("名前がありません"); Status.ERROR }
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
        return Plan(rows, hasHeader, columns, truncated)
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
