package com.dendentel.app.stats

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallResult

/**
 * ホームの「今日の件数」に出す、結果タグごとの件数（Android 非依存・単体テスト対象・D-028）。
 * 通話後に選べるタグ（[CallResult.CHOICES]）を全部、画面と同じ並びで 0 件のものも出す。同じ通話 ID は 1 回だけ数える。
 */
object TodayTagCounts {
    fun of(outgoing: List<CallEvent>): List<Pair<String, Int>> {
        val byResult = outgoing.distinctBy { it.callId }.groupingBy { it.result }.eachCount()
        return CallResult.CHOICES.map { it to (byResult[it] ?: 0) }
    }
}
