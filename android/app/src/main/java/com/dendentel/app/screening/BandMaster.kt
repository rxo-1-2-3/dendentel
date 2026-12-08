package com.dendentel.app.screening

/**
 * 番号帯マスター（Android 非依存・単体テスト対象・F23 第 1 段階 D-032）。
 *
 * 総務省「電気通信番号指定状況」の Excel から `tools/build_number_bands.py` が作った
 * `assets/number_bands.tsv` を読む。中身は「番号帯の先頭桁（6〜7 桁）→ 指定を受けた事業者」。
 *
 * [事実] 出典：<https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/number_shitei.html>
 * （確認日 2026-12-09・ライセンス CC BY／総務省）。基準日は番号種別ごとに異なり、ファイルに書かれた値をそのまま持つ。
 *
 * 注意：
 * - ここで分かるのは**番号帯の指定を受けた事業者**だけ。利用者が契約している事業者（MNP 後）は分からない。
 * - 「指定されていない番号帯」は基準日時点の話。基準日より後に指定された番号帯は未指定に見える [要検証]。
 */
class BandMaster(
    private val bands: Map<String, String>,
    /** 網羅している番号種別のラベル（この種別は、マスターに無ければ「未指定」と言える）。 */
    private val covered: Set<String>,
    /** 番号種別ラベル → 基準日。 */
    private val baseDates: Map<String, String>,
    /** 付加的役務識別番号（1XY）の指定済み番号。 */
    val service1xy: Set<String>,
) {
    val size: Int get() = bands.size

    data class Hit(val prefix: String, val carrier: String, val basis: String)

    /** 番号帯の長い順（7 桁 → 6 桁）に探す。 */
    fun find(domestic: String): Hit? {
        for (len in 7 downTo 6) {
            if (domestic.length < len) continue
            val key = domestic.take(len)
            bands[key]?.let { return Hit(key, it, basisOf(key)) }
        }
        return null
    }

    /** この種別の番号帯をマスターが網羅しているか（＝見つからなければ「未指定」と判断してよいか）。 */
    fun covers(type: NumberType, domestic: String): Boolean {
        val key = type.bandKey ?: when (type) {
            NumberType.MOBILE -> domestic.take(3)
            else -> return false
        }
        return key in covered
    }

    /** 種別の基準日（なければ空）。 */
    fun basis(type: NumberType, domestic: String): String {
        val key = type.bandKey ?: if (type == NumberType.MOBILE) domestic.take(3) else return ""
        return baseDates[key].orEmpty()
    }

    private fun basisOf(prefix: String): String =
        baseDates[prefix.take(4)] ?: baseDates[prefix.take(3)] ?: baseDates["固定"].orEmpty()

    /** 画面に出す 1 行（件数と基準日）。 */
    fun info(): String {
        val dates = baseDates.entries.joinToString("・") { (k, v) -> "$k $v" }
        return "$size 帯（基準日：$dates）"
    }

    companion object {
        /**
         * TSV を読む。`#` で始まる行はヘッダー（source／covered／basedate／service1xy／carrier）。
         * 読めない行は捨てる（アプリを落とさない）。
         */
        fun parse(lines: Sequence<String>): BandMaster {
            val carriers = HashMap<String, String>()
            val bands = HashMap<String, String>()
            val covered = LinkedHashSet<String>()
            val dates = LinkedHashMap<String, String>()
            var service: Set<String> = emptySet()
            lines.forEach { line ->
                val t = line.trim()
                if (t.isEmpty()) return@forEach
                val cols = t.removePrefix("#").trim().split('\t')
                if (t.startsWith("#")) {
                    when (cols.firstOrNull()) {
                        "covered" -> cols.getOrNull(1)?.split(',')?.forEach { covered.add(it.trim()) }
                        "basedate" -> if (cols.size >= 3) dates[cols[1].trim()] = cols[2].trim()
                        "service1xy" -> service = cols.getOrNull(1)?.split(',')?.map { it.trim() }?.toSet().orEmpty()
                        "carrier" -> if (cols.size >= 3) carriers[cols[1].trim()] = cols[2].trim()
                    }
                    return@forEach
                }
                if (cols.size >= 2) {
                    val name = carriers[cols[1].trim()] ?: return@forEach
                    bands[cols[0].trim()] = name
                }
            }
            return BandMaster(bands, covered, dates, service)
        }
    }
}
