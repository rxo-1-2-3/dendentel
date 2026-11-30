package com.dendentel.app.effects

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dendentel.app.MainActivity
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * 自動発信セッションの状態に合わせた補助機能（機能スイッチでオフにできる）。
 * - WAKE_LOCK：セッション中だけ CPU のスリープを抑える（最長 2 時間で自動解除）。画面は消えてよい。
 * - POST_NOTIFICATIONS：停止・完了を通知（個人情報は通知に出さない＝件数と理由のみ）。
 * - VIBRATE：停止・完了で短く振動。
 * 参考：[PowerManager.WakeLock](https://developer.android.com/reference/android/os/PowerManager.WakeLock)、
 * [通知の実行時権限](https://developer.android.com/develop/ui/views/notifications/notification-permission)（確認日 2026-11-30）
 */
class SessionEffects(
    private val context: Context,
    private val settings: SettingsRepository,
    private val autoDial: AutoDialController,
    scope: CoroutineScope,
) {
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastSessionId: String? = null
    private var wasActive = false

    init {
        scope.launch {
            autoDial.session.distinctUntilChangedBy { it?.id to it?.phase }.collect { s ->
                val active = s?.active == true
                if (active && !wasActive) acquire()
                if (!active && wasActive) {
                    release()
                    if (s != null && s.id == lastSessionId) finished(s)
                }
                if (s != null) lastSessionId = s.id
                wasActive = active
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquire() {
        if (!settings.current.features.wakeLock) return
        runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dendentel:autodial").apply {
                setReferenceCounted(false)
                acquire(2 * 60 * 60 * 1000L)
            }
        }
    }

    private fun release() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    private fun finished(s: AutoDialController.Session) {
        val f = settings.current.features
        val title = if (s.phase == AutoDialController.Phase.FINISHED) "自動発信が完了しました" else "自動発信が停止しました"
        val text = "処理済み ${s.completed} / ${s.targets.size} 件。${s.message}"
        if (f.notifications) notify(title, text)
        if (f.vibrate) vibrate()
    }

    private fun notify(title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "自動発信の状態", NotificationManager.IMPORTANCE_DEFAULT))
            }
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            @SuppressLint("MissingPermission")
            fun post() = NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
            post()
        }
    }

    private fun vibrate() {
        runCatching {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 200, 120, 200), -1))
        }
    }

    companion object {
        const val CHANNEL = "autodial_status"
        const val NOTIFICATION_ID = 1001
    }
}
