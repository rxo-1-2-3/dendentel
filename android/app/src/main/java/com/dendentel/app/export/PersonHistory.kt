package com.dendentel.app.export

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult

/** 相手ごとの架電履歴のまとめ（2026-12-02 ユーザー要望）。Android 非依存（単体テスト対象）。 */
object PersonHistory {

    data class Summary(
        /** 実際に発信した回数（テスト・ダイヤル画面を開いただけ は含めない） */
        val calls: Int,
        /** 記録の件数（テスト・ダイヤル画面も含む） */
        val records: Int,
        val answered: Int,
        val noAnswer: Int,
        val appointments: Int,
        val notInService: Int = 0,
        val notInterested: Int = 0,
        val quitStock: Int = 0,
        val noFunds: Int = 0,
        val lastAt: Long?,
    )

    fun summarize(events: List<CallEvent>): Summary = Summary(
        calls = events.count { it.method == CallMethod.CALL },
        records = events.size,
        answered = events.count { it.result in CallResult.ANSWERED_RESULTS },
        noAnswer = events.count { it.result == CallResult.NO_ANSWER },
        appointments = events.count { it.result == CallResult.APPOINTMENT },
        notInService = events.count { it.result == CallResult.NOT_IN_SERVICE },
        notInterested = events.count { it.result == CallResult.NOT_INTERESTED },
        quitStock = events.count { it.result == CallResult.QUIT_STOCK },
        noFunds = events.count { it.result == CallResult.NO_FUNDS },
        lastAt = events.maxOfOrNull { it.startedAt },
    )

    /** 通話時間の表示（例：1 分 05 秒）。不明なら null。 */
    fun durationLabel(sec: Int?): String? = when {
        sec == null || sec < 0 -> null
        sec < 60 -> "$sec 秒"
        else -> "${sec / 60} 分 ${"%02d".format(sec % 60)} 秒"
    }
}
