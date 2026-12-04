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
        return when (val r = sms.send(number, body, lines.subscriptionIdFor(line))) {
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
}
