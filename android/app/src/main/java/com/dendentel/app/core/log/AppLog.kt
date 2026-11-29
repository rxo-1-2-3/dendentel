package com.dendentel.app.core.log

import android.util.Log

/**
 * ログ管理（G1項目24）。アプリ全体のログ出力を一元化する薄いラッパー。
 * 将来、ファイル出力・監査ログ（audit_events）・PII マスキングをここに集約する。
 * 現状は Logcat 出力のみ。実電話番号などの機微情報はログに残さない方針（security.md）。
 */
object AppLog {
    private const val TAG = "dendentel"

    fun d(msg: String) = Log.d(TAG, msg)
    fun i(msg: String) = Log.i(TAG, msg)
    fun w(msg: String) = Log.w(TAG, msg)
    fun e(msg: String, t: Throwable? = null) = Log.e(TAG, msg, t)

    /** 電話番号を末尾4桁以外マスクする（ログ用）。 */
    fun maskNumber(number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.length <= 4) "****" else "*".repeat(digits.length - 4) + digits.takeLast(4)
    }
}
