package com.dendentel.audiorec

import android.content.Context

/**
 * 録音 1 件ごとのメモ（2026-12-25 ユーザー要望・D-063）。
 *
 * ファイル名は時刻だけなので、あとから見て**誰との録音か分からない**。
 * 相手の名前やひと言を結び付けられるようにする。
 *
 * 置き場所は SharedPreferences の 1 つの文字列。読み書きは [encode]/[decode] に分けてあり、
 * ここだけは Android に依らないので単体テストできる。
 */
object RecordingNotes {

    private const val FILE = "audio_recorder_notes"
    private const val KEY = "notes"

    /** 区切り。メモに入っていたら潰す（下の [clean] で落とす）。 */
    private const val SEP = "\u0001"

    /** メモから区切り文字と改行を落とす。 */
    fun clean(note: String): String =
        note.replace(SEP, " ").replace("\n", " ").replace("\r", " ").trim()

    /** 一覧を 1 つの文字列にする。 */
    fun encode(map: Map<String, String>): String =
        map.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .joinToString("\n") { "${it.key}$SEP${clean(it.value)}" }

    /** [encode] で作った文字列を戻す。壊れている行は捨てる。 */
    fun decode(text: String): Map<String, String> =
        text.lineSequence()
            .mapNotNull { line ->
                val at = line.indexOf(SEP)
                if (at <= 0) return@mapNotNull null
                val name = line.substring(0, at)
                val note = line.substring(at + 1)
                if (note.isBlank()) null else name to note
            }
            .toMap()

    /** 探す言葉がファイル名かメモに含まれるか（大文字小文字は区別しない）。 */
    fun matches(fileName: String, note: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return fileName.contains(q, ignoreCase = true) || note.contains(q, ignoreCase = true)
    }

    fun load(context: Context): Map<String, String> =
        decode(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "").orEmpty())

    fun save(context: Context, map: Map<String, String>) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY, encode(map)).apply()
    }

    fun get(context: Context, fileName: String): String = load(context)[fileName].orEmpty()

    /** メモを書く。空にすると消える。 */
    fun set(context: Context, fileName: String, note: String) {
        val map = load(context).toMutableMap()
        val cleaned = clean(note)
        if (cleaned.isBlank()) map.remove(fileName) else map[fileName] = cleaned
        save(context, map)
    }

    /** 録音を消したときに、メモも一緒に片付ける。 */
    fun forget(context: Context, fileName: String) {
        val map = load(context).toMutableMap()
        if (map.remove(fileName) != null) save(context, map)
    }

    /** 無くなったファイルのメモを掃除する。 */
    fun prune(context: Context, existing: Set<String>) {
        val map = load(context)
        val kept = map.filterKeys { it in existing }
        if (kept.size != map.size) save(context, kept)
    }
}
