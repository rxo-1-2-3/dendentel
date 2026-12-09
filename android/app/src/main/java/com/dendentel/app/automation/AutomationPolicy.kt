package com.dendentel.app.automation

import com.dendentel.app.contacts.ContactMerger

/**
 * 自動発信・自動送信の安全判定（Android 非依存・単体テスト対象）。
 *
 * - 緊急通報番号・特殊番号・有料特殊番号は自動処理から常に除外（AGENTS.md §6, CALL_001）。
 * - 拒否リスト・未確認の連絡先は自動処理の対象外（Q-041）。
 * - 同一番号の重複は除外（POC-018 重複防止）。
 * - 数値（間隔・上限・時間帯）は [暫定] 値。無制限を初期値にしない（AP-06 承認待ち）。
 */
object AutomationPolicy {

    /** 緊急通報番号（国内＋代表的な国際番号）。 */
    val EMERGENCY_NUMBERS = setOf("110", "118", "119", "112", "911", "999")

    /** 有料・特殊番号のプレフィックス（ナビダイヤル、ダイヤルQ2 等）。[設計案] 一覧は要追加検証。 */
    val PAID_SPECIAL_PREFIXES = listOf("0570", "0990", "0180", "0910")

    enum class NumberCheck { OK, EMERGENCY, SPECIAL, PAID_SPECIAL, INVALID }

    /** 自動処理用の番号判定。手動の ACTION_DIAL（人がダイヤル画面で押す）はこの判定の対象外。 */
    fun checkNumber(raw: String): NumberCheck {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return NumberCheck.INVALID
        // USSD・特殊コード（* # ,）は自動発信しない
        if (trimmed.any { it == '*' || it == '#' || it == ',' || it == ';' }) return NumberCheck.INVALID
        if (trimmed.any { !(it.isDigit() || it == '+' || it == '-' || it == ' ' || it == '(' || it == ')' || it == '.') }) {
            return NumberCheck.INVALID
        }
        val n = toDomestic(ContactMerger.normalize(trimmed))
        if (n.isEmpty() || n == "+") return NumberCheck.INVALID
        if (n in EMERGENCY_NUMBERS) return NumberCheck.EMERGENCY
        // 1 で始まる 3〜4 桁の番号はサービス番号（117 時報, 177 天気, 171 災害用伝言, 104 番号案内 等）
        if (n.startsWith("1") && n.length <= 4) return NumberCheck.SPECIAL
        if (n.length < 5) return NumberCheck.INVALID
        if (PAID_SPECIAL_PREFIXES.any { n.startsWith(it) }) return NumberCheck.PAID_SPECIAL
        return NumberCheck.OK
    }

    /** +81 で始まる番号を国内表記（先頭 0）にそろえる。比較専用。 */
    fun toDomestic(normalized: String): String =
        if (normalized.startsWith("+81")) "0" + normalized.removePrefix("+81") else normalized

    fun reasonLabel(check: NumberCheck): String = when (check) {
        NumberCheck.OK -> "対象"
        NumberCheck.EMERGENCY -> "緊急通報番号のため除外"
        NumberCheck.SPECIAL -> "特殊番号のため除外"
        NumberCheck.PAID_SPECIAL -> "有料特殊番号のため除外"
        NumberCheck.INVALID -> "番号が不正なため除外"
    }

    /** 発信可能な時間帯か（開始時 <= 現在時 < 終了時）。開始=終了は「終日不可」として安全側に倒す。 */
    fun inTimeWindow(hour: Int, startHour: Int, endHour: Int): Boolean {
        if (startHour == endHour) return false
        return if (startHour < endHour) hour in startHour until endHour
        else hour >= startHour || hour < endHour // 日をまたぐ設定
    }

    /** 日次上限の残り。上限 0 以下は「実行不可」（無制限にはしない）。 */
    fun remaining(usedToday: Int, dailyLimit: Int): Int =
        if (dailyLimit <= 0) 0 else (dailyLimit - usedToday).coerceAtLeast(0)

    data class Candidate(
        val contactId: Long,
        val name: String,
        val company: String,
        val number: String,
        val consent: String,
        /** 表示用のメールアドレス（なければ空）。 */
        val email: String = "",
        /** 取り込んだシートのステータス（結果コード・D-024）。アプリで結果を記録するまで使う。 */
        val sheetStatus: String = "",
        /** 架電中に出す要約（ステータス・他社利用・余力・信用 など）。 */
        val info: String = "",
    )

    data class Target(
        val contactId: Long,
        val name: String,
        val company: String,
        val number: String,
        val excludedReason: String? = null,
        /** 表示用のメールアドレス（なければ空）。 */
        val email: String = "",
        /** 架電中に出す要約（取り込んだシートの項目・D-024）。 */
        val info: String = "",
    ) {
        val included: Boolean get() = excludedReason == null
    }

