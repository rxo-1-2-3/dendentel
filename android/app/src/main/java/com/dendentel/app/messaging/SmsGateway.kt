package com.dendentel.app.messaging

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * SMS 送信（F06）。SEND_SMS が必要。
 * テストモード OFF かつ、対象・内容・回線を確認ダイアログで承認した場合のみ呼ぶこと。
 *
 * [事実] SmsManager の sentIntent で「端末から送信できたか」は分かるが、相手への配信・既読は保証されない（F09）。
 * 参考：[SmsManager](https://developer.android.com/reference/android/telephony/SmsManager)（確認日 2026-11-29）
 */
class SmsGateway(private val context: Context) {

    sealed interface SendResult {
        data object Sent : SendResult
        data class Failed(val code: Int) : SendResult
        data object NoPermission : SendResult   // MSG_001
        data object Timeout : SendResult        // 結果不明（MSG_006）
    }

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    private fun manager(subscriptionId: Int?): SmsManager =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (subscriptionId != null) base.createForSubscriptionId(subscriptionId) else base
        } else {
            if (subscriptionId != null) SmsManager.getSmsManagerForSubscriptionId(subscriptionId) else SmsManager.getDefault()
        }

    suspend fun send(number: String, text: String, subscriptionId: Int?, timeoutMs: Long = 60_000): SendResult {
        if (!hasPermission()) return SendResult.NoPermission
        val action = "com.dendentel.app.SMS_SENT." + UUID.randomUUID()
        val sms = try {
            manager(subscriptionId)
        } catch (e: Exception) {
            return SendResult.Failed(-1)
        }
        val parts = sms.divideMessage(text)
        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<SendResult> { cont ->
                var remaining = parts.size
                var failure: Int? = null
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, intent: Intent) {
                        if (resultCode != Activity.RESULT_OK) failure = resultCode
                        remaining--
                        if (remaining <= 0) {
                            runCatching { context.unregisterReceiver(this) }
                            if (cont.isActive) cont.resume(failure?.let { SendResult.Failed(it) } ?: SendResult.Sent)
                        }
                    }
                }
                ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
                cont.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
                try {
                    val intents = ArrayList(parts.indices.map { i ->
                        PendingIntent.getBroadcast(
                            context, i,
                            Intent(action).setPackage(context.packageName),
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                        )
                    })
                    if (parts.size == 1) {
                        sms.sendTextMessage(number, null, text, intents[0], null)
                    } else {
                        sms.sendMultipartTextMessage(number, null, parts, intents, null)
                    }
                } catch (e: SecurityException) {
                    runCatching { context.unregisterReceiver(receiver) }
                    if (cont.isActive) cont.resume(SendResult.NoPermission)
                } catch (e: Exception) {
                    runCatching { context.unregisterReceiver(receiver) }
                    if (cont.isActive) cont.resume(SendResult.Failed(-1))
                }
            }
        }
        return result ?: SendResult.Timeout
    }

    companion object {
        /**
         * 端末の SMS アプリを、宛先と本文を入れた状態で開く（ACTION_SENDTO）。SEND_SMS 権限は不要で、送信は利用者が SMS アプリで行う。
         * Android 13 以降の「制限付き設定」で SMS 権限を許可できない場合の代わりの方法。
         * 参考：[Intent.ACTION_SENDTO](https://developer.android.com/reference/android/content/Intent#ACTION_SENDTO)（確認日 2026-11-30）
         */
        fun openSmsApp(context: android.content.Context, number: String, body: String): Boolean = try {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", number, null))
                    .putExtra("sms_body", body)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: android.content.ActivityNotFoundException) {
            false
        }

        /**
         * MMS 用：画像と本文を入れて、端末の既定のメッセージアプリを開く（ACTION_SEND）。権限は不要で、送信は利用者が押す。
         * 宛先（address）・本文（sms_body）を受け取るかはメッセージアプリによる [要検証]。受け取らない場合は、開いた画面で宛先を選ぶ。
         * 画像がなければ SMS と同じ ACTION_SENDTO で開く。
         * 参考：[Intent.ACTION_SEND](https://developer.android.com/reference/android/content/Intent#ACTION_SEND)・
         * [Telephony.Sms.getDefaultSmsPackage](https://developer.android.com/reference/android/provider/Telephony.Sms#getDefaultSmsPackage(android.content.Context))（確認日 2026-12-03）
         */
        fun openMmsApp(context: Context, number: String, body: String, image: android.net.Uri?): Boolean {
            if (image == null) return openSmsApp(context, number, body)
            val base = Intent(Intent.ACTION_SEND)
                .setType(context.contentResolver.getType(image) ?: "image/*")
                .putExtra(Intent.EXTRA_STREAM, image)
                .putExtra("address", number)
                .putExtra("sms_body", body)
                .putExtra(Intent.EXTRA_TEXT, body)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            base.clipData = android.content.ClipData.newRawUri("", image)
            val sms = runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
            val candidates = listOfNotNull(
                sms?.let { Intent(base).setPackage(it) },
                Intent.createChooser(base, "メッセージアプリを選ぶ").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            for (i in candidates) {
                try {
                    context.startActivity(i)
                    return true
                } catch (e: android.content.ActivityNotFoundException) {
                    // 次の候補へ
                }
            }
            return false
        }
    }
}
