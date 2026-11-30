package com.dendentel.app.lines

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * 端末の発信可能な回線（SIM/eSIM）一覧（F13 の端末内部分）。READ_PHONE_STATE が必要。
 * 本人番号の認証・VoIP 回線は未対応（F13/F14 技術検証待ち）。
 *
 * 機種によっては TelecomManager の通話アカウント一覧が空で返るため（2026-11-30 実機で SIM ありなのに
 * CALL_002 の報告）、次の順で回線を探す：
 *  1) TelecomManager.getCallCapablePhoneAccounts
 *  2) SubscriptionManager.getActiveSubscriptionInfoList（有効な SIM/eSIM）
 *  3) TelephonyManager の SIM 状態が「使用可能」なら「端末の既定の回線」
 * handle が null の回線は、発信時に回線を指定せず端末の既定の回線を使う。
 * 参考：[TelecomManager](https://developer.android.com/reference/android/telecom/TelecomManager)、
 * [SubscriptionManager](https://developer.android.com/reference/android/telephony/SubscriptionManager)（確認日 2026-11-30）
 */
class LineRepository(private val context: Context, private val showNumbers: () -> Boolean = { false }) {

    data class Line(val id: String, val label: String, val handle: PhoneAccountHandle?, val subId: Int? = null)

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun telecomLines(): List<Line> = try {
        val telecom = context.getSystemService(TelecomManager::class.java)
        telecom.callCapablePhoneAccounts.mapIndexed { i, handle ->
            val label = runCatching { telecom.getPhoneAccount(handle)?.label?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: "回線 ${i + 1}"
            Line(handle.id, label, handle)
        }
    } catch (e: Exception) {
        emptyList()
    }

    @SuppressLint("MissingPermission")
    private fun subscriptionLines(): List<Line> = try {
        val sm = context.getSystemService(SubscriptionManager::class.java)
        val tm = context.getSystemService(TelephonyManager::class.java)
        sm.activeSubscriptionInfoList.orEmpty().mapIndexed { i, info ->
            val handle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { tm.createForSubscriptionId(info.subscriptionId).phoneAccountHandle }.getOrNull()
            } else null
            val name = info.displayName?.toString()?.takeIf { it.isNotBlank() }
                ?: info.carrierName?.toString()?.takeIf { it.isNotBlank() }
                ?: "SIM ${info.simSlotIndex + 1}"
            Line("sub:${info.subscriptionId}", name, handle, info.subscriptionId)
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun hasNumberPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED

    /**
     * 機能スイッチ「自分の番号を表示」がオンで READ_PHONE_NUMBERS が許可されていれば、回線名に自分の番号を付ける。
     * SIM に番号が書かれていない場合などは取得できない（その場合は付けない）。番号はログに出さない。
     */
    @SuppressLint("MissingPermission")
    private fun withNumbers(list: List<Line>): List<Line> {
        if (!showNumbers() || !hasNumberPermission()) return list
        return list.map { l ->
            val number = runCatching {
                val subId = subscriptionIdFor(l)
                if (Build.VERSION.SDK_INT >= 33 && subId != null) {
                    context.getSystemService(SubscriptionManager::class.java).getPhoneNumber(subId)
                } else {
                    val tm = context.getSystemService(TelephonyManager::class.java)
                    @Suppress("DEPRECATION")
                    (if (subId != null) tm.createForSubscriptionId(subId) else tm).line1Number
                }
            }.getOrNull()?.takeIf { it.isNotBlank() }
            if (number != null) l.copy(label = "${l.label}（$number）") else l
        }
    }

    private fun simReady(): Boolean = try {
        context.getSystemService(TelephonyManager::class.java).simState == TelephonyManager.SIM_STATE_READY
    } catch (e: Exception) {
        false
    }

    fun lines(): List<Line> {
        if (hasPermission()) {
            telecomLines().takeIf { it.isNotEmpty() }?.let { return withNumbers(it) }
            subscriptionLines().takeIf { it.isNotEmpty() }?.let { return withNumbers(it) }
        }
        if (simReady()) return listOf(Line(DEFAULT_ID, "端末の既定の回線", null))
        return emptyList()
    }

    /** 回線が見つからないときの診断（画面表示用・個人情報なし）。 */
    fun diagnostics(): String {
        val sim = try {
            when (context.getSystemService(TelephonyManager::class.java).simState) {
                TelephonyManager.SIM_STATE_READY -> "使用可能"
                TelephonyManager.SIM_STATE_ABSENT -> "SIM なし"
                TelephonyManager.SIM_STATE_PIN_REQUIRED, TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PIN ロック中"
                TelephonyManager.SIM_STATE_NOT_READY -> "準備中"
                else -> "不明"
            }
        } catch (e: Exception) {
            "取得できません"
        }
        val perm = if (hasPermission()) "許可済み" else "未許可"
        return "SIM の状態：$sim／電話の権限：$perm／通話アカウント ${if (hasPermission()) telecomLines().size else 0} 件／有効な SIM ${if (hasPermission()) subscriptionLines().size else 0} 件"
    }

    fun find(id: String?): Line? = id?.let { wanted -> lines().firstOrNull { it.id == wanted } }

    /** SMS 送信に使うサブスクリプション ID（API 30+ のみ回線から取得、それ以外は既定）。 */
    @SuppressLint("MissingPermission")
    fun subscriptionIdFor(line: Line?): Int? {
        if (line == null) return null
        line.subId?.let { return it }
        val handle = line.handle ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !hasPermission()) return null
        return try {
            context.getSystemService(TelephonyManager::class.java).getSubscriptionId(handle).takeIf { it >= 0 }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val DEFAULT_ID = "default"
    }
}