    /**
     * 自動発信の対象リストを作る。各候補に除外理由を付けて返す（画面で確認できるように）。
     * 含まれるのは「連絡許可あり」かつ「番号判定 OK」かつ「重複でない」もののみ。
     */
    /** 結果として数えない記録（記録中・取消・ダイヤル画面を開いただけ）。 */
    private val NOT_A_RESULT = setOf(
        com.dendentel.app.data.CallResult.PENDING,
        com.dendentel.app.data.CallResult.CANCELLED,
        com.dendentel.app.data.CallResult.DIALER_OPENED,
    )

    /**
     * 次回から自動発信の対象外にする番号（比較用の国内表記 → 最後の結果）。
     * 番号ごとに一番新しい結果が [com.dendentel.app.data.CallResult.EXCLUDE_NEXT]（現使・興味なし・株やめた）のものだけ。
     * 履歴で結果を直せば、また対象に戻る。
     */
    fun excludedKeys(history: List<com.dendentel.app.data.CallEvent>): Map<String, String> =
        history.asSequence()
            .filter { it.result !in NOT_A_RESULT }
            .groupBy { toDomestic(ContactMerger.normalize(it.number)) }
            .mapValues { (_, events) -> events.maxByOrNull { it.startedAt }?.result.orEmpty() }
            .filterValues { it in com.dendentel.app.data.CallResult.EXCLUDE_NEXT }

    /** 結果を記録したことがある番号（比較用の国内表記）。 */
    fun resultKeys(history: List<com.dendentel.app.data.CallEvent>): Set<String> =
        history.filter { it.result !in NOT_A_RESULT }.map { toDomestic(ContactMerger.normalize(it.number)) }.toSet()

    /**
     * excluded：アプリの記録で次回の対象外になった番号（[excludedKeys]）。
     * historyKeys：アプリで結果を記録したことがある番号。記録がない番号だけ、取り込んだシートのステータス（除外・重要顧客）で対象外にする（D-024）。
     */
    fun buildTargets(
        candidates: List<Candidate>,
        excluded: Map<String, String> = emptyMap(),
        historyKeys: Set<String> = emptySet(),
        /** 直近に連絡した番号（番号 → 最後に連絡した日時・[CallHistoryIndex.recentlyContacted]）。D-029 */
        recent: Map<String, Long> = emptyMap(),
        recentLabel: (Long) -> String = { "直近に連絡済み" },
        /**
         * 番号スクリーニングによる除外理由（F23 第 1 段階・D-032）。
         * 設定「桁数が合わない番号を対象外にする」がオンのときだけ渡す。既定（null）では何も変わらない。
         */
        screenReason: ((String) -> String?)? = null,
    ): List<Target> {
        val seen = mutableSetOf<String>()
        return candidates.map { c ->
            val check = checkNumber(c.number)
            val key = toDomestic(ContactMerger.normalize(c.number))
            val screened = screenReason?.invoke(c.number)
            val reason = when {
                c.consent == com.dendentel.app.data.Consent.DENIED -> "拒否リストのため除外"
                c.consent != com.dendentel.app.data.Consent.ALLOWED -> "連絡許可が未確認のため除外"
                check != NumberCheck.OK -> reasonLabel(check)
                screened != null -> screened
                key in excluded -> "${com.dendentel.app.data.CallResult.EXCLUDE_NEXT[excluded[key]] ?: "前回の結果"}のため除外"
                key in recent -> "${recentLabel(recent.getValue(key))}のため除外"
                key !in historyKeys && c.sheetStatus in com.dendentel.app.data.CallResult.EXCLUDE_NEXT ->
                    "${com.dendentel.app.data.CallResult.EXCLUDE_NEXT[c.sheetStatus]}（取り込んだステータス）のため除外"
                !seen.add(key) -> "重複番号のため除外"
                else -> null
            }
            Target(c.contactId, c.name, c.company, c.number, reason, email = c.email, info = c.info)
        }
    }

    /** 前回どこまでかけたか（2026-12-02 ユーザー要望 v0.7.4）。 */
    data class LastCalled(val contactId: Long, val startedAt: Long, val test: Boolean, val index: Int)

    /**
     * 対象の中で一番最近に発信した人を探す。
     * - グループを選んでいるときは、そのグループの自動発信の記録を優先し、なければ対象の人への最新の記録。
     * - 「ダイヤル画面を開いただけ」の記録は数えない。recent は新しい順。
     */
    fun lastCalled(targets: List<Target>, recent: List<com.dendentel.app.data.CallEvent>, groupId: Long?): LastCalled? {
        val index = HashMap<Long, Int>()
        targets.forEachIndexed { i, t -> if (t.included) index.putIfAbsent(t.contactId, i) }
        val usable = recent.filter { it.direction == com.dendentel.app.data.Direction.OUTGOING && it.result != com.dendentel.app.data.CallResult.DIALER_OPENED && it.contactId != null && it.contactId in index }
        val e = (if (groupId != null) usable.firstOrNull { it.groupId == groupId } else null) ?: usable.firstOrNull() ?: return null
        return LastCalled(e.contactId!!, e.startedAt, e.method == com.dendentel.app.data.CallMethod.TEST, index.getValue(e.contactId))
    }
}
