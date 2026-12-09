package com.dendentel.app.screening

/**
 * 国内の電話番号を、総務省の電気通信番号計画の構成どおりに判定する（Android 非依存・単体テスト対象）。
 * F23 第 1 段階（D-032）。外部への通信は一切しない（番号を外に送らない）。
 *
 * [事実] 番号の構成（出典：総務省「電気通信番号制度」電気通信番号の種別
 * <https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/index.html> 確認日 2026-12-09）：
 *
 * | 種別 | 構成 |
 * |---|---|
 * | 固定電話番号 | 0ABCDEFGHJ（10 桁） |
 * | 付加的役務電話番号 | 0AB0DEFGHJ(K)（AB は 12,17,18,57,80〈K あり〉,99） |
 * | データ伝送携帯電話番号 | 020CDEFGHJK（C は 0,4 を除く）／0200DEFGHJKLMN（14 桁） |
 * | 音声伝送携帯電話番号 | 060/070/080/090＋CDEFGHJK（C は 0 を除く・11 桁） |
 * | 無線呼出番号 | 0204DEFGHJK |
 * | 特定 IP 電話番号 | 050CDEFGHJK（C は 0 を除く） |
 * | FMC 電話番号 | 0600DEFGHJK |
 * | 特定接続電話番号 | 091CDE…（13 桁以下） |
 * | 事業者設備識別番号 | 00XY／002YZ（X は 0,2,9 を除く）／0091XY |
 * | 付加的役務識別番号 | 1XY（3 桁以上） |
 * | 緊急通報番号 | 110／118／119 |
 *
 * この判定は「番号計画に合っているか」だけを見る。実際に使われている番号かどうかは分からない。
 * 使われているかの判定（HLR 等の外部照会）は未実装・未承認（AP-11〜AP-16）。
 */
enum class NumberType(val label: String, val digits: Int?, val bandKey: String?) {
    /** 固定電話（0AB〜J）。番号帯の指定は「0＋市外局番＋市内局番」の 6 桁単位。 */
    FIXED("固定電話", 10, "固定"),
    MOBILE("携帯電話", 11, null),
    IP_PHONE("IP電話（050）", 11, "050"),
    DATA_MOBILE("M2M等専用（020）", 11, "020"),
    DATA_MOBILE_14("M2M等専用（0200）", 14, null),
    PAGER("無線呼出（0204）", 11, null),
    FMC("FMC（0600）", 11, null),
    TOLL_FREE("着信課金（0120）", 10, "0120"),
    TOLL_FREE_0800("着信課金（0800）", 11, "0800"),
    MSG_STORE("メッセージ蓄積・再生（0170）", 10, null),
    MASS_CALL("大量呼受付（0180）", 10, null),
    UNIFIED("統一番号（0570）", 10, "0570"),
    PREMIUM("情報料代理徴収（0990）", 10, "0990"),
    SPECIAL_CONNECT("特定接続電話番号（091）", null, null),
    CARRIER_PREFIX("事業者識別番号（00XY）", null, null),
    SERVICE("付加的役務識別番号（1XY）", null, null),
    EMERGENCY("緊急通報番号", 3, null),
    INTERNATIONAL("国際電話", null, null),
    UNKNOWN("不明", null, null),
    ;

    /** 自動発信の対象になりうる種別（緊急・特殊・事業者識別番号などは除く）。 */
    val callable: Boolean
        get() = this == FIXED || this == MOBILE || this == IP_PHONE || this == TOLL_FREE ||
            this == TOLL_FREE_0800 || this == UNIFIED || this == FMC
}

/** 番号に見つかった問題。空なら番号計画と矛盾しない。 */
enum class Issue(val label: String) {
    EMPTY("番号が空"),
    SYMBOL("* # などの記号を含む"),
    LENGTH("桁数が番号計画と合わない"),
    RESERVED_CODE("使われない番号構成（C コードが 0）"),
    UNASSIGNED("指定されていない番号帯"),
    LEADING_ZERO("先頭の 0 が欠けている可能性"),
    NO_MASTER("番号帯マスターが未投入"),
}

/**
 * 判定結果。
 * @param domestic 比較用の国内表記（数字のみ・+81 は 0 に直す）
 * @param carrier 番号帯の指定を受けた事業者（マスターにあるときだけ。契約中の事業者ではない）
 * @param basis carrier の基準日（yyyy-MM-dd）。マスターに書かれた値
 */
