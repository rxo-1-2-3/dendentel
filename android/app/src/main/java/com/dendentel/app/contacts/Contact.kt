package com.dendentel.app.contacts

/** 画面表示用の連絡先（読み取り専用）。電話番号は文字列で保持する。 */
data class Contact(
    val id: Long,
    val displayName: String,
    val phoneNumbers: List<String>,
    val company: String = "",
    /** アプリの中だけに保存した連絡先（一括登録分・D-016）。端末の電話帳にはない。 */
    val inApp: Boolean = false,
    /** メールアドレス（表示用・2026-12-02 ユーザー要望）。 */
    val emails: List<String> = emptyList(),
    /** 取り込んだシートのステータス（結果コード）と追加の項目（見出し → 値）。アプリの中の連絡先だけ（D-024）。 */
    val sheetStatus: String = "",
    val extras: List<Pair<String, String>> = emptyList(),
    /** フリガナ（アプリの中の連絡先だけ）。名前順の並べ替えに使う。 */
    val furigana: String = "",
)

/** アプリ内の連絡先（[com.dendentel.app.data.AppContact]）と画面用の連絡先の変換。ID は負の数にして端末の連絡先と区別する。 */
object AppContacts {
    fun contactId(rowId: Long): Long = -rowId
    fun rowId(contactId: Long): Long = -contactId
    fun isApp(contactId: Long): Boolean = contactId < 0

    fun toContact(a: com.dendentel.app.data.AppContact): Contact = Contact(
        id = contactId(a.id),
        displayName = a.name,
        phoneNumbers = a.phones.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { ContactMerger.normalize(it) },
        company = a.company,
        inApp = true,
        emails = a.emails.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
        sheetStatus = a.sheetStatus,
        extras = com.dendentel.app.data.Packed.unpairs(a.extras),
        furigana = a.furigana,
    )

    /** 架電中の画面・小窓に出す 1 行の要約（ステータス・他社利用・余力・信用・繋がりやすい時間帯 など）。 */
    fun summary(c: Contact, max: Int = 6): String =
        c.extras.filter { (k, _) -> !k.contains("チェック") && !k.contains("完了") }.take(max).joinToString("・") { (k, v) -> "$k：$v" }
}

/** Android に依存しない純粋なロジック（単体テスト対象）。 */
object ContactMerger {

    /**
     * 連絡先 ID→名前 と (ID, 番号) の組を 1 件の連絡先にまとめる。
     * 名前の順序は保持し、同一連絡先内の重複番号（区切り記号違いを含む）は 1 つにまとめる。
     */
    fun merge(
        names: Map<Long, String>,
        numbers: List<Pair<Long, String>>,
        companies: Map<Long, String> = emptyMap(),
        emails: List<Pair<Long, String>> = emptyList(),
        /** 端末の電話帳に入っているフリガナ（本人のデータ・D-036）。 */
        phonetics: Map<Long, String> = emptyMap(),
    ): List<Contact> {
        val byId = numbers.groupBy({ it.first }, { it.second })
        val mailById = emails.groupBy({ it.first }, { it.second.trim() })
        return names.map { (id, name) ->
            val distinct = byId[id].orEmpty()
                .distinctBy { normalize(it) }
            Contact(
                id = id,
                displayName = name,
                phoneNumbers = distinct,
                company = companies[id].orEmpty(),
                emails = mailById[id].orEmpty().filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
                furigana = phonetics[id].orEmpty(),
            )
        }
    }

    /** 名前または番号の部分一致で絞り込む。番号はハイフン・空白を無視して比較する。 */
    fun filter(contacts: List<Contact>, query: String): List<Contact> {
        val q = query.trim()
        if (q.isEmpty()) return contacts
        val qDigits = normalize(q)
        return contacts.filter { c ->
            c.displayName.contains(q, ignoreCase = true) ||
                c.company.contains(q, ignoreCase = true) ||
                c.emails.any { it.contains(q, ignoreCase = true) } ||
                (qDigits.isNotEmpty() && c.phoneNumbers.any { normalize(it).contains(qDigits) })
        }
    }

    /** 比較用に数字と先頭の + だけを残す（表示用の値は変更しない）。 */
    fun normalize(number: String): String {
        val trimmed = number.trim()
        val digits = trimmed.filter { it.isDigit() }
        return if (trimmed.startsWith("+")) "+$digits" else digits
    }
}

/** 連絡先の並び（2026-12-03 ユーザー要望：リストの順と名前順の切り替え）。Android 非依存。 */
object ContactOrder {
    private val collator: java.text.Collator = java.text.Collator.getInstance(java.util.Locale.JAPANESE)

    /**
     * 名前順の読み（全角・半角はそろえる）。
     * @param corrected 人が直したフリガナ（D-037）。あればこれを使う。次に取り込んだ・端末のフリガナ、最後に氏名
     */
    fun sortKey(c: Contact, corrected: String = ""): String =
        java.text.Normalizer.normalize(
            corrected.ifBlank { c.furigana }.ifBlank { c.displayName },
            java.text.Normalizer.Form.NFKC,
        ).trim()

    /**
     * byName=false はそのまま（端末の連絡先 → 一括登録した連絡先を取り込んだ行の順）。true は名前順（a〜z・あいうえお順）。
     * @param corrected 連絡先 ID → 人が直したフリガナ（D-037）。並べ替えにも反映する
     */
    fun sort(list: List<Contact>, byName: Boolean, corrected: Map<Long, String> = emptyMap()): List<Contact> =
        if (!byName) list else list.sortedWith { a, b ->
            collator.compare(sortKey(a, corrected[a.id].orEmpty()), sortKey(b, corrected[b.id].orEmpty()))
        }
}
