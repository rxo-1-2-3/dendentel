package com.dendentel.app.telephony

import com.dendentel.app.automation.AutomationPolicy

/**
 * 手動の発信（履歴の名前から「この人に電話をかける」・2026-12-09 ユーザー要望 D-039）の前に、かけてよいかを決める。
 *
 * 電話帳・ダイヤル画面からの直接発信と同じ決まりにする：
 * - 拒否・連絡停止の連絡先にはかけない。
 * - 緊急通報・特殊番号・不正な番号はこのアプリから直接かけない（標準の電話アプリのダイヤル画面で、利用者自身がかける）。
 * - テストモードでは発信せず、テストとして記録だけ残す。
 * 加えて、自動発信の実行中は手動でかけない（自動発信の通話の見張りと重ならないようにするため・安全側）。
 */
object ManualCallCheck {
    sealed interface Decision {
        /** かけてよい。test=true ならテストモード（発信せず記録だけ）。 */
        data class Ready(val test: Boolean) : Decision
        /** かけない。[reason] は画面に出す理由。[dialerOk]=true なら標準の電話アプリのダイヤル画面を開く道を出す。 */
        data class Blocked(val reason: String, val dialerOk: Boolean = false) : Decision
    }

    fun decide(number: String, denied: Boolean, autoDialRunning: Boolean, testMode: Boolean): Decision {
        if (number.isBlank()) return Decision.Blocked("電話番号が記録されていないため、かけられません。")
        if (autoDialRunning) return Decision.Blocked("自動発信の実行中は使えません。自動発信を止めてからかけてください。")
        if (denied) return Decision.Blocked("この連絡先は拒否・連絡停止に設定されているため、かけられません。")
        val check = AutomationPolicy.checkNumber(number)
        if (check != AutomationPolicy.NumberCheck.OK) {
            return Decision.Blocked(
                "${AutomationPolicy.reasonLabel(check)}。このアプリからは直接かけません。必要な場合は電話アプリのダイヤル画面からご自身でかけてください。",
                dialerOk = true,
            )
        }
        return Decision.Ready(test = testMode)
    }
}
