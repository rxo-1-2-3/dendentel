package com.dendentel.app.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import com.dendentel.app.audit.ErrorLogger
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

/**
 * 発信の窓口（F04/F05）。
 *
 * - openDialer：標準のダイヤル画面に番号を入れて開くだけ（ACTION_DIAL）。発信ボタンは人が押す。権限不要。
 * - placeCall：直接発信（CALL_PHONE 必須）。テストモード OFF かつ確認ダイアログで承認された場合のみ呼ぶこと。
 *
 * 参考：[Telecom](https://developer.android.com/develop/connectivity/telecom)（確認日 2026-11-29）
 */
object CallGateway {

    fun hasCallPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    fun openDialer(context: Context, number: String): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (e: ActivityNotFoundException) {
        ErrorLogger.report("ダイヤル画面を開く", e)
        false
    }

    sealed interface PlaceResult {
        data object Placed : PlaceResult
        data object NoPermission : PlaceResult   // PERM_001
        data object Failed : PlaceResult         // CALL_004
    }

    /**
     * 直接発信する。
     * 1) 回線の指定（handle）が、今この端末で発信に使える回線の中にあるときだけ指定する。
     *    見つからない回線を指定すると、機種によっては何も起きずに発信されないため（2026-12-02 実機で発信できない報告）。
     * 2) TelecomManager.placeCall で発信し、使えない機種では ACTION_CALL（標準の発信）で発信し直す。
     * 番号は数字と先頭の + だけにして渡す（ハイフン・空白などは除く）。
     */
    @SuppressLint("MissingPermission")
    fun placeCall(context: Context, number: String, handle: PhoneAccountHandle?): PlaceResult {
        if (!hasCallPermission(context)) return PlaceResult.NoPermission
        val dial = dialString(number)
        if (dial.isEmpty()) return PlaceResult.Failed
        val uri = Uri.fromParts("tel", dial, null)
        val telecom = context.getSystemService(TelecomManager::class.java)
        val usable = handle?.takeIf { h -> runCatching { telecom.callCapablePhoneAccounts.contains(h) }.getOrDefault(false) }
        return try {
            val extras = Bundle()
            if (usable != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, usable)
            telecom.placeCall(uri, extras)
            PlaceResult.Placed
        } catch (e: SecurityException) {
            ErrorLogger.report("回線を選んで発信", e, ErrorLogger.WARN)
            callIntent(context, uri, usable)
        } catch (e: Exception) {
            ErrorLogger.report("回線を選んで発信", e, ErrorLogger.WARN)
            callIntent(context, uri, usable)
        }
    }

    /** 予備の発信方法：ACTION_CALL（CALL_PHONE 権限が必要）。 */
    private fun callIntent(context: Context, uri: Uri, handle: PhoneAccountHandle?): PlaceResult = try {
        context.startActivity(
            Intent(Intent.ACTION_CALL, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .apply { if (handle != null) putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle) }
        )
        PlaceResult.Placed
    } catch (e: SecurityException) {
        ErrorLogger.report("発信", e)
        PlaceResult.NoPermission
    } catch (e: Exception) {
        ErrorLogger.report("発信", e)
        PlaceResult.Failed
    }

    /** 発信用の番号文字列（数字と先頭の + だけ）。 */
    fun dialString(number: String): String {
        val t = number.trim()
        val digits = t.filter { it.isDigit() }
        return if (t.startsWith("+")) "+$digits" else digits
    }
}
