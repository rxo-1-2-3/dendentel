package com.dendentel.audiorec

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.os.Build
import android.util.Log

/**
 * どのマイクで録るかを選ぶ（2026-12-25 ユーザー要望・D-063）。
 *
 * 周りの音を減らすのに**いちばん効くのは、口元に近いマイクを使うこと**。
 * ヘッドセットを挿しても端末が本体マイクのままになることがあるので、ここで選べるようにする。
 *
 * やり方は Android の版で分かれる。
 * - Android 12（API 31）以降：`setCommunicationDevice()` で経路を指定する。
 *   [事実] Android 13 以降は `startBluetoothSco()` からこちらへ移行するよう公式に案内されている
 *   （<https://developer.android.com/develop/connectivity/bluetooth/ble-audio/audio-manager>・確認日 2026-12-25）。
 * - Android 11 以下：入力機器の一覧から選び、`AudioRecord.setPreferredDevice()` で指定する。
 *   Bluetooth は SCO を開始しないと使えない。
 *
 * **端末の音声モード（`AudioManager.mode`）は触らない。** 通話中に書き換えると
 * 実際の通話の音に影響しうるため（安全側の既定）。そのぶん、端末によっては
 * 切り替えが効かないことがある（`[要検証]`）。
 */
object MicDevices {

    /** 画面に出す 1 件。[id] は `AudioDeviceInfo.getId()`。[AUTO_ID] は「端末にまかせる」。 */
    data class Choice(val id: Int, val name: String, val kind: Kind) {
        val bluetooth: Boolean get() = kind == Kind.BLUETOOTH || kind == Kind.BLE
    }

    enum class Kind { AUTO, BUILTIN, WIRED, BLUETOOTH, BLE, USB, OTHER }

    /** 「端末にまかせる」を表す id。 */
    const val AUTO_ID = -1

    private const val TAG = "MicDevices"

    /** 機器の種類から、画面に出す呼び名を決める（Android に依らないので単体テストできる）。 */
    fun label(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "本体のマイク"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "本体の受話口"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "本体のスピーカー"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "有線のヘッドセット"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "有線のヘッドホン"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth のヘッドセット"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth のスピーカー"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB のヘッドセット"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB の機器"
        AudioDeviceInfo.TYPE_HEARING_AID -> "補聴器"
        26 -> "Bluetooth LE のヘッドセット" // TYPE_BLE_HEADSET（API 31）
        27 -> "Bluetooth LE のスピーカー" // TYPE_BLE_SPEAKER（API 31）
        else -> "そのほかの機器"
    }

    /** 機器の種類をまとめる（同上・単体テストできる）。 */
    fun kindOf(type: Int): Kind = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        -> Kind.BUILTIN
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> Kind.WIRED
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> Kind.BLUETOOTH
        26, 27 -> Kind.BLE
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        -> Kind.USB
        else -> Kind.OTHER
    }

    /**
     * 口元に近いものほど前に来るよう並べる（同上・単体テストできる）。
     * 「端末にまかせる」は必ず先頭。
     */
    fun sorted(choices: List<Choice>): List<Choice> {
        val rank = mapOf(
            Kind.AUTO to 0, Kind.WIRED to 1, Kind.USB to 2,
            Kind.BLE to 3, Kind.BLUETOOTH to 4, Kind.BUILTIN to 5, Kind.OTHER to 6,
        )
        return choices.sortedWith(compareBy({ rank[it.kind] ?: 9 }, { it.name }))
    }

    /** 選べるマイクの一覧（先頭は必ず「端末にまかせる」）。 */
    fun list(context: Context): List<Choice> {
        val am = context.getSystemService(AudioManager::class.java)
        val auto = Choice(AUTO_ID, "端末にまかせる", Kind.AUTO)
        val found = runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                am.availableCommunicationDevices.map { Choice(it.id, name(it), kindOf(it.type)) }
            } else {
                am.getDevices(AudioManager.GET_DEVICES_INPUTS)
                    .filter { it.isSource }
                    .map { Choice(it.id, name(it), kindOf(it.type)) }
            }
        }.onFailure { Log.w(TAG, "マイクの一覧を取れません", it) }.getOrDefault(emptyList())
        // 同じ機器が二重に出ることがあるので、呼び名で 1 つにまとめる
        return listOf(auto) + sorted(found.distinctBy { it.name }.filter { it.id != AUTO_ID })
    }

    private fun name(d: AudioDeviceInfo): String {
        val product = runCatching { d.productName?.toString().orEmpty() }.getOrDefault("").trim()
        val base = label(d.type)
        return if (product.isBlank() || product == Build.MODEL) base else "$base（$product）"
    }

    /**
     * 選んだマイクに切り替える。[id] が [AUTO_ID] なら指定を外す。
     * 戻り値は「切り替えを端末が受け付けたか」。受け付けても実際に切り替わるまで少し時間が要る。
     */
    fun apply(context: Context, id: Int, record: AudioRecord?): Boolean {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        if (id == AUTO_ID) {
            clear(context, record)
            return true
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                val device = am.availableCommunicationDevices.firstOrNull { it.id == id } ?: return false
                am.setCommunicationDevice(device)
            } else {
                val device = am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == id }
                    ?: return false
                if (kindOf(device.type) == Kind.BLUETOOTH) startSco(am)
                record?.setPreferredDevice(device) ?: false
            }
        }.onFailure { Log.w(TAG, "マイクを切り替えられません", it) }.getOrDefault(false)
    }

    /** 指定を外して端末にまかせる（録音が終わったら必ず呼ぶ）。 */
    fun clear(context: Context, record: AudioRecord? = null) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice()
            } else {
                stopSco(am)
                record?.setPreferredDevice(null)
            }
        }.onFailure { Log.w(TAG, "マイクの指定を外せません", it) }
    }

    /** Android 11 以下で Bluetooth のマイクを使うには SCO を自分で開始する。 */
    @Suppress("DEPRECATION")
    private fun startSco(am: AudioManager) {
        if (!am.isBluetoothScoAvailableOffCall) return
        am.startBluetoothSco()
        am.isBluetoothScoOn = true
    }

    @Suppress("DEPRECATION")
    private fun stopSco(am: AudioManager) {
        if (!am.isBluetoothScoOn) return
        am.isBluetoothScoOn = false
        am.stopBluetoothSco()
    }

    /** いま実際に使われている機器の呼び名（分からなければ null）。 */
    fun current(context: Context): String? {
        if (Build.VERSION.SDK_INT < 31) return null
        val am = context.getSystemService(AudioManager::class.java) ?: return null
        return runCatching { am.communicationDevice?.let { name(it) } }.getOrNull()
    }
}
