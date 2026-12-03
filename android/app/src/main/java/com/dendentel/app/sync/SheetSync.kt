package com.dendentel.app.sync

import com.dendentel.app.export.SheetExporter
import com.dendentel.app.importer.Cell
import com.dendentel.app.importer.ImportPlanner
import com.dendentel.app.importer.ImportPlanner.Field
import com.dendentel.app.stats.DayRange
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.time.ZoneId

/**
 * 架電結果を利用者の Google スプレッドシートに反映する（Apps Script のウェブアプリへ送る・2026-12-03 ユーザー承認 D-025）。
 *
 * - 送るのは「電話番号」と「アプリで変わった結果の列」だけ（名前・メール・ほかの列は送らない）。
 * - スプレッドシート側は電話番号で行を探し、架電チェック・ステータス・最終架電・架電回数を上書き、
 *   架電メモ・LINE/SMS 連携状況はまだ書かれていない行だけ追記する（同じものは足さない）。
 * - 送り先は Google の Apps Script の URL（https://script.google.com/macros/s/…/exec）だけ。合言葉が合わないと何も変わらない。
 * - テストモードの記録は送らない（[SheetExporter.row] と同じ）。
 * 参考：[Apps Script ウェブアプリ](https://developers.google.com/apps-script/guides/web)・
 * [ContentService](https://developers.google.com/apps-script/guides/content)（確認日 2026-12-03・[要検証] 実機・実シートでの動作は未確認）
 */
object SheetSync {

    /** 結果として上書きする項目と、追記する項目。 */
    private val SET_FIELDS = setOf(Field.CHECK, Field.STATUS, Field.LAST_CALL, Field.CALL_COUNT)
    private val APPEND_FIELDS = setOf(Field.MEMO, Field.CHANNEL)

    /** 1 人分の変更。phones は比較用の国内表記（例 09000000001）。 */
    data class Change(
        val phones: List<String>,
        val set: List<Pair<String, SheetExporter.OutCell>>,
        val append: List<Pair<String, List<String>>>,
    )

    /** 送り先として認める URL（Apps Script のウェブアプリだけ）。 */
    fun validUrl(url: String): Boolean =
        Regex("^https://script\\.google\\.com/macros/(a/[A-Za-z0-9.\\-]+/)?s/[A-Za-z0-9_\\-]+/exec$").matches(url.trim())

