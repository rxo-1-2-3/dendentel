package com.dendentel.app.report

/**
 * 日報の組み立て（D-053・2026-12-14 ユーザー要望）。Android 非依存・単体テスト対象。
 *
 * ユーザーが毎日書いている形をそのまま作る。
 *
 * ```
 * 12/14
 *
 * 【アポ📞】
 * 山田様　エルメ登録済
 *
 * 【契約🤝】
 * 佐藤様　入金
 *
 * 【現客】
 * 鈴木様　14時に電話　立花
 * 高橋様　◯日午前中→営業〇〇が対応「補足」
 * ```
 *
 * 決まり：
 * - `（　）` は入力（人名）。行はいくつでも足せる。
 * - `「　」` はタグ選択。1 行にいくつでも並べられる（例：何時に電話→担当）。
 * - `「　「　」」` は入れ子。タグの中にさらに項目を入れる（`親「子」` と書き出す）。
 * - タグは好きなものを足せる（[Section] ごとに持つ）。
 */
object DailyReport {

    /** 日報の 3 つの区分。順番は画面と書き出しの並び。 */
    enum class Section(val key: String, val title: String) {
        APPO("appo", "【アポ📞】"),
        CONTRACT("contract", "【契約🤝】"),
        CURRENT("current", "【現客】"),
        ;

        companion object {
            fun of(key: String): Section? = entries.firstOrNull { it.key == key }
        }
    }

    /**
     * 1 つのタグ。[sub] が入ると `親「子」` の形になる（`「　「　」」`）。
     */
    data class Tag(val label: String, val sub: String = "") {
        val text: String get() = if (sub.isBlank()) label else "$label「$sub」"
    }

    /** 1 行ぶん。`（名前）様　「タグ」「タグ」…`。 */
    data class Entry(val name: String, val tags: List<Tag> = emptyList()) {
        /** 書き出す 1 行。名前が空の行は出さない（[render] で落とす）。 */
        val text: String
            get() = (listOf(honorific(name)) + tags.map { it.text })
                .filter { it.isNotBlank() }
                .joinToString(SEP)
    }

    /** 日付の書き方。 */
    enum class DateStyle(val label: String) {
        SHORT("12/14"),
        FULL("2026/12/14"),
        DATETIME("日時指定"),
    }

    /** 列の区切り（全角スペース）。ユーザーの書き方に合わせる。 */
    const val SEP = "　"

    /** 「様」を付ける。すでに敬称が付いていれば足さない。 */
    fun honorific(name: String): String {
        val n = name.trim()
        if (n.isEmpty()) return ""
        return if (HONORIFICS.any { n.endsWith(it) }) n else n + "様"
    }

    private val HONORIFICS = listOf("様", "さま", "さん", "君", "殿", "御中")

    /**
     * 日報の本文を作る。
     *
     * @param header 1 行目に出す日付（すでに整形済みの文字列）
     * @param entries 区分ごとの行。名前が空の行は落とす
     * @param includeEmptySections 行が 1 つも無い区分も見出しだけ出すか（既定：出す。ユーザーの書き方に合わせる）
     */
    fun render(
        header: String,
        entries: Map<Section, List<Entry>>,
        includeEmptySections: Boolean = true,
    ): String {
        val sb = StringBuilder()
        if (header.isNotBlank()) {
            sb.append(header.trim()).append("\n")
        }
        Section.entries.forEach { section ->
            val rows = entries[section].orEmpty().filter { it.name.isNotBlank() }
            if (rows.isEmpty() && !includeEmptySections) return@forEach
            sb.append("\n").append(section.title).append("\n")
            rows.forEach { sb.append(it.text).append("\n") }
        }
        return sb.toString().trimEnd('\n') + "\n"
    }

    /**
     * 複数の日をつなげて 1 つの文面にする（D-056・2026-12-15 ユーザー要望「すべてつなげてコピー」）。
     * 日ごとに「日付＋3 区分」の固まりを作り、空行ではさんで並べる。古い日から新しい日の順。
     *
     * @param days 「1 行目に出す日付」と「その日の行」の組を、出したい順に並べたもの
     * @param includeEmptySections 行が無い区分の見出しも出すか
     * @param skipEmptyDays 1 行も無い日を飛ばすか（既定：飛ばす）
     */
    fun renderDays(
        days: List<Pair<String, Map<Section, List<Entry>>>>,
        includeEmptySections: Boolean = true,
        skipEmptyDays: Boolean = true,
    ): String {
        val blocks = days.mapNotNull { (header, entries) ->
            val any = entries.values.any { rows -> rows.any { it.name.isNotBlank() } }
            if (!any && skipEmptyDays) null
            else render(header, entries, includeEmptySections)
        }
        return blocks.joinToString("\n")
    }

