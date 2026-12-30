package com.dendentel.app.forward

import android.content.Context

/**
 * インターネット経由の転送先の設定（2026-12-31 ユーザー要望 D-075・第 2 段階）。
 *
 * ## 秘密をどこに置くか
 *
 * メールのパスワード・Telegram のボットトークン・Slack の Webhook URL は**秘密**なので、
 * **この専用の設定ファイルにだけ**置き、データベースにもアプリ設定にも入れない。
 *
 * 理由：バックアップのファイルは**パスワードなし**（D-059）。アプリ設定やデータベースに入れると、
 * バックアップを開いた人に秘密がそのまま読まれる。ここに置けばバックアップに入らない。
 * （`AppBackup` の `EXCLUDED_SETTINGS` は、パスワード付きで保存するときには効かないので頼れない。）
 *
 * `[事実]` この置き方でも、端末の中では平文に近い。端末そのものを他人に渡さないこと。
 * 端末の暗号化（画面ロック）が最後の守りになる。
 *
 * ## ルール側に入れるもの
 *
 * 秘密でないあて先だけを [com.dendentel.app.data.ForwardRule.destination] に入れる。
 * - `mail` … 送り先のメールアドレス
 * - `telegram` … チャット ID
 * - `slack` / `webhook` … 空（URL はここの設定を使う）
 *
 * こうするとルールはバックアップに入って引き継げるが、秘密は端末に残る。
 */
object Transports {

    private const val PREFS = "forward_transports"

    /** メール（SMTP）。利用者自身のメール口座を使う。 */
    data class Mail(
        val host: String = "smtp.gmail.com",
        val port: Int = 587,
        /** true なら STARTTLS（587 番）、false なら最初から SSL（465 番）。 */
        val startTls: Boolean = true,
        val user: String = "",
        /** Gmail なら「アプリ パスワード」。ふだんのログイン用パスワードでは通らない。 */
        val password: String = "",
        /** 差出人。空なら [user] を使う。 */
        val from: String = "",
    ) {
        val ready: Boolean get() = host.isNotBlank() && user.isNotBlank() && password.isNotBlank()
    }

    /** Telegram。利用者が BotFather で作ったボットのトークンを使う。 */
    data class Telegram(val token: String = "") {
        val ready: Boolean get() = token.isNotBlank()
    }

    /** Slack。利用者が作った Incoming Webhook の URL。 */
    data class Slack(val url: String = "") {
        val ready: Boolean get() = url.startsWith("https://")
    }

    /** 任意の送り先（Webhook）。本文は JSON で POST する。 */
    data class Webhook(val url: String = "", val header: String = "") {
        val ready: Boolean get() = url.startsWith("https://")
    }

    fun mail(context: Context): Mail = with(prefs(context)) {
        Mail(
            host = getString("mail_host", "smtp.gmail.com").orEmpty(),
            port = getInt("mail_port", 587),
            startTls = getBoolean("mail_starttls", true),
            user = getString("mail_user", "").orEmpty(),
            password = getString("mail_password", "").orEmpty(),
            from = getString("mail_from", "").orEmpty(),
        )
    }

    fun setMail(context: Context, v: Mail) = prefs(context).edit()
        .putString("mail_host", v.host.trim())
        .putInt("mail_port", v.port.coerceIn(1, 65535))
        .putBoolean("mail_starttls", v.startTls)
        .putString("mail_user", v.user.trim())
        .putString("mail_password", v.password)
        .putString("mail_from", v.from.trim())
        .apply()

    fun telegram(context: Context): Telegram = Telegram(prefs(context).getString("tg_token", "").orEmpty())

    fun setTelegram(context: Context, v: Telegram) =
        prefs(context).edit().putString("tg_token", v.token.trim()).apply()

    fun slack(context: Context): Slack = Slack(prefs(context).getString("slack_url", "").orEmpty())

    fun setSlack(context: Context, v: Slack) =
        prefs(context).edit().putString("slack_url", v.url.trim()).apply()

    fun webhook(context: Context): Webhook = with(prefs(context)) {
        Webhook(getString("hook_url", "").orEmpty(), getString("hook_header", "").orEmpty())
    }

    fun setWebhook(context: Context, v: Webhook) = prefs(context).edit()
        .putString("hook_url", v.url.trim())
        .putString("hook_header", v.header.trim())
        .apply()

    /** 画面や記録に出すための伏せ字。秘密をそのまま出さないため。 */
    fun mask(secret: String): String = when {
        secret.isBlank() -> "（未設定）"
        secret.length <= 4 -> "****"
        else -> "****" + secret.takeLast(4)
    }

    /** URL のうち、見せてよい部分だけ（`https://hooks.slack.com/…` のように）。 */
    fun maskUrl(url: String): String {
        if (url.isBlank()) return "（未設定）"
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return "****"
        return "https://$host/…"
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
