package com.dendentel.app.export

import com.dendentel.app.contacts.AppContacts
import com.dendentel.app.data.AppContact
import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.GroupMember

/**
 * Google 連絡先（Google Contacts）とのやりとり（2026-12-28 ユーザー要望・D-069）。
 *
 * Google 連絡先が読み書きする CSV の列に、このアプリの持ちものを当てはめる。
 * 書き出せば Google 連絡先にそのまま取り込め、Google から出した CSV も読める。
 *
 * **列の名前について**：Google の形式は `E-mail 1 - Type` のように**半角のハイフンを空白で挟む**。
 * 資料によっては見た目の似た別の字（ダッシュ `–`）で書かれていることがあるので、
 * 読み込むときは**どちらでも受け取る**（[normalizeHeader]）。書き出すときは Google の形に合わせる。
 *
 * **当てはめ方**
 * | このアプリ | Google 連絡先 |
 * |---|---|
 * | 氏名 | `Name`、空白で分けて `Family Name` / `Given Name` |
 * | フリガナ | `Yomi Name`、同じく `Family Name Yomi` / `Given Name Yomi` |
 * | 会社 | `Organization 1 - Name` |
 * | 部署 | `Organization 1 - Department` |
 * | 電話（改行区切り・最大 9） | `Phone 1..9 - Value`（種類は番号から見当をつける） |
 * | メール（改行区切り・最大 3） | `E-mail 1..3 - Value` |
 * | 住所 | `Address 1 - Formatted` |
 * | メモ | `Notes` |
 * | グループ（複数なら ` ::: ` でつなぐ） | `Group Membership` |
 * | 顧客ID | `Custom Field 1 - Value`（種類は「顧客ID」） |
 *
 * 当てはめ先の無い列（誕生日・性別・続柄・ウェブサイトなど）は空のまま出す。
 * **列は 1 つも減らさない。** Google 側の取り込みで列の並びが狂わないようにするため。
 */
object GoogleContacts {

    const val MIME = "text/csv"

    /** 1 人ぶんの電話を何件まで出せるか。 */
    const val MAX_PHONES = 9

    /** 1 人ぶんのメールを何件まで出せるか。 */
    const val MAX_EMAILS = 3

    /** Google 連絡先の列（この並びのまま出す）。 */
    val HEADERS: List<String> = buildList {
        addAll(
            listOf(
                "Name", "Given Name", "Additional Name", "Family Name", "Yomi Name",
                "Given Name Yomi", "Additional Name Yomi", "Family Name Yomi",
                "Name Prefix", "Name Suffix", "Initials", "Nickname", "Short Name", "Maiden Name",
                "Birthday", "Gender", "Location", "Billing Information", "Directory Server",
                "Mileage", "Occupation", "Hobby", "Sensitivity", "Priority", "Subject",
                "Notes", "Group Membership",
            ),
        )
        for (i in 1..MAX_EMAILS) {
            add("E-mail $i - Type")
            add("E-mail $i - Value")
        }
        add("IM 1 - Type")
        add("IM 1 - Service")
        add("IM 1 - Value")
        for (i in 1..MAX_PHONES) {
            add("Phone $i - Type")
            add("Phone $i - Value")
        }
        for (i in 1..3) {
            addAll(
                listOf(
                    "Address $i - Type", "Address $i - Formatted", "Address $i - Street",
                    "Address $i - City", "Address $i - PO Box", "Address $i - Region",
                    "Address $i - Postal Code", "Address $i - Country", "Address $i - Extended Address",
                ),
            )
        }
        addAll(
            listOf(
                "Organization 1 - Type", "Organization 1 - Name", "Organization 1 - Yomi Name",
                "Organization 1 - Title", "Organization 1 - Department", "Organization 1 - Symbol",
                "Organization 1 - Location", "Organization 1 - Job Description",
            ),
        )
        for (i in 1..15) {
            add("Relation $i - Type")
            add("Relation $i - Value")
        }
        for (i in 1..5) {
            add("Website $i - Type")
            add("Website $i - Value")
        }
        for (i in 1..2) {
            add("Event $i - Type")
            add("Event $i - Value")
        }
        add("Custom Field 1 - Type")
        add("Custom Field 1 - Value")
    }

