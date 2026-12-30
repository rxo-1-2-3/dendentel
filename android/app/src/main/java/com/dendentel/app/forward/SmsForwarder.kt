package com.dendentel.app.forward

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.dendentel.app.AppContainer
import com.dendentel.app.audit.ErrorLogger
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.ForwardLogEntry
import com.dendentel.app.data.ForwardRule
import com.dendentel.app.messaging.SmsGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 届いた SMS を受け取って転送する（2026-12-31 ユーザー要望 D-074）。
 *
 * `[事実]` 既定の SMS アプリにならなくても、`RECEIVE_SMS` の許可と `SMS_RECEIVED` の受信で
 * 新着 SMS を**読む**ことはできる。既定のアプリだけができるのは SMS 保存領域への**書き込み**で、
 * 転送には要らない。
 * （確認日 2026-12-31・https://android-developers.googleblog.com/2013/10/getting-your-sms-apps-ready-for-kitkat.html ）
 *
 * `[事実]` 長い SMS は分割されて届くので、[Telephony.Sms.Intents.getMessagesFromIntent] で
 * 取れた分を**送信元ごとにつないで 1 通として扱う**。
 *
 * 転送するかどうかは [ForwardPolicy] が決める。ここは受け取って渡し、結果を記録するだけ。
 */
class SmsForwardReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val container = (context.applicationContext as? com.dendentel.app.CommunicationApp)?.container ?: return

        // 分割された分を送信元ごとにつなぐ
        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull() ?: return
        if (parts.isEmpty()) return
        val sender = parts.firstOrNull { !it.originatingAddress.isNullOrBlank() }?.originatingAddress.orEmpty()
        val body = parts.joinToString("") { it.messageBody.orEmpty() }
        val at = parts.firstOrNull()?.timestampMillis?.takeIf { it > 0 } ?: System.currentTimeMillis()
        if (sender.isBlank() && body.isBlank()) return

        // 受信の処理は数秒で終わらせる必要があるので、送信は別のコルーチンで行う
        val pending = goAsync()
        container.scope.launch {
            try {
                SmsForwarder(context.applicationContext, container).handle(
                    ForwardPolicy.Incoming(sender = sender, body = body, receivedAt = at),
                )
            } catch (e: Exception) {
                ErrorLogger.report("SMS の転送", e)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * 転送の本体（D-074）。
 *
 * `[事実]` 実際の送信は [SmsGateway] が行う。1 通ごとに通信料がかかるため、
 * [ForwardPolicy] の歯止め（往復・二重受信・1 日の上限）を必ず通してから送る。
 */
class SmsForwarder(
    private val context: Context,
    private val container: AppContainer,
) {
    /** 最近転送した物の目印 → 転送した時刻。二重受信を捨てるために使う。 */
    private val recent: MutableMap<String, Long> get() = shared

    suspend fun handle(incoming: ForwardPolicy.Incoming) = withContext(Dispatchers.IO) {
        // 機能スイッチ（設定・バックアップに入る）と、転送画面の大元のスイッチ（この端末だけ）の
        // **両方**が入のときだけ転送する。後者が端末固有なので、別の端末にバックアップを戻しても
        // 身に覚えのない転送は始まらない（D-074）。
        if (!container.settings.current.features.smsForward) return@withContext
        val settings = ForwardSettings.get(context)
        if (!settings.enabled) return@withContext

        val rules = container.db.forwardRules().all()
        if (rules.none { it.enabled }) return@withContext

        // 電話帳に名前があれば文面に使えるようにする
        val named = incoming.copy(senderName = lookupName(incoming.sender))

        val since = com.dendentel.app.stats.DayRange.of(System.currentTimeMillis()).first
        val sentToday = container.db.forwardLog().forwardedSince(since)

        val decision = ForwardPolicy.decide(
            incoming = named,
            rules = rules,
            myNumbers = myNumbers(),
            recent = recent,
            sentToday = sentToday,
            dailyLimit = settings.dailyLimit,
        )

        when (decision) {
            is ForwardPolicy.Decision.Skip -> {
                // 転送しなかった分も残す。「なぜ来ないのか」が後から分かるように
                container.db.forwardLog().put(
                    ForwardLogEntry(
                        at = named.receivedAt, sender = named.sender, body = named.body,
                        forwarded = false, note = decision.why,
                    ),
                )
            }
            is ForwardPolicy.Decision.Forward -> {
                recent[ForwardPolicy.recentKey(named)] = named.receivedAt
                val sent = dispatch(decision, named)
                container.db.forwardLog().put(
                    ForwardLogEntry(
                        at = named.receivedAt, sender = named.sender, body = named.body,
                        ruleName = decision.rule.name,
                        destination = destinationFor(decision),
                        forwarded = sent.ok,
                        note = sent.note,
                    ),
                )
                // 送れなかった分は「送った物」として覚えない（直したあともう一度来たら送れるように）
                if (!sent.ok) recent.remove(ForwardPolicy.recentKey(named))
            }
        }
        // 記録が際限なく増えないよう、古い分を落とす
        runCatching { container.db.forwardLog().deleteBefore(System.currentTimeMillis() - KEEP_LOG_MS) }
    }

    /**
     * 種類に応じて送る（D-075）。
     * `[事実]` SMS 以外は**お客さんの SMS の中身が外のサーバーに出て行く**。
     * 認証情報はすべて利用者自身の物で、アプリには何も埋め込んでいない。
     */
    private suspend fun dispatch(d: ForwardPolicy.Decision.Forward, incoming: ForwardPolicy.Incoming): NetSenders.Result =
        when (d.rule.kind) {
            ForwardRule.KIND_SMS -> {
                val r = runCatching { container.sms.send(d.to, d.text, subscriptionId = null) }
                val ok = r.getOrNull() is SmsGateway.SendResult.Sent
                NetSenders.Result(
                    ok,
                    if (ok) "転送しました（SMS・${d.to}）。" else {
                        "SMS を送れませんでした（" +
                            (r.exceptionOrNull()?.javaClass?.simpleName ?: r.getOrNull()?.toString() ?: "不明") + "）。"
                    },
                )
            }
            ForwardRule.KIND_MAIL -> NetSenders.sendMail(
                Transports.mail(context),
                to = d.to,
                subject = "SMS 転送：" + incoming.senderName.ifBlank { incoming.sender },
                body = d.text,
            )
            ForwardRule.KIND_TELEGRAM -> NetSenders.sendTelegram(Transports.telegram(context), d.to, d.text)
            ForwardRule.KIND_SLACK -> NetSenders.sendSlack(Transports.slack(context), d.text)
            ForwardRule.KIND_WEBHOOK -> NetSenders.sendWebhook(
                Transports.webhook(context), incoming.sender, incoming.body, d.text, incoming.receivedAt,
            )
            else -> NetSenders.Result(false, "知らない転送の種類です（${d.rule.kind}）。")
        }

    /** 記録に残すあて先。秘密は残さない。 */
    private fun destinationFor(d: ForwardPolicy.Decision.Forward): String = when (d.rule.kind) {
        ForwardRule.KIND_SLACK -> "Slack " + Transports.maskUrl(Transports.slack(context).url)
        ForwardRule.KIND_WEBHOOK -> "Webhook " + Transports.maskUrl(Transports.webhook(context).url)
        ForwardRule.KIND_TELEGRAM -> "Telegram " + d.to
        ForwardRule.KIND_MAIL -> d.to
        else -> d.to
    }

    /** 読み込み済みの連絡先から名前を引く。読み込み前・見つからなければ空（文面は番号のまま）。 */
    private fun lookupName(number: String): String = runCatching {
        val key = number.filter(Char::isDigit).takeLast(9)
        if (key.isEmpty()) return@runCatching ""
        val loaded = container.contacts.state.value as? ContactsStore.State.Loaded ?: return@runCatching ""
        loaded.contacts.firstOrNull { c ->
            c.phoneNumbers.any { it.filter(Char::isDigit).takeLast(9) == key }
        }?.displayName.orEmpty()
    }.getOrDefault("")

    /**
     * この端末の番号。
     * `[事実]` 端末の番号は取れないことが多い（SIM・事業者による）。取れた分だけの**気休め**で、
     * 往復の歯止めは「送信元と転送先が同じなら止める」と「同じ中身は捨てる」が本体。
     */
    private fun myNumbers(): Set<String> = runCatching {
        container.lines.lines().mapNotNull { line ->
            line.label.filter(Char::isDigit).takeIf { it.length >= 10 }
        }.toSet()
    }.getOrDefault(emptySet())

    companion object {
        /** 記録を残す期間（30 日）。 */
        private const val KEEP_LOG_MS = 30L * 24 * 60 * 60 * 1000

        /**
         * プロセスの中で共有する「最近転送した物」。
         * 受信のたびにレシーバが作られるため、インスタンスに持たせると二重受信を捨てられない。
         */
        private val shared = java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, Long>(64, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 200
            },
        )
    }
}
