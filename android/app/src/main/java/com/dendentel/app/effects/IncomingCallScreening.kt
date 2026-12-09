package com.dendentel.app.effects

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import com.dendentel.app.appContainer
import com.dendentel.app.contacts.AppContacts
import com.dendentel.app.contacts.CallerLookup
import com.dendentel.app.export.CsvExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 着信のとき、アプリの中に保存した連絡先（D-016）の名前を小窓で出す（2026-12-02 ユーザー要望・v0.7.0）。
 *
 * - 「着信の判定アプリ」（ROLE_CALL_SCREENING・Android 10 以上）をこのアプリに設定したときだけ呼ばれる。
 * - 着信は**常にそのまま通す**（拒否・無音化・通話履歴からの除外はしない）。名前を調べて小窓を出すだけ。
 * - 連絡先は端末の電話帳・Google には書き込まない。番号はこの端末の中で照合するだけで、外部へ送らない。
 * - 小窓の表示は機能スイッチ「通話中の名前表示」と「他のアプリの上に重ねて表示」の許可が必要（[CallerOverlay]）。
 * 参考：[CallScreeningService](https://developer.android.com/reference/android/telecom/CallScreeningService)（確認日 2026-12-02）
 */
@RequiresApi(Build.VERSION_CODES.Q)
class IncomingCallScreening : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        // まず「そのまま通す」と応答する（判定アプリは決まった時間内に応答する必要がある）
        runCatching { respondToCall(callDetails, CallResponse.Builder().build()) }
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) return
        val number = callDetails.handle?.schemeSpecificPart
        val container = applicationContext.appContainer
        if (!container.callerOverlay.canShow()) return
        container.scope.launch {
            val info = withContext(Dispatchers.IO) {
                // 10 万件でも全部を読まないよう、番号の下 4 桁を含む人だけを読んでから照合する（D-038）
                val tail = CallerLookup.key(number.orEmpty()).takeLast(4)
                if (tail.length < 3) return@withContext null
                val contacts = container.db.appContacts().findByPhonePart(tail).map(AppContacts::toContact)
                val c = CallerLookup.find(contacts, number) ?: return@withContext null
                val last = runCatching {
                    container.db.calls().observeByPerson(c.id, c.phoneNumbers.firstOrNull().orEmpty()).first().firstOrNull()
                }.getOrNull()
                val lastText = last?.let {
                    val at = SimpleDateFormat("M/d HH:mm", Locale.JAPAN).format(Date(it.startedAt))
                    val memo = it.memo.lineSequence().firstOrNull().orEmpty().take(40)
                    "前回 $at ${CsvExporter.resultLabel(it.result)}" + if (memo.isNotBlank()) "：$memo" else ""
                }.orEmpty()
                CallerOverlay.Info(
                    name = c.displayName,
                    company = c.company,
                    number = number.orEmpty(),
                    email = c.emails.joinToString("  "),
                    note = listOf(lastText, AppContacts.summary(c, max = 3)).filter { it.isNotBlank() }.joinToString("\n"),
                    title = "すごい電話帳：着信中の相手",
                )
            }
            if (info != null) container.callerOverlay.showForManualCall(info)
        }
    }
}
