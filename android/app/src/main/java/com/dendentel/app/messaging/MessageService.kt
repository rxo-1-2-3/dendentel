package com.dendentel.app.messaging

import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.Consent
import com.dendentel.app.data.MessageEvent
import com.dendentel.app.data.MessageMethod
import com.dendentel.app.data.MessageStatus
import com.dendentel.app.lines.LineRepository
import com.dendentel.app.stats.DayRange
import java.util.UUID

/**
 * メッセージ送信の共通処理（手動・応答なし連携の両方で使う）。
 * 安全チェック：拒否リスト、番号判定、日次上限、権限。テストモードでは送信せず TEST として記録する。
 */
class MessageService(
    private val db: AppDatabase,
    private val sms: SmsGateway,
    private val lines: LineRepository,
    private val audit: AuditLogger,
    private val now: () -> Long = System::currentTimeMillis,
    /** 機能スイッチ「SMS」。オフなら送信もテスト記録もしない。 */
    private val smsEnabled: () -> Boolean = { true },
) {
    sealed interface Outcome {
        data object TestRecorded : Outcome
        data object Sent : Outcome
        /** メッセージアプリを開いた（MMS。送信は利用者の操作で、成否はこのアプリでは分からない）。 */
        data object Opened : Outcome
        data class Refused(val reason: String) : Outcome
        data class Failed(val reason: String) : Outcome
    }

    suspend fun send(
        contactId: Long?,
        name: String,
        number: String,
        body: String,
        line: LineRepository.Line?,
        testMode: Boolean,
        dailyLimit: Int,
        sessionId: String? = null,
        /** 端末からの送信結果を待つ時間。送信予約（アラームで起きたとき）は短くする。 */
        timeoutMs: Long = 60_000,
    ): Outcome {
        if (!smsEnabled()) return Outcome.Refused("SMS 機能がオフです（管理 → 設定 → 権限と機能 でオンにできます）")
        if (body.isBlank()) return Outcome.Refused("本文が空です")
        if (contactId != null && db.contactMeta().get(contactId)?.consent == Consent.DENIED) {
            return Outcome.Refused("拒否リストの連絡先には送信しません（MSG_005）")
        }
        val check = AutomationPolicy.checkNumber(number)
        if (check != AutomationPolicy.NumberCheck.OK) return Outcome.Refused(AutomationPolicy.reasonLabel(check))

        val base = MessageEvent(
            messageId = UUID.randomUUID().toString(),
            sessionId = sessionId,
            contactId = contactId,
            contactName = name,
            number = number,
            plannedMethod = MessageMethod.SMS,
            actualMethod = MessageMethod.TEST,
            status = MessageStatus.TEST,
            createdAt = now(),
            body = body,
            lineLabel = line?.label ?: "既定",
        )
        if (testMode) {
            db.messages().insert(base)
            audit.log("SMS_TEST_RECORDED", "テストモード（未送信）")
            return Outcome.TestRecorded
        }

        val (from, to) = DayRange.of(now())
        val used = db.messages().countByActualMethod(from, to, MessageMethod.SMS)
        if (AutomationPolicy.remaining(used, dailyLimit) <= 0) {
            return Outcome.Refused("SMS の日次上限（$dailyLimit 件）に達しています（MSG_005）")
        }
        if (!sms.hasPermission()) return Outcome.Refused("SMS の権限がありません（MSG_001）")

        audit.log("SMS_SEND_APPROVED", "送信開始")
        return when (val r = sms.send(number, body, lines.subscriptionIdFor(line), timeoutMs)) {
            SmsGateway.SendResult.Sent -> {
                db.messages().insert(base.copy(actualMethod = MessageMethod.SMS, status = MessageStatus.SENT))
                Outcome.Sent
            }
            is SmsGateway.SendResult.Failed -> {
                db.messages().insert(base.copy(actualMethod = MessageMethod.SMS, status = MessageStatus.FAILED, errorCode = "SMS_${r.code}"))
                Outcome.Failed("SMS 送信に失敗しました（コード ${r.code}）")
            }
            SmsGateway.SendResult.NoPermission -> Outcome.Refused("SMS の権限がありません（MSG_001）")
            SmsGateway.SendResult.Timeout -> {
                db.messages().insert(base.copy(actualMethod = MessageMethod.UNKNOWN, status = MessageStatus.UNKNOWN, errorCode = "MSG_006"))
                Outcome.Failed("送信結果を確認できませんでした（MSG_006）")
            }
        }
    }

    /**
     * MMS（画像＋本文）：端末のメッセージアプリに宛先・本文・画像を入れて開く。送信ボタンは利用者が押す（D-027）。
     * [要検証] 日本の携帯会社の MMS（キャリアメールとの違い）と、SmsManager.sendMultimediaMessage での直接送信は機種・会社により動かないため使わない。
     * 送信予約はできない（アプリを開いて利用者が押すため）。
     */
    suspend fun openMms(
        context: android.content.Context,
        contactId: Long?,
        name: String,
        number: String,
        body: String,
        image: android.net.Uri?,
        testMode: Boolean,
    ): Outcome {
        if (!smsEnabled()) return Outcome.Refused("SMS 機能がオフです（管理 → 設定 → 権限と機能 でオンにできます）")
        if (image == null && body.isBlank()) return Outcome.Refused("画像か本文を入れてください")
        if (contactId != null && db.contactMeta().get(contactId)?.consent == Consent.DENIED) {
            return Outcome.Refused("拒否リストの連絡先には送信しません（MSG_005）")
        }
        val check = AutomationPolicy.checkNumber(number)
        if (check != AutomationPolicy.NumberCheck.OK) return Outcome.Refused(AutomationPolicy.reasonLabel(check))
        val base = MessageEvent(
            messageId = UUID.randomUUID().toString(),
            contactId = contactId,
            contactName = name,
            number = number,
            plannedMethod = MessageMethod.MMS,
            actualMethod = MessageMethod.TEST,
            status = MessageStatus.TEST,
            createdAt = now(),
            body = (if (image != null) "［画像あり］\n" else "") + body,
            lineLabel = "メッセージアプリ",
        )
        if (testMode) {
            db.messages().insert(base)
            audit.log("MMS_TEST_RECORDED", "テストモード（メッセージアプリは開かない）")
            return Outcome.TestRecorded
        }
        if (!SmsGateway.openMmsApp(context, number, body, image)) {
            return Outcome.Refused("メッセージアプリが見つかりません")
        }
        db.messages().insert(base.copy(actualMethod = MessageMethod.MMS, status = MessageStatus.OPENED))
        audit.log("MMS_APP_OPENED", "メッセージアプリを開いた（送信は利用者の操作）")
        return Outcome.Opened
    }
}