data class Screening(
    val input: String,
    val domestic: String,
    val type: NumberType,
    val issues: List<Issue> = emptyList(),
    val carrier: String = "",
    val basis: String = "",
    /** 番号区画（地域）。固定電話で番号帯マスターに当たったときだけ入る。 */
    val area: Area? = null,
) {
    val ok: Boolean get() = issues.isEmpty()

    /** 桁数が合わない・使われない構成の番号（かけてもつながらない）。 */
    val malformed: Boolean get() = Issue.LENGTH in issues || Issue.RESERVED_CODE in issues || Issue.EMPTY in issues

    /** E.164（+81…）。国内番号として判定できないときは空。 */
    val e164: String
        get() = when {
            domestic.startsWith("+") -> domestic
            domestic.startsWith("0") && domestic.length >= 10 -> "+81" + domestic.drop(1)
            else -> ""
        }

    /**
     * 1 行の表示（「携帯電話・株式会社NTTドコモ」「固定電話・桁数が番号計画と合わない」）。
     * @param withArea true なら固定電話の地域（「東京都 23区ほか」）も入れる
     */
    fun summary(withArea: Boolean = false): String = buildList {
        add(type.label)
        if (withArea) area?.let { add(it.label) }
        if (carrier.isNotEmpty()) add(carrier)
        issues.filter { it != Issue.NO_MASTER }.forEach { add(it.label) }
    }.joinToString("・")

    /** 地域だけの表示（なければ空）。 */
    fun areaLabel(): String = area?.label.orEmpty()
}

object NumberScreener {

    /** 緊急通報番号（[事実] 電気通信番号計画）。自動発信からは常に除外する（AutomationPolicy 側で実施）。 */
    val EMERGENCY = setOf("110", "118", "119")

    /** 付加的役務電話番号（0AB0）の AB → 種別。[事実] AB は 12,17,18,57,80,99。 */
    private val AB0 = mapOf(
        "0120" to NumberType.TOLL_FREE,
        "0170" to NumberType.MSG_STORE,
        "0180" to NumberType.MASS_CALL,
        "0570" to NumberType.UNIFIED,
        "0800" to NumberType.TOLL_FREE_0800,
        "0990" to NumberType.PREMIUM,
    )

