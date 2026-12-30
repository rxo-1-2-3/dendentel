package com.dendentel.app.forward

import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

/**
 * インターネット経由で送る部分（2026-12-31 ユーザー要望 D-075）。
 *
 * `[事実]` ここから先は**お客さんの SMS の中身が外のサーバーに出て行く**。
 * 認証情報はすべて利用者自身のもの（自分のメール口座・自分のボット・自分の Webhook）で、
 * アプリには何も埋め込まない。
 *
 * 失敗は例外にせず [Result] で返す。転送は 1 通ごとに記録を残すため、
 * 「何が起きたか」を文字で持ち帰る必要があるため。
 */
object NetSenders {

    data class Result(val ok: Boolean, val note: String)

    /** 通信の待ち時間（ミリ秒）。待ち続けて受信処理を止めないため短くする。 */
    private const val TIMEOUT_MS = 20_000

    // ---- メール（SMTP） ----

    /**
     * メールを送る。
     *
     * `[事実]` 日本語の件名・本文が文字化けしないよう、MIME の組み立ては JavaMail に任せる
     * （件名は RFC 2047 で符号化し、本文は UTF-8 で送る）。
     * `[事実]` Gmail では**ふだんのパスワードでは通らない**。「アプリ パスワード」が要る。
     */
    fun sendMail(cfg: Transports.Mail, to: String, subject: String, body: String): Result {
        if (!cfg.ready) return Result(false, "メールの設定が足りません（サーバー・利用者名・パスワード）。")
        if (to.isBlank()) return Result(false, "送り先のメールアドレスが空です。")
        return runCatching {
            val props = Properties().apply {
                put("mail.smtp.host", cfg.host)
                put("mail.smtp.port", cfg.port.toString())
                put("mail.smtp.auth", "true")
                put("mail.smtp.connectiontimeout", TIMEOUT_MS.toString())
                put("mail.smtp.timeout", TIMEOUT_MS.toString())
                put("mail.smtp.writetimeout", TIMEOUT_MS.toString())
                if (cfg.startTls) {
                    put("mail.smtp.starttls.enable", "true")
                    put("mail.smtp.starttls.required", "true")
                } else {
                    put("mail.smtp.ssl.enable", "true")
                }
            }
            val session = Session.getInstance(
                props,
                object : Authenticator() {
                    override fun getPasswordAuthentication() = PasswordAuthentication(cfg.user, cfg.password)
                },
            )
            val msg = MimeMessage(session).apply {
                setFrom(InternetAddress(cfg.from.ifBlank { cfg.user }))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
                setSubject(subject, "UTF-8")
                setText(body, "UTF-8")
            }
            Transport.send(msg)
            Result(true, "メールを送りました（${to}）。")
        }.getOrElse { e ->
            // 例外の文にパスワードが混ざることはまず無いが、念のため伏せる
            Result(false, "メールを送れませんでした（${redact(e.message ?: e.javaClass.simpleName, cfg.password)}）。")
        }
    }

    // ---- Telegram ----

    /**
     * Telegram へ送る。
     * `[事実]` ボットから話しかけられるのは、**先に利用者がそのボットに 1 回話しかけたチャット**だけ。
     * チャット ID が分からないときは、ボットに何か送ってから `getUpdates` で調べてもらう。
     */
    fun sendTelegram(cfg: Transports.Telegram, chatId: String, text: String): Result {
        if (!cfg.ready) return Result(false, "Telegram のボットトークンが未設定です。")
        if (chatId.isBlank()) return Result(false, "Telegram のチャット ID が空です。")
        val body = JSONObject().apply {
            put("chat_id", chatId)
            put("text", text)
        }
        return postJson("https://api.telegram.org/bot${cfg.token}/sendMessage", body.toString(), cfg.token)
            .let { if (it.ok) Result(true, "Telegram へ送りました。") else it }
    }

    // ---- Slack ----

    fun sendSlack(cfg: Transports.Slack, text: String): Result {
        if (!cfg.ready) return Result(false, "Slack の Webhook URL が未設定です（https で始まる必要があります）。")
        val body = JSONObject().apply { put("text", text) }
        return postJson(cfg.url, body.toString(), cfg.url)
            .let { if (it.ok) Result(true, "Slack へ送りました。") else it }
    }

    // ---- 任意の Webhook ----

    /**
     * 任意の送り先へ JSON で POST する。
     * 形：`{"sender": …, "body": …, "text": …, "at": …}`
     */
    fun sendWebhook(
        cfg: Transports.Webhook,
        sender: String,
        rawBody: String,
        text: String,
        at: Long,
    ): Result {
        if (!cfg.ready) return Result(false, "Webhook の URL が未設定です（https で始まる必要があります）。")
        val body = JSONObject().apply {
            put("sender", sender)
            put("body", rawBody)
            put("text", text)
            put("at", at)
        }
        val extra = cfg.header.takeIf { it.contains(":") }?.let {
            it.substringBefore(":").trim() to it.substringAfter(":").trim()
        }
        return postJson(cfg.url, body.toString(), cfg.header, extra)
            .let { if (it.ok) Result(true, "Webhook へ送りました。") else it }
    }

    // ---- 共通 ----

    /** JSON を POST する。[secret] は失敗の文から伏せる値。 */
    private fun postJson(
        url: String,
        json: String,
        secret: String,
        extraHeader: Pair<String, String>? = null,
    ): Result = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            extraHeader?.let { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code in 200..299) {
                Result(true, "送りました。")
            } else {
                val why = runCatching {
                    conn.errorStream?.bufferedReader()?.use(BufferedReader::readText).orEmpty().take(200)
                }.getOrDefault("")
                Result(false, "送れませんでした（HTTP $code${if (why.isBlank()) "" else "：" + redact(why, secret)}）。")
            }
        } finally {
            runCatching { conn.disconnect() }
        }
    }.getOrElse { e ->
        Result(false, "送れませんでした（${redact(e.message ?: e.javaClass.simpleName, secret)}）。")
    }

    /** 記録に秘密が残らないよう伏せる。 */
    fun redact(text: String, secret: String): String =
        if (secret.length >= 8) text.replace(secret, "****") else text
}
