package com.dendentel.app.messaging

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dendentel.app.MainActivity
import com.dendentel.app.appContainer
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.ScheduledMessage
import com.dendentel.app.data.ScheduledStatus
import com.dendentel.app.effects.CallMemoNotifier
import com.dendentel.app.lines.LineRepository
import com.dendentel.app.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * SMS の送信予約（2026-12-03 ユーザー要望・D-027）。
 * 常駐サービスは使わない。決めた時刻に AlarmManager がアプリを起こし、[ScheduledSmsReceiver] が 1 件ずつ順に送る（1 回に約 8 秒まで、残りは 15 秒後に起きて続きを送る）。
 * [要検証] Android の SMS 送信数の見張り（短時間に多数送ると確認画面が出る）と、省電力中に起きる間隔の制限。
 * - 「アラームとリマインダー」（SCHEDULE_EXACT_ALARM）が許可されていれば時刻どおり（setExactAndAllowWhileIdle）。
 *   許可がなければ Android の都合で数分〜十数分遅れることがある（setAndAllowWhileIdle）。[要検証] 機種・省電力設定による遅れ幅。
 * - 再起動をまたいだ予約は自動で再開しない（RECEIVE_BOOT_COMPLETED は使わない）。次にアプリを開いたとき「止まりました」と表示する。
 * - 送る直前に SENDING にしてから送る。途中で処理が打ち切られても、同じ SMS を自動で送り直さない。
 * 参考：[AlarmManager](https://developer.android.com/reference/android/app/AlarmManager)・
 * [Schedule alarms](https://developer.android.com/develop/background-work/services/alarms/schedule)（確認日 2026-12-03）
 */
class SmsScheduler(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val messages: MessageService,
    private val lines: LineRepository,
    private val audit: AuditLogger,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val dao get() = db.scheduledMessages()
    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    /** 端末の起動回数（再起動の判定に使う）。取れなければ -1。 */
    fun bootCount(): Int = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1)

    /** 時刻どおりに起こせるか（Android 12 未満は許可不要）。 */
    fun canExact(): Boolean = Build.VERSION.SDK_INT < 31 || runCatching { alarms.canScheduleExactAlarms() }.getOrDefault(false)

    suspend fun schedule(items: List<ScheduledMessage>) {
        val boot = bootCount()
        dao.insertAll(items.map { it.copy(bootCount = boot, status = ScheduledStatus.PENDING) })
        audit.log("SMS_SCHEDULED", "送信予約 ${items.size} 件")
        refresh()
    }

    suspend fun cancel(id: Long) {
        if (dao.changePending(id, ScheduledStatus.CANCELLED, "取り消しました", now()) > 0) audit.log("SMS_SCHEDULE_CANCELLED", "送信予約を取り消し")
        refresh()
    }

    /** アプリを開いたとき・予約を変えたとき：止めるものを止めて、次のアラームを合わせる（送信はしない）。 */
    suspend fun refresh() = run(send = false)

    /** アラームで起きたとき：時刻が来たものを 1 件送る。 */
    suspend fun onAlarm() = run(send = true)

    private suspend fun run(send: Boolean) = mutex.withLock {
        val started = now()
        if (!settings.current.features.scheduledSms) {
            dao.pending().forEach { dao.changePending(it.id, ScheduledStatus.STOPPED, "送信予約の機能がオフのため止めました", started) }
            arm(null)
            return@withLock
        }
        val boot = bootCount()
        val counts = LinkedHashMap<String, Int>()
        var more = false
        while (true) {
            val t = now()
            val plan = SchedulePolicy.plan(dao.pending(), t, boot, dao.lastActivityAt())
            plan.stop.forEach { (id, reason) -> dao.changePending(id, ScheduledStatus.STOPPED, reason, t) }
            val m = plan.sendNow
            more = m != null || plan.nextAt != null
            if (!send) {
                // 時刻が来ているもの（アプリの更新・強制停止でアラームが消えた場合）は、少し後に起きて送る（止まっていた時間が 1 時間以内のものだけ）
                arm(if (m != null) t + SchedulePolicy.GAP_MS else plan.nextAt)
                return@withLock
            }
            val left = started + SEND_BUDGET_MS - t
            if (m == null || left < MIN_SEND_MS) {
                // 送れなかった分は少し後に起きて送る
                arm(if (m != null) t + SchedulePolicy.GAP_MS else plan.nextAt)
                break
            }
            // 送る前に次のアラームを合わせる（送信中に処理が打ち切られても、残りの予約が止まらないように）
            arm(plan.nextAt)
            if (dao.changePending(m.id, ScheduledStatus.SENDING, "", null) == 0) continue
            val s = settings.current
            val r = messages.send(
                m.contactId, m.name, m.number, m.body, lines.find(s.lineId), s.testMode, s.dailySmsLimit,
                timeoutMs = minOf(SEND_TIMEOUT_MS, left),
            )
            val (status, text) = when (r) {
                MessageService.Outcome.Sent -> ScheduledStatus.SENT to "端末からの送信成功（相手への配信・既読は未確認）"
                MessageService.Outcome.TestRecorded -> ScheduledStatus.TEST to "テストモードのため送信していません"
                MessageService.Outcome.Opened -> ScheduledStatus.UNKNOWN to "メッセージアプリを開きました"
                is MessageService.Outcome.Refused -> ScheduledStatus.FAILED to r.reason
                is MessageService.Outcome.Failed ->
                    (if (r.reason.contains("MSG_006")) ScheduledStatus.UNKNOWN else ScheduledStatus.FAILED) to r.reason
            }
            dao.update(m.copy(status = status, resultText = text, doneAt = now()))
            counts[status] = (counts[status] ?: 0) + 1
        }
        if (counts.isNotEmpty()) notifyResult(counts, more)
    }

    private fun arm(at: Long?) {
        val pi = PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, ScheduledSmsReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val am = alarms
        if (at == null) {
            am.cancel(pi)
            return
        }
        try {
            if (canExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            // 確認のあとに許可が取り消された場合など：時刻どおりでない方法にする
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** 送信の結果を通知する（名前・番号・本文は出さない）。 */
    private fun notifyResult(counts: Map<String, Int>, more: Boolean) {
        if (!CallMemoNotifier.canPost(context, settings)) return
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "SMS の送信予約", NotificationManager.IMPORTANCE_DEFAULT))
            }
            val open = PendingIntent.getActivity(
                context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val text = "予約した SMS を処理しました（" + counts.entries.joinToString("・") { (k, v) -> "${ScheduledStatus.label(k)} $v 件" } + "）。" +
                if (more) "残りも予約どおり送ります。" else ""
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_action_email)
                .setContentTitle("予約した SMS")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
            @SuppressLint("MissingPermission")
            fun post() = NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
            post()
        }
    }

    companion object {
        const val ACTION = "com.dendentel.app.SCHEDULED_SMS"
        const val CHANNEL = "scheduled_sms"
        const val NOTIFICATION_ID = 1003
        private const val REQUEST_CODE = 41
        /** アラームで起きたときの受信処理は約 10 秒で打ち切られるため、1 回に送るのは 8 秒まで・1 件の結果を待つのは 7 秒まで。 */
        const val SEND_TIMEOUT_MS = 7_000L
        const val SEND_BUDGET_MS = 8_000L
        /** 残り時間がこれより短ければ、次に起きたときに送る。 */
        const val MIN_SEND_MS = 3_000L
        const val RECEIVER_BUDGET_MS = 9_500L

        /** 「アラームとリマインダー」の設定画面を開く（Android 12 以上）。 */
        fun openExactAlarmSettings(context: Context) {
            val intents = buildList {
                if (Build.VERSION.SDK_INT >= 31) {
                    add(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${context.packageName}")))
                }
                add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
            }
            for (i in intents) {
                try {
                    context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                } catch (e: android.content.ActivityNotFoundException) {
                    // 次の候補へ
                }
            }
        }
    }
}

/** 送信予約のアラームを受け取る（アプリ外には公開しない）。 */
class ScheduledSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SmsScheduler.ACTION) return
        val result = goAsync()
        val scheduler = context.appContainer.scheduler
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(SmsScheduler.RECEIVER_BUDGET_MS) { scheduler.onAlarm() }
            } finally {
                result.finish()
            }
        }
    }
}
