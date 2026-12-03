package com.dendentel.app.importer

/**
 * 一括登録した連絡先の削除で使う、端末に依存しない判定（単体テスト対象）。
 *
 * 2026-11-30 利用者報告「これまでの一括登録の取り消しで削除できていない」への対応。
 * アプリを入れ直すとアプリ内の登録記録（import_records）は消えるため、記録に頼らずに探せるようにする：
 * - このアプリで登録した印（[MARKER_MIME] の行）がある連絡先
 * - 登録に使ったファイル（CSV / xlsx）と電話番号が一致する連絡先（印のない v0.3.1 以前の登録分）
 * 前から電話帳にいた人を消さないよう、保存先（アカウント）と「最後に追加・変更された日時」で絞り込めるようにする。
 */
object ImportCleanup {
    /** このアプリが一括登録した連絡先に付ける印（Contacts Provider の Data 行）。DATA1 = 一括登録 ID、DATA2 = 登録日時（ミリ秒）。 */
    const val MARKER_MIME = "vnd.android.cursor.item/vnd.com.dendentel.app.import"

    /** 保存先（アカウント）。type・name とも null は「端末内（アカウントなし）」。 */
    data class Account(val type: String?, val name: String?) {
        val label: String
            get() = when {
                type == null && name == null -> "端末内（アカウントなし）"
                type == GOOGLE_TYPE -> "Google アカウント（${name.orEmpty()}）"
                else -> "${name ?: "名前なし"}（${type ?: "種類不明"}）"
            }
        val isCloud: Boolean get() = type == GOOGLE_TYPE
    }

    const val GOOGLE_TYPE = "com.google"

    /** 削除候補の連絡先（raw contact 単位）。 */
    data class Candidate(
        val rawId: Long,
        val name: String,
        val account: Account,
        /** 連絡先が最後に追加・変更された日時（ミリ秒）。取得できなければ null。 */
        val lastUpdated: Long?,
        /** このアプリの印があるか、アプリ内の登録記録にあるか。 */
        val registeredByApp: Boolean,
    )

    /** 期間の絞り込み（最後に追加・変更された日時）。 */
    enum class Period(val label: String, val millis: Long?) {
        DAY("24 時間以内", 24L * 60 * 60 * 1000),
        THREE_DAYS("3 日以内", 3L * 24 * 60 * 60 * 1000),
        WEEK("7 日以内", 7L * 24 * 60 * 60 * 1000),
        ALL("期間で絞らない", null),
    }

    /** ファイルの表から、電話番号の照合用キーを集める（重複行・エラー行の番号も含める）。 */
    fun fileNumberKeys(table: List<List<Cell>>): Set<String> =
        ImportPlanner.plan(table, emptySet(), emptySet()).rows
            .flatMap { it.contact.phones }
            .map { ImportPlanner.numberKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()

    /** 電話番号（照合用キー）のどれかがファイルにある raw contact を返す。 */
    fun matchByNumbers(numbersByRaw: Map<Long, Collection<String>>, fileKeys: Set<String>): Set<Long> =
        numbersByRaw.filterValues { keys -> keys.any { it in fileKeys } }.keys

    /** 選んだ保存先と期間で絞り込む。期間内かどうかが分からない（lastUpdated = null）ものは、期間指定のときは含めない。 */
    fun select(candidates: List<Candidate>, accounts: Set<Account>, period: Period, now: Long): List<Candidate> {
        val since = period.millis?.let { now - it }
        return candidates.filter { c ->
            c.account in accounts && (since == null || (c.lastUpdated != null && c.lastUpdated >= since))
        }
    }

    /** 保存先ごとの件数（件数の多い順）。 */
    fun countByAccount(candidates: List<Candidate>): List<Pair<Account, Int>> =
        candidates.groupingBy { it.account }.eachCount().toList().sortedByDescending { it.second }

    /** 削除の結果。deleted：削除できた、remaining：削除を試したが残っている、missing：最初から見つからなかった（削除済みなど）。 */
    data class DeleteResult(val deleted: Int, val remaining: Int, val missing: Int, val error: String? = null) {
        val message: String
            get() = buildString {
                append("$deleted 件を削除しました。")
                if (remaining > 0) append("$remaining 件は削除できずに残っています（もう一度お試しください）。")
                if (missing > 0) append("$missing 件はすでに電話帳にありませんでした。")
                error?.let { append(it) }
            }
    }

    /** 削除前後の存在確認から結果を数える。 */
    fun countResult(requested: Collection<Long>, aliveBefore: Set<Long>, aliveAfter: Set<Long>, error: String? = null): DeleteResult {
        val req = requested.toSet()
        val before = aliveBefore intersect req
        val after = aliveAfter intersect req
        return DeleteResult(deleted = (before - after).size, remaining = after.size, missing = (req - before).size, error = error)
    }
}