    /** 合言葉（英数字 24 文字）。 */
    fun newKey(random: SecureRandom = SecureRandom()): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
        return (1..24).map { chars[random.nextInt(chars.length)] }.joinToString("")
    }

    /** 電話番号セルから比較用の番号を取り出す（自動クレンジングと同じ）。 */
    fun phoneKeys(text: String): List<String> =
        ImportPlanner.cleanPhones(Cell(text)).first.map { ImportPlanner.numberKey(it) }.filter { it.length >= 5 }

    /**
     * 1 人分の変更を作る。アプリで発信していない（またはテストだけの）人は null（送らない）。
     * extraPhones：アプリの連絡先の番号（元の行に番号がないときにも探せるように）。
     */
    fun change(target: SheetExporter.Layout, p: SheetExporter.Person, extraPhones: List<String> = emptyList(), zone: ZoneId = DayRange.JST): Change? {
        val raw = SheetExporter.remap(p.layout, p.raw, target).let { r -> List(target.headers.size) { r.getOrNull(it).orEmpty() } }
        val out = SheetExporter.row(target, p, zone)
        val set = mutableListOf<Pair<String, SheetExporter.OutCell>>()
        val append = mutableListOf<Pair<String, List<String>>>()
        target.mapping.forEach { (i, f) ->
            if (i !in out.indices) return@forEach
            val header = target.headers[i]
            val now = out[i]
            when (f) {
                Field.CHECK -> if ((now.bool == true || now.text == "済") && now.text != raw[i]) set += header to now
                in SET_FIELDS -> if (now.text != raw[i] && now.text.isNotBlank()) set += header to now
                Field.MEMO -> {
                    val before = raw[i].split('\n').map { it.trim() }.toSet()
                    val lines = now.text.split('\n').map { it.trim() }.filter { it.isNotEmpty() && it !in before }
                    if (lines.isNotEmpty()) append += header to lines
                }
                Field.CHANNEL -> if (now.text != raw[i]) append += header to listOf("SMS送信済")
                else -> Unit
            }
        }
        if (set.isEmpty() && append.isEmpty()) return null
        val phones = (target.mapping.filter { it.second == Field.PHONE }.flatMap { (i, _) -> phoneKeys(raw.getOrNull(i).orEmpty()) } +
            extraPhones.flatMap { phoneKeys(it) }).distinct()
        if (phones.isEmpty()) return null
        return Change(phones, set, append)
    }

    /** 送る JSON。 */
    fun body(key: String, phoneHeader: String, changes: List<Change>, ping: Boolean = false): String = buildString {
        append("{\"key\":").append(str(key)).append(",\"phoneHeader\":").append(str(phoneHeader))
        if (ping) append(",\"ping\":true")
        append(",\"rows\":[")
        changes.forEachIndexed { n, c ->
            if (n > 0) append(',')
            append("{\"phones\":[").append(c.phones.joinToString(",") { str(it) }).append("],\"set\":{")
            append(c.set.joinToString(",") { (h, v) -> str(h) + ":" + (v.bool?.toString() ?: str(v.text)) })
            append("},\"append\":{")
            append(c.append.joinToString(",") { (h, lines) -> str(h) + ":[" + lines.joinToString(",") { str(it) } + "]" })
            append("}}")
        }
        append("]}")
    }

    /** JSON の文字列。 */
    fun str(s: String): String = buildString {
        append('"')
        s.forEach { ch ->
            when {
                ch == '"' -> append("\\\"")
                ch == '\\' -> append("\\\\")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch < ' ' -> append("\\u%04x".format(ch.code))
                else -> append(ch)
            }
        }
        append('"')
    }

    data class Reply(
        val ok: Boolean,
        val updated: Int = 0,
        val notFound: Int = 0,
        val sheet: String = "",
        val missing: List<String> = emptyList(),
        val error: String = "",
        /** 見つからなかったタブ。 */
        val missingSheets: List<String> = emptyList(),
        /** 関数が入っていたので書き換えなかったセルの数。 */
        val formulaKept: Int = 0,
    )

    /** タブの名前（、, 改行 区切り）を分ける。 */
    fun tabs(text: String): List<String> = text.split('、', ',', '，', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** 同梱のスクリプトに合言葉とタブの名前を入れる。 */
    fun script(template: String, key: String, tabs: List<String>): String =
        template.replace("__KEY__", key).replace("/*__TABS__*/", tabs.joinToString(", ") { str(it) })

    /** スプレッドシートからの返事を読む。JSON でなければ（ログイン画面など）設定の誤りとして返す。 */
    fun parseReply(text: String): Reply {
        val t = text.trim()
        if (!t.startsWith("{")) {
            return Reply(false, error = "スプレッドシートから正しい返事がありませんでした。デプロイの「アクセスできるユーザー」が「全員」か、URL が「/exec」で終わっているか確認してください。")
        }
        fun num(name: String) = Regex("\"$name\"\\s*:\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        fun text(name: String) = Regex("\"$name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(t)?.groupValues?.get(1)?.let(::unescape).orEmpty()
        fun list(name: String) = Regex("\"$name\"\\s*:\\s*\\[([^\\]]*)]").find(t)?.groupValues?.get(1)
            ?.let { Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(it).map { m -> unescape(m.groupValues[1]) }.toList() }.orEmpty()
        val ok = Regex("\"ok\"\\s*:\\s*true").containsMatchIn(t)
        return Reply(ok, num("updated"), num("notFound"), text("sheet"), list("missing"), text("error"), list("missingSheets"), num("formulaKept"))
    }

    private fun unescape(s: String): String = Regex("\\\\(u[0-9a-fA-F]{4}|.)").replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("u") && e.length == 5 -> e.substring(1).toInt(16).toChar().toString()
            e == "n" -> "\n"
            e == "t" -> "\t"
            e == "r" -> "\r"
            else -> e
        }
    }

    /** リダイレクト先として認めるホスト（Apps Script は結果を googleusercontent.com から返す）。 */
    fun allowedRedirect(url: String): Boolean = runCatching {
        val u = URL(url)
        u.protocol == "https" && (u.host == "script.google.com" || u.host.endsWith(".googleusercontent.com"))
    }.getOrDefault(false)

    /**
     * 送信する（通信は呼び出し側で IO スレッドから）。Apps Script は POST の結果を 302 で別の URL から返すため、
     * リダイレクトは自分で GET でたどる（Google のホストだけ）。
     */
    fun post(url: String, body: String): String {
        require(validUrl(url)) { "URL が Apps Script のウェブアプリの形ではありません" }
        var conn = (URL(url.trim()).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            var code = conn.responseCode
            var hops = 0
            while (code in 300..399 && hops < 5) {
                val next = conn.getHeaderField("Location") ?: break
                if (!allowedRedirect(next)) throw IOException("想定外の転送先です")
                conn.disconnect()
                conn = (URL(next).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 90_000
                }
                code = conn.responseCode
                hops++
            }
            if (code !in 200..299) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** 一度に送る人数。 */
    const val CHUNK = 300
}
