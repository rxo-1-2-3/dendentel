package com.dendentel.app.messaging

import android.content.ActivityNotFoundException
import android.content.Context
import com.dendentel.app.audit.ErrorLogger
import android.content.Intent
import android.net.Uri
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.Consent
import com.dendentel.app.data.MessageEvent
import com.dendentel.app.data.MessageMethod
import com.dendentel.app.data.MessageStatus
import java.util.UUID

/**
 * アポイントのお客さんへのメール（2026-12-02 ユーザー要望・v0.7.1）。
 * [事実] このアプリはメールのアカウントを持たないため、自分では送信しない。端末のメールアプリ（Gmail など）に
 * 宛先・件名・本文を入れて開き、送信ボタンは利用者が押す（Intent.ACTION_SENDTO・mailto:）。
 * 参考：[Common intents — Email](https://developer.android.com/guide/components/intents-common#Email)（確認日 2026-12-02）
 * - 連絡許可が「拒否」の相手には開かない。テストモードでは記録だけ残し、メールアプリは開かない。
 */
class MailGateway(private val context: Context, private val db: AppDatabase, private val audit: AuditLogger) {

    sealed interface Outcome {
        data object Opened : Outcome
        data object TestRecorded : Outcome
        data class Refused(val reason: String) : Outcome
    }

    suspend fun compose(contactId: Long?, name: String, to: String, subject: String, body: String, testMode: Boolean): Outcome {
        val address = to.trim()
        if (!EmailAddress.isValid(address)) return Outcome.Refused("メールアドレスの形式を確認してください")
        if (body.isBlank() && subject.isBlank()) return Outcome.Refused("件名と本文が空です")
        if (contactId != null && db.contactMeta().get(contactId)?.consent == Consent.DENIED) {
            return Outcome.Refused("拒否リストの連絡先には送りません（MSG_005）")
        }
        val base = MessageEvent(
            messageId = UUID.randomUUID().toString(),
            contactId = contactId,
            contactName = name,
            number = address,
            plannedMethod = MessageMethod.EMAIL,
            actualMethod = MessageMethod.TEST,
            status = MessageStatus.TEST,
            createdAt = System.currentTimeMillis(),
            body = (if (subject.isNotBlank()) "件名：$subject\n" else "") + body,
            lineLabel = "メール",
        )
        if (testMode) {
            db.messages().insert(base)
            audit.log("EMAIL_TEST_RECORDED", "テストモード（メールアプリは開かない）")
            return Outcome.TestRecorded
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            db.messages().insert(base.copy(actualMethod = MessageMethod.EMAIL, status = MessageStatus.OPENED))
            audit.log("EMAIL_APP_OPENED", "メールアプリを開いた（送信は利用者の操作）")
            Outcome.Opened
        } catch (e: ActivityNotFoundException) {
            ErrorLogger.report("メールを開く", e)
            Outcome.Refused("メールアプリが見つかりません（Gmail などのメールアプリを入れてください）")
        }
    }
}

/** メールアドレスの簡単な形式チェック（Android 非依存・単体テスト対象）。 */
object EmailAddress {
    private val PATTERN = Regex("^[^\\s@,;<>\"]+@[^\\s@,;<>\"]+\\.[^\\s@,;<>\"]+$")
    fun isValid(s: String): Boolean = PATTERN.matches(s.trim())
}