    /** 読み込むときに列の名前を揃える（ダッシュや全角の空白、大文字小文字の違いを吸収）。 */
    fun normalizeHeader(header: String): String =
        header.trim()
            .replace('\u2013', '-') // –
            .replace('\u2014', '-') // —
            .replace('\u30fc', '-') // ー
            .replace('\u3000', ' ')
            .replace(Regex("""\s*-\s*"""), " - ")
            .replace(Regex("""\s+"""), " ")
            .lowercase()

    /** 改行や `;` で区切られたものを 1 件ずつに分ける。 */
    fun unpack(packed: String): List<String> =
        packed.split('\n', '\r', ';').map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * 氏名を姓と名に分ける。空白で分かれていればそこで、無ければ姓だけにする。
     * 日本語の氏名は「姓 名」の並びが多いので、前を姓とする。
     */
    fun splitName(full: String): Pair<String, String> {
        val parts = full.trim().replace('\u3000', ' ').split(' ').filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "" to ""
            parts.size == 1 -> parts[0] to ""
            else -> parts[0] to parts.drop(1).joinToString(" ")
        }
    }

    /** 電話の種類を番号から見当づける。分からないものは勤務先にしておく。 */
    fun phoneType(index: Int, number: String): String {
        val digits = number.filter { it.isDigit() }
        val mobile = digits.startsWith("070") || digits.startsWith("080") || digits.startsWith("090") ||
            digits.startsWith("8170") || digits.startsWith("8180") || digits.startsWith("8190")
        return when {
            mobile -> "Mobile"
            index == 0 -> "Main"
            else -> "Work"
        }
    }

    /** 1 人ぶんの行を作る。[HEADERS] と同じ長さ・同じ並びで返す。 */
    fun row(
        contact: AppContact,
        groupName: String = "",
        customerNo: Int? = null,
    ): List<String> {
        val cells = HashMap<String, String>()
        fun put(header: String, value: String) {
            if (value.isNotBlank()) cells[header] = value
        }

        val (family, given) = splitName(contact.name)
        put("Name", contact.name)
        put("Family Name", family)
        put("Given Name", given)

        val (familyYomi, givenYomi) = splitName(contact.furigana)
        put("Yomi Name", contact.furigana)
        put("Family Name Yomi", familyYomi)
        put("Given Name Yomi", givenYomi)

        put("Notes", contact.memo)
        put("Group Membership", groupName)

        unpack(contact.emails).take(MAX_EMAILS).forEachIndexed { i, mail ->
            put("E-mail ${i + 1} - Type", if (i == 0) "Work" else "Other")
            put("E-mail ${i + 1} - Value", mail)
        }

        unpack(contact.phones).take(MAX_PHONES).forEachIndexed { i, number ->
            put("Phone ${i + 1} - Type", phoneType(i, number))
            put("Phone ${i + 1} - Value", number)
        }

        if (contact.address.isNotBlank()) {
            put("Address 1 - Type", "Work")
            put("Address 1 - Formatted", contact.address.replace("\n", " "))
        }

        put("Organization 1 - Name", contact.company)
        put("Organization 1 - Department", contact.department)
        if (contact.company.isNotBlank() || contact.department.isNotBlank()) {
            put("Organization 1 - Type", "Work")
        }

        customerNo?.let {
            put("Custom Field 1 - Type", "顧客ID")
            put("Custom Field 1 - Value", it.toString())
        }

        return HEADERS.map { cells[it].orEmpty() }
    }

    /** 1 人が複数のグループに入っているときの区切り（Google の書き方）。 */
    const val GROUP_SEP = " ::: "

    /**
     * 連絡先（[AppContact.id]）→ 入っているグループの名前。どのグループにも入っていない人は含まない。
     *
     * 必ず**所属（[GroupMember]）で引く**。一括登録は 100 件ずつのグループに分かれ、
     * どれも同じ `importBatchId` を持つので、一括登録の ID では 1 つに決まらない（D-072）。
     */
    fun groupNames(groups: List<GroupEntity>, members: List<GroupMember>): Map<Long, String> {
        val nameOf = groups.associate { it.id to it.name }
        return members.asSequence()
            .filter { AppContacts.isApp(it.contactId) && it.groupId in nameOf }
            .sortedBy { it.groupId }
            .groupBy({ AppContacts.rowId(it.contactId) }, { nameOf.getValue(it.groupId) })
            .mapValues { (_, names) -> names.distinct().joinToString(GROUP_SEP) }
    }

    /** 書き出す中身を作る。 */
    fun csv(
        contacts: List<AppContact>,
        groupOf: (AppContact) -> String = { "" },
        customerNoOf: (AppContact) -> Int? = { null },
    ): String = CsvExporter.csvOf(listOf(HEADERS) + contacts.map { row(it, groupOf(it), customerNoOf(it)) })

    // ---------------- 読み込み ----------------

    /** 読み込んだ 1 人ぶん。 */
    data class Imported(
        val name: String,
        val furigana: String,
        val company: String,
        val department: String,
        val phones: List<String>,
        val emails: List<String>,
        val address: String,
        val memo: String,
        val group: String,
    ) {
        val usable: Boolean get() = name.isNotBlank() || phones.isNotEmpty()
    }

    /**
     * Google 連絡先から出した CSV の 1 行を読む。
     * [headers] は見出しの行、[row] は中身の行（長さが違っても落ちない）。
     */
    fun parse(headers: List<String>, row: List<String>): Imported {
        val map = HashMap<String, String>()
        headers.forEachIndexed { i, h ->
            val v = row.getOrNull(i)?.trim().orEmpty()
            if (v.isNotEmpty()) map[normalizeHeader(h)] = v
        }
        fun get(vararg names: String): String =
            names.firstNotNullOfOrNull { map[normalizeHeader(it)] }.orEmpty()

        val name = get("Name").ifBlank {
            listOf(get("Family Name"), get("Given Name")).filter { it.isNotBlank() }.joinToString(" ")
        }
        val yomi = get("Yomi Name").ifBlank {
            listOf(get("Family Name Yomi"), get("Given Name Yomi")).filter { it.isNotBlank() }.joinToString(" ")
        }
        val phones = (1..MAX_PHONES).mapNotNull { map[normalizeHeader("Phone $it - Value")] }
            .flatMap { unpack(it) }.distinct()
        val emails = (1..MAX_EMAILS).mapNotNull { map[normalizeHeader("E-mail $it - Value")] }
            .flatMap { unpack(it) }.distinct()
        val address = get("Address 1 - Formatted").ifBlank {
            listOf(
                get("Address 1 - Postal Code"), get("Address 1 - Region"), get("Address 1 - City"),
                get("Address 1 - Street"), get("Address 1 - Extended Address"),
            ).filter { it.isNotBlank() }.joinToString(" ")
        }
        return Imported(
            name = name,
            furigana = yomi,
            company = get("Organization 1 - Name"),
            department = get("Organization 1 - Department"),
            phones = phones,
            emails = emails,
            address = address,
            memo = get("Notes"),
            group = get("Group Membership"),
        )
    }

    /** この見出しは Google 連絡先の形か。 */
    fun looksLikeGoogle(headers: List<String>): Boolean {
        val set = headers.map(::normalizeHeader).toSet()
        return normalizeHeader("Phone 1 - Value") in set &&
            (normalizeHeader("Name") in set || normalizeHeader("Family Name") in set)
    }

    fun fileName(stamp: String): String = "google_contacts_$stamp.csv"
}
