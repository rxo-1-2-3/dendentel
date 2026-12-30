package com.dendentel.app.forward

import com.dendentel.app.data.ForwardRule
import java.text.Normalizer

/**
 * 届いた SMS をどのルールで、どこへ、どんな文面で転送するかを決める（2026-12-31 ユーザー要望 D-074）。
 *
 * ここには**端末の機能を一切使わない**。受信も送信もしないので、全部そのまま単体テストにかけられる。
 * 転送は「相手にお金と通知が飛ぶ」動作なので、判断の部分だけを切り出して固めておく。
 *
 * ## 歯止め
 *
 * 転送はほうっておくと増える方向に働くため、[decide] は次を**必ず**止める。
 * 1. **送信元と転送先が同じ**：自分が送った物が自分に返り、延々と往復する。
 * 2. **自分の番号から来た**：転送した物が自分に返ってきた場合。
 * 3. **直前と同じ中身**：同じ送信元・同じ本文が短い間に続いたら 2 通目以降を捨てる（[recentKey]）。
 *    網の都合で同じ SMS が 2 回届くことがあり、そのたびに課金されるため。
 * 4. **1 日の上限**：事故やいたずらで何百通も飛ばないように、数で止める。
 * 5. **本文が空**：送っても意味がない。
 */
object ForwardPolicy {

    /** 1 日に転送してよい既定の通数。 */
    const val DEFAULT_DAILY_LIMIT = 50

    /** 同じ中身を捨てる時間の幅（ミリ秒）。 */
    const val DUPLICATE_WINDOW_MS = 5 * 60 * 1000L

    /** 文面の差し込み。 */
    const val TAG_SENDER = "{送信元}"
    const val TAG_BODY = "{本文}"
    const val TAG_TIME = "{時刻}"
    const val TAG_NAME = "{名前}"

    /** 既定の文面。 */
    const val DEFAULT_TEMPLATE = "$TAG_SENDER より\n$TAG_BODY"

    /** 届いた 1 通。 */
    data class Incoming(
        val sender: String,
        val body: String,
        val receivedAt: Long,
        /** 電話帳で引けた名前（引けなければ空）。 */
        val senderName: String = "",
        /**
         * この 1 通がどこから来たか（D-076）。
         * [ForwardRule.SOURCE_SMS] か [ForwardRule.SOURCE_NOTIFICATION]。
         * ルールは同じ出どころの物だけに当たる。
         */
        val source: String = ForwardRule.SOURCE_SMS,
    )

    /** [decide] の答え。 */
    sealed interface Decision {
        /** 転送する。 */
        data class Forward(val rule: ForwardRule, val to: String, val text: String) : Decision

        /** 転送しない。[why] は記録と画面に出す理由。 */
        data class Skip(val why: String) : Decision
    }

    /**
     * 転送するかどうかを決める。
     *
     * @param rules 有効・無効を問わず全部のルール。並び順に見て、最初に当たったものを使う。
     * @param myNumbers この端末の番号（取れた分だけ）。
     * @param recent 最近転送した物の目印（[recentKey]）→ 転送した時刻。
     * @param sentToday 今日すでに転送した通数。
     * @param dailyLimit 1 日の上限。
     */
    fun decide(
        incoming: Incoming,
        rules: List<ForwardRule>,
        myNumbers: Set<String> = emptySet(),
        recent: Map<String, Long> = emptyMap(),
        sentToday: Int = 0,
        dailyLimit: Int = DEFAULT_DAILY_LIMIT,
    ): Decision {
        if (incoming.body.isBlank()) return Decision.Skip("本文が空のため転送しません。")

        val senderKey = digits(incoming.sender)
        if (incoming.source == ForwardRule.SOURCE_SMS && senderKey.isNotEmpty() && myNumbers.any { digits(it) == senderKey }) {
            return Decision.Skip("自分の番号から届いたため転送しません（転送が往復するのを防ぎます）。")
        }

        val key = recentKey(incoming)
        recent[key]?.let { at ->
            if (incoming.receivedAt - at in 0 until DUPLICATE_WINDOW_MS) {
                return Decision.Skip("直前と同じ中身のため転送しません（二重受信の取りこぼし防止）。")
            }
        }

        val rule = rules.firstOrNull { it.enabled && it.source == incoming.source && matches(it, incoming) }
            ?: return Decision.Skip("当てはまるルールがありません。")

        val to = rule.destination.trim()
        // Slack と Webhook は送り先の URL を設定側に持つので、ルール側のあて先は空でよい（D-075）
        if (to.isEmpty() && ForwardRule.needsDestination(rule.kind)) {
            return Decision.Skip("「${rule.name}」の転送先が空です。")
        }

        // 往復するのは SMS だけ（メールや Slack から SMS は返ってこない）
        if (rule.kind == ForwardRule.KIND_SMS && senderKey.isNotEmpty() && digits(to) == senderKey) {
            return Decision.Skip("送信元と転送先が同じため転送しません（転送が往復するのを防ぎます）。")
        }

        if (sentToday >= dailyLimit) {
            return Decision.Skip("今日の転送が上限（$dailyLimit 通）に達したため転送しません。")
        }

        return Decision.Forward(rule, to, render(rule.template.ifBlank { DEFAULT_TEMPLATE }, incoming))
    }

    /** ルールに当てはまるか。送信元もキーワードも空なら「全部」。 */
    fun matches(rule: ForwardRule, incoming: Incoming): Boolean {
        val sender = rule.senderPattern.trim()
        if (sender.isNotEmpty() && !senderMatches(sender, incoming.sender)) return false
        val word = rule.keyword.trim()
        if (word.isNotEmpty() && !fold(incoming.body).contains(fold(word))) return false
        return true
    }

    /**
     * 送信元の指定に当てはまるか。
     *
     * 数字だけの指定は番号として、末尾どうしで比べる（`09012345678` と `+819012345678` を同じと見るため）。
     * 数字以外を含む指定（`NTT` など、番号の代わりに名前が入る SMS 送信元）は、そのまま含むかで見る。
     */
    fun senderMatches(pattern: String, sender: String): Boolean {
        val p = pattern.trim()
        if (p.isEmpty()) return true
        val pDigits = digits(p)
        val isNumber = p.all { it.isDigit() || it in "+-() 　" } && pDigits.isNotEmpty()
        if (!isNumber) return fold(sender).contains(fold(p))
        val sDigits = digits(sender)
        if (sDigits.isEmpty()) return false
        // 短い方の末尾 9 桁ぶんで比べる（国番号や 0 の有無を吸収する）
        val n = minOf(9, pDigits.length, sDigits.length)
        return pDigits.takeLast(n) == sDigits.takeLast(n)
    }

    /** 文面を組み立てる。 */
    fun render(template: String, incoming: Incoming, stamp: (Long) -> String = { "" }): String =
        template
            .replace(TAG_SENDER, incoming.senderName.ifBlank { incoming.sender })
            .replace(TAG_NAME, incoming.senderName)
            .replace(TAG_BODY, incoming.body)
            .replace(TAG_TIME, stamp(incoming.receivedAt))
            .trim()

    /** 同じ中身かを見分ける目印。送信元と本文だけで作る（時刻は入れない）。 */
    fun recentKey(incoming: Incoming): String = digits(incoming.sender) + "\u0000" + incoming.body.trim()

    private fun digits(s: String): String = s.filter { it.isDigit() }

    private fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFKC).trim().lowercase()
}