    /** 1 行に出すタグ欄の数（D-055）。1〜7。 */
    const val MIN_SLOTS = 1
    const val MAX_SLOTS = 7

    /** 欄の数に合わせてタグを切り詰める。 */
    fun fitSlots(tags: List<Tag>, slots: Int): List<Tag> = tags.take(slots.coerceIn(MIN_SLOTS, MAX_SLOTS))

    // ---- 保存のための文字列化（DB には 1 列で入れる） ----

    /** タグどうしの区切り。本文に出ない制御文字を使う。 */
    private const val TAG_SEP = "\u0001"

    /** 入れ子の区切り（`親\u0002子`）。 */
    private const val SUB_SEP = "\u0002"

    /** タグの並びを 1 つの文字列にする。 */
    fun encodeTags(tags: List<Tag>): String = tags
        .filter { it.label.isNotBlank() }
        .joinToString(TAG_SEP) { if (it.sub.isBlank()) it.label else it.label + SUB_SEP + it.sub }

    /** [encodeTags] の逆。壊れた値は落とす。 */
    fun decodeTags(raw: String): List<Tag> {
        if (raw.isBlank()) return emptyList()
        return raw.split(TAG_SEP).mapNotNull { part ->
            if (part.isBlank()) return@mapNotNull null
            val i = part.indexOf(SUB_SEP)
            if (i < 0) Tag(part) else Tag(part.take(i), part.substring(i + SUB_SEP.length))
        }
    }

    /** 画面に出す初期のタグ（ユーザーが 2026-12-14 に指定したもの）。足すのも消すのも自由。 */
    val DEFAULT_TAGS: Map<Section, List<String>> = mapOf(
        Section.APPO to listOf("エルメ未登録", "エルメ登録済"),
        Section.CONTRACT to listOf("未入金", "入金"),
        Section.CURRENT to listOf(
            "◯日午前中→営業〇〇が対応",
            "明日再度",
            "一週間がご多忙",
            "再度クロージング",
            "他者の損失を切る",
            "余力次第",
            "不在",
            "今週銘柄提供",
            "利益確約済み",
        ),
    )

    /** 担当のタグ（2026-12-15 ユーザー要望・D-057）。どの区分でも使うので 3 区分すべてに入れる。 */
    val STAFF_TAGS: List<String> = listOf("立花", "成瀬", "水元", "小野田")

    /**
     * 初期タグの版。足したタグを**一度だけ**入れるために使う。
     * 設定 `reportTagsRev` に入れた版を控え、それより後の版で足した分だけを入れる
     * （ユーザーが消したタグを勝手に戻さないため）。
     */
    const val TAGS_REV = 3

    /** 版ごとに足したタグ。1＝最初の 14 個（D-053）、2＝担当 4 人（D-057）。 */
    private val TAG_REVISIONS: Map<Int, Map<Section, List<String>>> = mapOf(
        1 to DEFAULT_TAGS,
        2 to Section.entries.associateWith { STAFF_TAGS },
    )

    /**
     * 版ごとに**消す**タグ（D-058）。3＝現客の「営業立花」（担当の「立花」と二重のため・ユーザー判断）。
     * 消すのは選べるタグだけで、すでに書いた行の文字はそのまま残す。
     */
    private val TAG_REMOVALS: Map<Int, Map<Section, List<String>>> = mapOf(
        3 to mapOf(Section.CURRENT to listOf("営業立花")),
    )

    /** [since] より後の版で消すことにしたタグを返す。 */
    fun tagsToRemove(since: Int): Map<Section, List<String>> {
        val out = LinkedHashMap<Section, MutableList<String>>()
        TAG_REMOVALS.keys.sorted().filter { it > since }.forEach { rev ->
            TAG_REMOVALS.getValue(rev).forEach { (section, labels) ->
                labels.forEach { label ->
                    if (label !in out[section].orEmpty()) out.getOrPut(section) { mutableListOf() }.add(label)
                }
            }
        }
        return out.filterValues { it.isNotEmpty() }
    }

    /**
     * [since] より後の版で足されたタグのうち、[existing]（いま入っているタグ）に無いものを返す。
     * 同じ名前は入れない。戻り値が空なら足すものは無い。
     */
    fun tagsToSeed(since: Int, existing: Map<Section, List<String>>): Map<Section, List<String>> {
        val out = LinkedHashMap<Section, MutableList<String>>()
        TAG_REVISIONS.keys.sorted().filter { it > since }.forEach { rev ->
            TAG_REVISIONS.getValue(rev).forEach { (section, labels) ->
                labels.forEach { label ->
                    val have = existing[section].orEmpty() + out[section].orEmpty()
                    if (label !in have) out.getOrPut(section) { mutableListOf() }.add(label)
                }
            }
        }
        return out.filterValues { it.isNotEmpty() }
    }
}