    /**
     * 比較用の国内表記にそろえる。全角数字は半角に、ハイフン・空白・括弧は除き、+81 は 0 に直す。
     * 表示用の値は変えない（元の文字はそのまま残す）。
     */
    fun domestic(raw: String): String {
        val t = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFKC).trim().removePrefix("'")
        val digits = t.filter { it.isDigit() }
        val plus = t.startsWith("+")
        val n = if (plus) "+$digits" else digits
        return if (n.startsWith("+81")) "0" + n.removePrefix("+81").removePrefix("0") else n
    }

    /** 番号の種別。国内表記（[domestic] の戻り値）を渡す。 */
    fun classify(n: String): NumberType = when {
        n.isEmpty() -> NumberType.UNKNOWN
        n.startsWith("+") -> NumberType.INTERNATIONAL
        n in EMERGENCY -> NumberType.EMERGENCY
        n.startsWith("1") -> NumberType.SERVICE
        n.startsWith("0200") -> NumberType.DATA_MOBILE_14
        n.startsWith("0204") -> NumberType.PAGER
        n.startsWith("020") -> NumberType.DATA_MOBILE
        n.startsWith("0600") -> NumberType.FMC
        // 付加的役務電話番号（0AB0）を先に見る。0800 は携帯の 080 と重なるため順番が大事。
        n.length >= 4 && AB0.containsKey(n.take(4)) -> AB0.getValue(n.take(4))
        n.startsWith("060") || n.startsWith("070") || n.startsWith("080") || n.startsWith("090") -> NumberType.MOBILE
        n.startsWith("050") -> NumberType.IP_PHONE
        n.startsWith("091") -> NumberType.SPECIAL_CONNECT
        n.startsWith("00") -> NumberType.CARRIER_PREFIX
        n.startsWith("0") -> NumberType.FIXED
        else -> NumberType.UNKNOWN
    }

    /**
     * 番号を判定する。
     * @param bands 番号帯マスター（null なら [Issue.NO_MASTER] を付け、事業者と未指定の判定はしない）
     */
    fun screen(raw: String, bands: BandMaster? = null): Screening {
        val text = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFKC)
        if (text.isEmpty()) return Screening(raw, "", NumberType.UNKNOWN, listOf(Issue.EMPTY))
        if (text.any { it == '*' || it == '#' }) return Screening(raw, "", NumberType.UNKNOWN, listOf(Issue.SYMBOL))

        val n = domestic(raw)
        if (n.isEmpty() || n == "+") return Screening(raw, n, NumberType.UNKNOWN, listOf(Issue.EMPTY))

        val issues = mutableListOf<Issue>()
        // Excel で先頭の 0 が消えた 9〜10 桁（例：9012345678）。取込側（ImportPlanner）が補うが、ここでも印を付ける。
        val zeroMissing = !n.startsWith("0") && !n.startsWith("+") && !n.startsWith("1") && n.length in 9..10
        val fixed = if (zeroMissing) "0$n" else n
        if (zeroMissing) issues.add(Issue.LEADING_ZERO)

        val type = classify(fixed)
        type.digits?.let { if (fixed.length != it) issues.add(Issue.LENGTH) }
        if (type == NumberType.SPECIAL_CONNECT && fixed.length > 13) issues.add(Issue.LENGTH)
        if (type == NumberType.SERVICE && fixed.length !in 3..4) issues.add(Issue.LENGTH)

        // [事実] C コードの制限：060/070/080/090・050 は C≠0。
        // 020C の C∉{0,4} は、0200（14 桁）・0204（無線呼出）を先に別の種別として判定するため、ここでは見ない。
        if (Issue.LENGTH !in issues && (type == NumberType.MOBILE || type == NumberType.IP_PHONE)) {
            if (fixed.getOrNull(3) == '0') issues.add(Issue.RESERVED_CODE)
        }

        var carrier = ""
        var basis = ""
        var area: Area? = null
        if (bands == null) {
            issues.add(Issue.NO_MASTER)
        } else if (Issue.LENGTH !in issues && Issue.RESERVED_CODE !in issues) {
            val hit = bands.find(fixed)
            if (hit != null) {
                carrier = hit.carrier
                basis = hit.basis
                area = hit.area
            } else if (bands.covers(type, fixed)) {
                issues.add(Issue.UNASSIGNED)
                basis = bands.basis(type, fixed)
            }
        }
        return Screening(raw, fixed, type, issues, carrier, basis, area)
    }

    /** 自動発信の対象外にする理由（桁数・構成が番号計画と合わない番号だけ）。対象にできるなら null。 */
    fun excludeReason(raw: String, bands: BandMaster? = null): String? {
        val s = screen(raw, bands)
        return when {
            Issue.LENGTH in s.issues -> "桁数が番号計画と合わないため除外"
            Issue.RESERVED_CODE in s.issues -> "使われない番号構成のため除外"
            else -> null
        }
    }

    /** 種別・都道府県ごとの件数（取込の確認画面などで使う）。 */
    fun tally(numbers: List<String>, bands: BandMaster? = null): Tally {
        val byType = LinkedHashMap<NumberType, Int>()
        val byIssue = LinkedHashMap<Issue, Int>()
        val byPref = LinkedHashMap<String, Int>()
        numbers.forEach { raw ->
            val s = screen(raw, bands)
            byType[s.type] = (byType[s.type] ?: 0) + 1
            s.issues.filter { it != Issue.NO_MASTER }.forEach { byIssue[it] = (byIssue[it] ?: 0) + 1 }
            s.area?.prefecture?.let { byPref[it] = (byPref[it] ?: 0) + 1 }
        }
        return Tally(numbers.size, byType, byIssue, byPref)
    }

    data class Tally(
        val total: Int,
        val types: Map<NumberType, Int>,
        val issues: Map<Issue, Int>,
        /** 都道府県ごとの件数（固定電話だけ分かる）。 */
        val prefectures: Map<String, Int> = emptyMap(),
    ) {
        fun typeLine(): String = types.entries.sortedByDescending { it.value }
            .joinToString("・") { (t, n) -> "${t.label} $n 件" }

        fun issueLine(): String = issues.entries.sortedByDescending { it.value }
            .joinToString("・") { (i, n) -> "${i.label} $n 件" }

        /** 都道府県の内訳（多い順・max 件まで。残りは「ほか n 県」）。 */
        fun prefectureLine(max: Int = 6): String {
            if (prefectures.isEmpty()) return ""
            val sorted = prefectures.entries.sortedByDescending { it.value }
            val head = sorted.take(max).joinToString("・") { (p, n) -> "$p $n 件" }
            val rest = sorted.size - minOf(max, sorted.size)
            return if (rest > 0) "$head・ほか $rest 都道府県" else head
        }
    }
}
