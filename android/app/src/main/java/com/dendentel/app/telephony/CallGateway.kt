package com.dendentel.app.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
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
        false
    }

    sealed interface PlaceResult {
        data object Placed : PlaceResult
        data object NoPermission : PlaceResult   // PERM_001
        data object Failed : PlaceResult         // CALL_004
    }

    @SuppressLint("MissingPermission")
    fun placeCall(context: Context, number: String, handle: PhoneAccountHandle?): PlaceResult {
        if (!hasCallPermission(context)) return PlaceResult.NoPermission
        return try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val extras = Bundle()
            if (handle != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
            telecom.placeCall(Uri.fromParts("tel", number, null), extras)
            PlaceResult.Placed
        } catch (e: SecurityException) {
            PlaceResult.NoPermission
        } catch (e: Exception) {
            PlaceResult.Failed
        }
    }
}
