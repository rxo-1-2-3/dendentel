package com.dendentel.app.forward

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.dendentel.app.CommunicationApp
import com.dendentel.app.audit.ErrorLogger
import com.dendentel.app.data.ForwardRule
import kotlinx.coroutines.launch

/**
 * 他アプリの通知を読んで転送する（2026-12-31 ユーザー要望 D-076・第 3 段階）。
 *
 * ## これは強い権限
 *
 * `[事実]` 通知アクセスを許すと、**この端末に出るすべてのアプリの通知**が読めるようになる。
 * 銀行・メッセージ・健康など、思いつくかぎりの中身が通る。利用者が設定画面で手で許すまで何も読めない。
 * （確認日 2026-12-31・https://developer.android.com/reference/android/service/notification/NotificationListenerService ）
 *
 * そのため、このアプリは**見張るアプリを選んでもらう**（[WatchedApps]）。
 * 既定は空で、1 つも選ばないかぎり通知は 1 件も転送しない。
 *
 * ## やらないこと
 *
 * `[事実]` 通知を**消す**ことと、通知の中の**ボタンを押す**ことはしない。
 * どちらも `NotificationListenerService` では技術的に可能だが、
 * 「利用者に気づかせないまま通知を消す」「利用者が押していないボタンを押す」は
 * 攻撃手法として分類されている（MITRE ATT&CK T1517）。ここでは**読むだけ**にする。
 */
class NotificationForwardService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val sbn = sbn ?: return
        val app = applicationContext as? CommunicationApp ?: return
        val container = app.container

        // 自分の通知は転送しない（転送の知らせを転送して延々と繰り返さないため）
        if (sbn.packageName == packageName) return

        val settings = ForwardSettings.get(this)
        if (!settings.enabled) return
        if (!container.settings.current.features.smsForward) return
        if (!NotificationAccess.watchEnabled(this)) return
        if (sbn.packageName !in WatchedApps.get(this)) return

        val n = sbn.notification ?: return
        // 常駐の表示（音楽の再生中・同期中など）とまとめの見出しは転送しない。
        // 中身が無いか、同じ物が何度も出るため
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: n.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val body = listOf(title, text).filter { it.isNotBlank() }.joinToString("\n")
        if (body.isBlank()) return

        val label = appLabel(sbn.packageName)
        val incoming = ForwardPolicy.Incoming(
            // 送信元の欄にはアプリの名前を入れる。ルールの「送信元」でアプリを絞れるようにするため
            sender = label.ifBlank { sbn.packageName },
            body = body,
            receivedAt = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
            senderName = label,
            source = ForwardRule.SOURCE_NOTIFICATION,
        )

        container.scope.launch {
            runCatching { SmsForwarder(applicationContext, container).handle(incoming) }
                .onFailure { ErrorLogger.report("通知の転送", it) }
        }
    }

    /** アプリの名前。取れなければ空（パッケージ名で代用する）。 */
    private fun appLabel(pkg: String): String = runCatching {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("")
}

/**
 * 通知アクセスが許されているかの確認と、設定画面を開くこと（D-076）。
 */
object NotificationAccess {

    private const val PREFS = "notification_forward"

    /** 通知の転送を使うか。既定は切。通知アクセスを許しただけでは転送しない。 */
    fun watchEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun setWatchEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
    }

    /**
     * 利用者が通知アクセスを許しているか。
     *
     * `[事実]` `isNotificationListenerAccessGranted` は API 27 から。
     * このアプリは API 26 から動くので、それより前は `Settings.Secure` の
     * `enabled_notification_listeners` を見る。
     */
    fun granted(context: Context): Boolean {
        val component = ComponentName(context, NotificationForwardService::class.java)
        if (Build.VERSION.SDK_INT >= 27) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            runCatching { nm?.isNotificationListenerAccessGranted(component) }.getOrNull()?.let { return it }
        }
        val listed = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        }.getOrDefault("")
        return listed.split(":").any {
            runCatching { ComponentName.unflattenFromString(it) }.getOrNull() == component
        }
    }

    /** 通知アクセスの設定画面を開く。許可はこの画面で利用者が行う（アプリからは変えられない）。 */
    fun openSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
}

/**
 * 見張るアプリの一覧（D-076）。
 *
 * **選んだアプリの通知だけ**を読む。既定は空なので、何も選ばなければ 1 件も転送しない。
 * 置き場所はこの端末だけ（バックアップを別の端末に戻しても、勝手に見張り始めないため）。
 */
object WatchedApps {

    private const val PREFS = "notification_forward"
    private const val KEY = "packages"

    fun get(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty()

    fun set(context: Context, packages: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY, packages.toSet())
            .apply()
    }

    fun toggle(context: Context, pkg: String, on: Boolean) {
        val now = get(context).toMutableSet()
        if (on) now += pkg else now -= pkg
        set(context, now)
    }
}
