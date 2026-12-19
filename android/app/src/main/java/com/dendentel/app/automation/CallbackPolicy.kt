package com.dendentel.app.automation

import com.dendentel.app.data.CallbackReservation
import com.dendentel.app.data.CallbackStatus

/**
 * 再コール予約の決まり（Android 非依存・単体テスト対象・D-061）。
 *
 * SMS の送信予約（[com.dendentel.app.messaging.SchedulePolicy]）との違い：
 * - **再起動しても止めない。** こちらは何かを送るのではなく知らせるだけなので、止めると「かけ直すはずの相手」を取りこぼす。
 * - 時刻を過ぎていても [STALE_MS] までは知らせる（端末が切れていた・アプリを開いていなかった場合に拾う）。
 *   それより古いものは知らせても混乱するだけなので [CallbackStatus.STOPPED] にして一覧に残す（消さない）。
 * - 知らせたあとは [CallbackStatus.NOTIFIED] のまま残り、利用者が「対応済み」にするまで消えない。
 */
object CallbackPolicy {

    /** 予定の時刻からこれ以上過ぎたら、知らせずに期限切れにする（24 時間）。 */
    const val STALE_MS = 24L * 60 * 60 * 1000

    /** 予約できるのは今から 1 分後以降。 */
    const val MIN_AHEAD_MS = 60_000L

    /** 予約できるのは 1 年先まで（SMS より長い。数か月後の再架電もあるため）。 */
    const val MAX_AHEAD_MS = 366L * 24 * 60 * 60 * 1000

    /** 1 回の起床でまとめて知らせる上限。 */
    const val MAX_NOTIFY = 20

    /** まとめて知らせたあと、残りを知らせるために次に起きるまでの間隔。 */
    const val GAP_MS = 15_000L

    const val REASON_STALE = "予定の時刻から 24 時間以上たったため、お知らせを止めました"

    /** あと回し（スヌーズ）の選択肢。分。 */
    val SNOOZE_CHOICES = listOf(15, 60, 180)

    /** 予約するときの目安の選択肢（分）。「日時を選ぶ」は画面側で別に出す。 */
    val PRESET_CHOICES = listOf(
        60 to "1 時間後",
        180 to "3 時間後",
        24 * 60 to "明日の同じ時刻",
        3 * 24 * 60 to "3 日後",
    )

    data class Plan(
        /** 期限切れで止めるもの（id → 理由）。 */
        val stop: List<Pair<Long, String>>,
        /** いま知らせるもの（時刻の早い順・最大 [MAX_NOTIFY] 件）。 */
        val notifyNow: List<CallbackReservation>,
        /** 次に起きる時刻（残りがなければ null）。 */
        val nextAt: Long?,
    )

    /**
     * @param open 片付いていない予約（PENDING / NOTIFIED）
     * @param now 今の時刻
     *
     * NOTIFIED のものは一度知らせ済みなので、もう一度は知らせない（通知を重ねない）。
     * ただし期限切れの判定は行い、古くなったものは止める。
     */
    fun plan(open: List<CallbackReservation>, now: Long): Plan {
        val stop = ArrayList<Pair<Long, String>>()
        val alive = ArrayList<CallbackReservation>()
        open.sortedWith(compareBy({ it.scheduledAt }, { it.id })).forEach { c ->
            if (now - c.scheduledAt >= STALE_MS) stop += c.id to REASON_STALE else alive += c
        }
        val due = alive.filter { it.scheduledAt <= now && it.status == CallbackStatus.PENDING }
        val notifyNow = due.take(MAX_NOTIFY)
        val rest = alive.filter { it !in notifyNow && it.status == CallbackStatus.PENDING }
        val nextAt = when {
            rest.isEmpty() -> null
            rest.any { it.scheduledAt <= now } -> now + GAP_MS
            else -> maxOf(rest.minOf { it.scheduledAt }, now + 1_000L)
        }
        return Plan(stop, notifyNow, nextAt)
    }

    /** 予約の時刻が受け付けられるか。だめなら理由を返す。 */
    fun validateTime(at: Long, now: Long): String? = when {
        at < now + MIN_AHEAD_MS -> "1 分以上あとの時刻を選んでください"
        at > now + MAX_AHEAD_MS -> "1 年より先は予約できません"
        else -> null
    }

    /** 目安の選択肢から時刻を作る。 */
    fun presetAt(now: Long, minutes: Int): Long = now + minutes * 60_000L

    /** あと回しにしたときの時刻。 */
    fun snoozeAt(now: Long, minutes: Int): Long = now + minutes * 60_000L

    /** 通知に出す言葉（名前と番号は出す。メモは出さない）。 */
    fun notificationText(items: List<CallbackReservation>): String = when {
        items.isEmpty() -> ""
        items.size == 1 -> "${items[0].name}（${items[0].number}）にかけ直す時刻です。"
        else -> "${items[0].name} ほか ${items.size - 1} 人にかけ直す時刻です。"
    }
}
