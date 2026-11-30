package com.dendentel.app.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 通話状態の監視（POC-004）。READ_PHONE_STATE が必要。
 *
 * [事実] OFFHOOK は「回線がつながった/発信中」であり、相手が人間として応答したことを意味しない（C-4）。
 * そのため結果（応答/不在など）は人が入力する方式にしている。
 */
class CallStateMonitor(private val context: Context) {

    enum class State { IDLE, RINGING, OFFHOOK, UNAVAILABLE }

    private val _state = MutableStateFlow(State.UNAVAILABLE)
    val state: StateFlow<State> = _state.asStateFlow()

    private var callback: Any? = null

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    private fun map(s: Int) = when (s) {
        TelephonyManager.CALL_STATE_RINGING -> State.RINGING
        TelephonyManager.CALL_STATE_OFFHOOK -> State.OFFHOOK
        else -> State.IDLE
    }

    /** 監視を開始する。権限がなければ false（UNAVAILABLE のまま）。 */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun start(): Boolean {
        if (callback != null) return true
        if (!hasPermission()) return false
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        _state.value = map(state)
                    }
                }
                tm.registerTelephonyCallback(context.mainExecutor, cb)
                callback = cb
            } else {
                val listener = object : PhoneStateListener() {
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        _state.value = map(state)
                    }
                }
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                callback = listener
            }
            if (_state.value == State.UNAVAILABLE) _state.value = State.IDLE
            true
        } catch (e: SecurityException) {
            false
        }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return
        when (val cb = callback) {
            is TelephonyCallback -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tm.unregisterTelephonyCallback(cb)
            is PhoneStateListener -> tm.listen(cb, PhoneStateListener.LISTEN_NONE)
        }
        callback = null
        _state.value = State.UNAVAILABLE
    }
}
