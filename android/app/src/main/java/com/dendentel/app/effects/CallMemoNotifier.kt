package com.dendentel.app.effects

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.dendentel.app.MainActivity
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.appContainer
import com.dendentel.app.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * 通話中メモの通知（2026-12-02 ユーザー要望）。
 * 自動発信で実際に発信している間だけ「通話中メモ」の通知を出し、通知の「メモを書く」から電話の画面のまま書ける。
 * 書いた内容は [AutoDialController.appendCallMemo] で通話後の結果入力のメモ欄に入る。
 * - 新しい権限は使わない（既存の POST_NOTIFICATIONS・機能スイッチ「通知」がオンのときだけ）。
 * - 個人情報は通知に出さない（相手の名前・番号・書いたメモの中身は表示しない。文字数のみ）。
 * 参考：[通知から直接返信する（RemoteInput）](https://developer.android.com/develop/ui/views/notifications/build-notification#reply-action)（確認日 2026-12-02）
 */
class CallMemoNotifier(
    private val context: Context,
    private val settings: SettingsRepository,
    private val autoDial: AutoDialController,
    scope: CoroutineScope,
) {
    init {
        scope.launch {
            autoDial.session.distinctUntilChangedBy { Triple(it?.id, it?.phase, it?.currentEventId) }.collect { s ->
                if (s != null && s.phase == AutoDialController.Phase.CALLING && !s.testMode) show(context, null) else cancel(context)
            }
        }
    }

    companion object {
        const val CHANNEL = "call_memo"
        const val NOTIFICATION_ID = 1002
        const val KEY_MEMO = "memo"
        private const val ACTION_MEMO = "com.dendentel.app.CALL_MEMO"

        fun canPost(context: Context, settings: SettingsRepository): Boolean =
            settings.current.features.notifications &&
                (Build.VERSION.SDK_INT < 33 ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

        /** 通知を出す（memoLength があれば「メモ n 文字」と表示）。 */
        fun show(context: Context, memoLength: Int?) {
            val c = context.appContainer
            if (!canPost(context, c.settings)) return
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java)
                if (Build.VERSION.SDK_INT >= 26) {
                    nm.createNotificationChannel(
                        NotificationChannel(CHANNEL, "通話中メモ", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) }
                    )
                }
                val open = PendingIntent.getActivity(
                    context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                // RemoteInput の入力を受け取るため FLAG_MUTABLE（宛先はこのアプリの受信クラスに固定）
                val reply = PendingIntent.getBroadcast(
                    context, 2, Intent(context, CallMemoReceiver::class.java).setAction(ACTION_MEMO),
                    PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
                )
                val input = RemoteInput.Builder(KEY_MEMO).setLabel("メモ（通話後の結果入力に入ります）").build()
                val action = NotificationCompat.Action.Builder(android.R.drawable.ic_menu_edit, "メモを書く", reply)
                    .addRemoteInput(input)
                    .setAllowGeneratedReplies(false)
                    .build()
                val text = if (memoLength == null) "「メモを書く」から、電話の画面のままメモできます。通話後の結果入力に引き継ぎます。"
                else "メモを追加しました（合計 $memoLength 文字）。続けて書けます。"
                val n = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_edit)
                    .setContentTitle("通話中メモ")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(open)
                    .addAction(action)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .build()
                @SuppressLint("MissingPermission")
                fun post() = NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
                post()
            }
        }

        fun cancel(context: Context) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
        }
    }
}

/** 通知の「メモを書く」で入力されたメモを受け取る（アプリ外には公開しない）。 */
class CallMemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CallMemoNotifier.KEY_MEMO)?.toString() ?: return
        val autoDial = context.appContainer.autoDial
        val s = autoDial.session.value
        if (s == null || !s.active) {
            CallMemoNotifier.cancel(context)
            return
        }
        autoDial.appendCallMemo(text)
        // 入力中の表示を終わらせるため、同じ通知を出し直す
        CallMemoNotifier.show(context, autoDial.callMemo.value.length)
    }
}
