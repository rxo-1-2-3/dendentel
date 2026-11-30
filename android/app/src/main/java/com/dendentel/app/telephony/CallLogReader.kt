package com.dendentel.app.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat

/**
 * 端末の通話履歴から件数を数える（F17 の着信数）。READ_CALL_LOG が必要（任意）。
 * [事実] Google Play 配布では READ_CALL_LOG は標準電話アプリ等に限定（C-6）。APK 直接配布を前提とした任意機能。
 * 番号や名前は読み出さず、件数のみを扱う。
 */
object CallLogReader {

    data class Counts(val outgoing: Int, val incoming: Int, val missed: Int)

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    fun count(context: Context, from: Long, to: Long): Counts? {
        if (!hasPermission(context)) return null
        return try {
            var out = 0
            var inc = 0
            var miss = 0
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.TYPE),
                "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} < ?",
                arrayOf(from.toString(), to.toString()),
                null,
            )?.use { c ->
                val typeCol = c.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                while (c.moveToNext()) {
                    when (c.getInt(typeCol)) {
                        CallLog.Calls.OUTGOING_TYPE -> out++
                        CallLog.Calls.INCOMING_TYPE -> inc++
                        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> miss++
                    }
                }
            }
            Counts(out, inc, miss)
        } catch (e: SecurityException) {
            null
        }
    }

    /** 直近の発信の通話秒数（自動発信の記録用）。取得できなければ null。 */
    fun lastOutgoingDuration(context: Context, since: Long): Int? {
        if (!hasPermission(context)) return null
        return try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.DURATION),
                "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.DATE} >= ?",
                arrayOf(CallLog.Calls.OUTGOING_TYPE.toString(), since.toString()),
                "${CallLog.Calls.DATE} DESC",
            )?.use { c -> if (c.moveToFirst()) c.getInt(0) else null }
        } catch (e: SecurityException) {
            null
        }
    }
}
