package com.dendentel.app.lines

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * 端末の発信可能な回線（SIM/eSIM）一覧（F13 の端末内部分）。READ_PHONE_STATE が必要。
 * 本人番号の認証・VoIP 回線は未対応（F13/F14 技術検証待ち）。
 */
class LineRepository(private val context: Context) {

    data class Line(val id: String, val label: String, val handle: PhoneAccountHandle)

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun lines(): List<Line> {
        if (!hasPermission()) return emptyList()
        return try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            telecom.callCapablePhoneAccounts.mapIndexed { i, handle ->
                val label = telecom.getPhoneAccount(handle)?.label?.toString()?.takeIf { it.isNotBlank() }
                    ?: "回線 ${i + 1}"
                Line(handle.id, label, handle)
            }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    fun find(id: String?): Line? = id?.let { wanted -> lines().firstOrNull { it.id == wanted } }

    /** SMS 送信に使うサブスクリプション ID（API 30+ のみ回線から取得、それ以外は既定）。 */
    @SuppressLint("MissingPermission")
    fun subscriptionIdFor(line: Line?): Int? {
        if (line == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !hasPermission()) return null
        return try {
            val tm = context.getSystemService(TelephonyManager::class.java)
            tm.getSubscriptionId(line.handle).takeIf { it >= 0 }
        } catch (e: Exception) {
            null
        }
    }
}
