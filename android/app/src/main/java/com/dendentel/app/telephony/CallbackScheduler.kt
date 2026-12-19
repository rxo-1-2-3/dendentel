package com.dendentel.app.telephony

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dendentel.app.MainActivity
import com.dendentel.app.appContainer
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.automation.CallbackPolicy
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.CallbackReservation
import com.dendentel.app.data.CallbackStatus
import com.dendentel.app.effects.CallMemoNotifier
import com.dendentel.app.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 再コール予約のお知らせ（2026-12-19 ユーザー要望・D-061）。
 *
 * 常駐サービスは使わない。決めた時刻に AlarmManager がアプリを起こし、[CallbackReceiver] が通知を出す。
 * **このクラスは電話をかけない。** 通知から開くのは標準のダイヤル画面（番号が入った状態）で、発信ボタンは人が押す。
 * 仕組みは [com.dendentel.app.messaging.SmsScheduler] に合わせているが、送信はしないため再起動では止めない（[CallbackPolicy]）。
 *
 * - 「アラームとリマインダー」（SCHEDULE_EXACT_ALARM）が許可されていれば時刻どおり（setExactAndAllowWhileIdle）。
 *   許可がなければ Android の都合で数分〜十数分遅れることがある（setAndAllowWhileIdle）。[要検証] 機種・省電力設定による遅れ幅。
 * - 再起動をまたいでもアラームは消えるため、次にアプリを開いたときに[refresh]で鳴らし直す（時刻を過ぎた分はその場で知らせる）。
 * 参考：[AlarmManager](https://developer.android.com/reference/android/app/AlarmManager)・
 * [Schedule alarms](https://developer.android.com/develop/background-work/services/alarms/schedule)（確認日 2026-12-19）
 */
class CallbackScheduler(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val audit: AuditLogger,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val dao get() = db.callbacks()
    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    /** 時刻どおりに起こせるか（Android 12 未満は許可不要）。 */
    fun canExact(): Boolean = Build.VERSION.SDK_INT < 31 || runCatching { alarms.canScheduleExactAlarms() }.getOrDefault(false)

    /** 予約を 1 件足す。すでに同じ番号で片付いていない予約があれば、その予約の時刻を変える（二重に知らせない）。 */
    suspend fun reserve(item: CallbackReservation): Long {
        val existing = if (item.number.isNotBlank()) dao.openFor(item.number) else null
        val id = if (existing != null) {
            dao.update(
                existing.copy(
                    scheduledAt = item.scheduledAt,
                    note = item.note.ifBlank { existing.note },
                    name = item.name.ifBlank { existing.name },
                    contactId = item.contactId ?: existing.contactId,
                    callEventId = item.callEventId ?: existing.callEventId,
                    status = CallbackStatus.PENDING,
                    resultText = "",
                    updatedAt = now(),
                ),
            )
            audit.log("CALLBACK_UPDATED", "再コール予約を更新")
            existing.id
        } else {
            val newId = dao.insert(item.copy(status = CallbackStatus.PENDING))
            audit.log("CALLBACK_RESERVED", "再コール予約を追加")
            newId
        }
        refresh()
        return id
    }

    suspend fun cancel(id: Long) {
        if (dao.changeOpen(id, CallbackStatus.CANCELLED, "取り消しました", now()) > 0) audit.log("CALLBACK_CANCELLED", "再コール予約を取り消し")
        refresh()
    }

    suspend fun done(id: Long) {
        if (dao.changeOpen(id, CallbackStatus.DONE, "対応済みにしました", now()) > 0) audit.log("CALLBACK_DONE", "再コール予約を対応済みに")
        clearNotification()
        refresh()
    }

    suspend fun snooze(id: Long, minutes: Int) {
        if (dao.snooze(id, CallbackPolicy.snoozeAt(now(), minutes), now()) > 0) audit.log("CALLBACK_SNOOZED", "再コール予約をあと回し（$minutes 分）")
        clearNotification()
        refresh()
    }

    /** アプリを開いたとき・予約を変えたとき：期限切れを止めて、次のアラームを合わせる（通知は出さない）。 */
    suspend fun refresh() = run(notify = false)

    /** アラームで起きたとき：時刻が来たものを知らせる。 */
    suspend fun onAlarm() = run(notify = true)

    private suspend fun run(notify: Boolean) = mutex.withLock {
        val t = now()
        if (!settings.current.features.callbackReminders) {
            // 機能がオフ：予約は消さず、お知らせだけ止める
            arm(null)
            return@withLock
        }
        val plan = CallbackPolicy.plan(dao.open(), t)
        plan.stop.forEach { (id, reason) -> dao.changeOpen(id, CallbackStatus.STOPPED, reason, t) }
        if (!notify) {
            // 時刻が来ているものがあれば、少し後に起きて知らせる（アプリの更新・強制停止でアラームが消えた場合）
            arm(if (plan.notifyNow.isNotEmpty()) t + CallbackPolicy.GAP_MS else plan.nextAt)
            return@withLock
        }
        arm(plan.nextAt)
        if (plan.notifyNow.isEmpty()) return@withLock
        plan.notifyNow.forEach { dao.markNotified(it.id, t) }
        audit.log("CALLBACK_NOTIFIED", "再コール予約を ${plan.notifyNow.size} 件お知らせ")
        post(plan.notifyNow)
    }

    private fun arm(at: Long?) {
        val pi = PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, CallbackReceiver::class.java).setAction(ACTION),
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

    /** かけ直す時刻を知らせる。押すと番号を入れたダイヤル画面が開く（発信ボタンは人が押す）。 */
    private fun post(items: List<CallbackReservation>) {
        if (!CallMemoNotifier.canPost(context, settings)) return
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "再コール予約", NotificationManager.IMPORTANCE_HIGH))
            }
            val first = items.first()
            val text = CallbackPolicy.notificationText(items)
            val open = PendingIntent.getActivity(
                context, 5, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val builder = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_action_call)
                .setContentTitle("かけ直す時刻です")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text + if (items.size > 1) "\nアプリの履歴 →「再度TEL」で一覧を見られます。" else ""))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
            if (items.size == 1 && first.number.isNotBlank()) {
                builder.addAction(0, "ダイヤルを開く", action(ACTION_DIAL, first.id, 11))
                builder.addAction(0, "15 分後", action(ACTION_SNOOZE, first.id, 12))
                builder.addAction(0, "対応済み", action(ACTION_DONE, first.id, 13))
            }
            val n = builder.build()
            @SuppressLint("MissingPermission")
            fun show() = NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
            show()
        }
    }

    private fun action(name: String, id: Long, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code,
        Intent(context, CallbackReceiver::class.java).setAction(name).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun clearNotification() {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /** 通知の「ダイヤルを開く」：番号を入れた標準のダイヤル画面を開くだけ（発信はしない）。 */
    suspend fun openDialerFor(id: Long) {
        val c = dao.get(id) ?: return
        clearNotification()
        if (c.number.isBlank()) return
        if (CallGateway.openDialer(context, c.number)) audit.log("CALLBACK_DIAL_OPENED", "再コール予約からダイヤル画面を開いた")
    }

    companion object {
        const val ACTION = "com.dendentel.app.CALLBACK_DUE"
        const val ACTION_SNOOZE = "com.dendentel.app.CALLBACK_SNOOZE"
        const val ACTION_DONE = "com.dendentel.app.CALLBACK_DONE"
        const val ACTION_DIAL = "com.dendentel.app.CALLBACK_DIAL"
        const val EXTRA_ID = "callbackId"
        const val CHANNEL = "callback_due"
        const val NOTIFICATION_ID = 1004
        private const val REQUEST_CODE = 42
        const val RECEIVER_BUDGET_MS = 9_500L
        /** 通知の「15 分後」。 */
        const val QUICK_SNOOZE_MIN = 15
    }
}

/** 再コール予約のアラームと通知の操作を受け取る（アプリ外には公開しない）。 */
class CallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val id = intent.getLongExtra(CallbackScheduler.EXTRA_ID, -1L)
        val result = goAsync()
        val scheduler = context.appContainer.callbacks
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(CallbackScheduler.RECEIVER_BUDGET_MS) {
                    when (action) {
                        CallbackScheduler.ACTION -> scheduler.onAlarm()
                        CallbackScheduler.ACTION_SNOOZE -> if (id > 0) scheduler.snooze(id, CallbackScheduler.QUICK_SNOOZE_MIN)
                        CallbackScheduler.ACTION_DONE -> if (id > 0) scheduler.done(id)
                        CallbackScheduler.ACTION_DIAL -> if (id > 0) scheduler.openDialerFor(id)
                        else -> Unit
                    }
                }
            } finally {
                result.finish()
            }
        }
    }
}
