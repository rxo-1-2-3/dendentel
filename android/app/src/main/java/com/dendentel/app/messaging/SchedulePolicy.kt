package com.dendentel.app.messaging

import com.dendentel.app.data.ScheduledMessage
import com.dendentel.app.template.TemplateRenderer

/**
 * SMS の送信予約の決まり（Android 非依存・単体テスト対象・D-027）。
 * - 再起動をまたいだ予約は自動で再開しない（安全方針）。STOPPED にして、利用者が見て決め直す。
 * - 予定の時刻（または最後に送信を処理した時刻の遅いほう）から [STALE_MS] 以上止まっていたもの
 *   （端末の電源が切れていた・アプリを強制停止した など）は送らずに STOPPED にする。
 * - 1 回の起床で送れるだけ送り（受信処理の時間制限のため約 8 秒まで）、残りは [GAP_MS] 後にもう一度起きて送る。
 */
object SchedulePolicy {

    /** 予定の時刻からこれ以上遅れたら送らない。 */
    const val STALE_MS = 60L * 60 * 1000

    /** 同じ時刻にまとめて予約したとき、残りを送るために次に起きるまでの間隔。 */
    const val GAP_MS = 15_000L

    /** 予約できるのは今から 1 分後以降。 */
    const val MIN_AHEAD_MS = 60_000L

    /** 予約できるのは 30 日先まで。 */
    const val MAX_AHEAD_MS = 30L * 24 * 60 * 60 * 1000

    /** 1 回の予約でまとめて予約できる人数。 */
    const val MAX_RECIPIENTS = 100

    const val REASON_REBOOT = "端末の再起動で止まりました（自動では再開しません）"
    const val REASON_LATE = "予定の時刻から 1 時間以上送信が止まっていたため送りませんでした"

    data class Plan(
        /** 送らずに止めるもの（id → 理由）。 */
        val stop: List<Pair<Long, String>>,
        /** 今送るもの（最大 1 件）。 */
        val sendNow: ScheduledMessage?,
        /** 次に起きる時刻（予約が残っていなければ null）。 */
        val nextAt: Long?,
    )

    /**
     * @param pending 予約中（PENDING）のもの
     * @param bootCount 今の端末の起動回数（取得できなければ -1。その場合は再起動の判定をしない）
     * @param lastActivityAt 最後に予約の送信を処理した時刻（まとめて予約した分を順に送っている途中なら、遅れても止めない）
     */
    fun plan(pending: List<ScheduledMessage>, now: Long, bootCount: Int, lastActivityAt: Long? = null): Plan {
        val stop = ArrayList<Pair<Long, String>>()
        val alive = ArrayList<ScheduledMessage>()
        pending.sortedWith(compareBy({ it.scheduledAt }, { it.id })).forEach { m ->
            when {
                bootCount >= 0 && m.bootCount >= 0 && m.bootCount != bootCount -> stop += m.id to REASON_REBOOT
                now - maxOf(m.scheduledAt, lastActivityAt ?: 0L) >= STALE_MS -> stop += m.id to REASON_LATE
                else -> alive += m
            }
        }
        val due = alive.filter { it.scheduledAt <= now }
        val sendNow = due.firstOrNull()
        val rest = alive - setOfNotNull(sendNow)
        val nextAt = when {
            rest.isEmpty() -> null
            rest.any { it.scheduledAt <= now } -> now + GAP_MS
            sendNow != null -> maxOf(rest.minOf { it.scheduledAt }, now + GAP_MS)
            else -> rest.minOf { it.scheduledAt }
        }
        return Plan(stop, sendNow, nextAt)
    }

    /** 予約の時刻が受け付けられるか。だめなら理由を返す。 */
    fun validateTime(at: Long, now: Long): String? = when {
        at < now + MIN_AHEAD_MS -> "予約の時刻は 1 分以上先にしてください"
        at > now + MAX_AHEAD_MS -> "予約できるのは 30 日先までです"
        else -> null
    }

    data class Recipient(val contactId: Long?, val name: String, val company: String, val number: String)

    sealed interface Rendered {
        val recipient: Recipient
        data class Ok(override val recipient: Recipient, val text: String) : Rendered
        data class Skip(override val recipient: Recipient, val reason: String) : Rendered
    }

    /** 宛先ごとにテンプレートの {名前} {会社} を差し込む。値が空・番号がない相手は送らない（欠損時停止）。 */
    fun render(body: String, recipients: List<Recipient>): List<Rendered> = recipients.map { r ->
        when {
            r.number.isBlank() -> Rendered.Skip(r, "電話番号がありません")
            body.isBlank() -> Rendered.Skip(r, "本文が空です")
            else -> when (val x = TemplateRenderer.render(body, r.name, r.company)) {
                is TemplateRenderer.Result.Ok -> Rendered.Ok(r, x.text)
                is TemplateRenderer.Result.Missing -> Rendered.Skip(r, "${x.keys.joinToString("・")} が空です")
            }
        }
    }
}
