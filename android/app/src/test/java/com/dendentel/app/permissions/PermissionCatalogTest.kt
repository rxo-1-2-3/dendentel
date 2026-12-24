package com.dendentel.app.permissions

import com.dendentel.app.settings.Features
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PermissionCatalogTest {

    /** マニフェストの宣言と一覧（必須＋スイッチ）が一致する：使わない権限を宣言していない。 */
    @Test
    fun manifestMatchesCatalog() {
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()
        val declared = Regex("uses-permission android:name=\"([^\"]+)\"").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals(PermissionCatalog.declared, declared)
    }

    @Test
    fun theRecorderPermissionsAreTiedToOneSwitch() {
        // 録音まわりの 4 つは、どれも「録音とノイズ抑制」の切り替え 1 つに紐づく（D-062）
        listOf("RECORD_AUDIO", "MODIFY_AUDIO_SETTINGS", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_MICROPHONE").forEach { name ->
            val e = PermissionCatalog.entries.single { it.permission == "android.permission.$name" }
            assertEquals(name, PermissionCatalog.Kind.OPTIONAL, e.kind)
            assertEquals(name, "voiceRecorder", e.featureKey)
            assertTrue(name, "android.permission.$name" in PermissionCatalog.declared)
        }
        // 利用者の許可が要るのはマイクだけ
        assertTrue(PermissionCatalog.entries.single { it.permission == "android.permission.RECORD_AUDIO" }.runtime)
    }

    @Test
    fun everyOptionalHasWorkingSwitch() {
        val optional = PermissionCatalog.entries.filter { it.kind == PermissionCatalog.Kind.OPTIONAL }
        assertTrue(optional.isNotEmpty())
        optional.forEach { e ->
            val key = e.featureKey!!
            val off = PermissionCatalog.set(Features(), key, false)
            assertFalse(key, PermissionCatalog.enabled(off, key))
            assertTrue(key, PermissionCatalog.enabled(PermissionCatalog.set(off, key, true), key))
        }
    }

    @Test
    fun requiredAndUnusedHaveNoSwitch() {
        PermissionCatalog.entries.filter { it.kind != PermissionCatalog.Kind.OPTIONAL }.forEach { assertEquals(null, it.featureKey) }
        // 非推奨・システム保護の権限は宣言しない
        listOf("PROCESS_OUTGOING_CALLS", "BIND_INCALL_SERVICE", "BIND_SCREENING_SERVICE", "BIND_CALL_REDIRECTION_SERVICE", "WRITE_CALL_LOG", "ACCESS_NETWORK_STATE").forEach {
            assertFalse(it, "android.permission.$it" in PermissionCatalog.declared)
        }
    }

    @Test
    fun biometricIsOffByDefault() {
        assertFalse(Features().biometric)
    }

    /** 通信はスプレッドシートへの反映（D-025）だけで、初期はオフ。 */
    @Test
    fun internetIsOptionalAndOffByDefault() {
        val e = PermissionCatalog.entries.single { it.permission == "android.permission.INTERNET" }
        assertEquals(PermissionCatalog.Kind.OPTIONAL, e.kind)
        assertEquals("sheetSync", e.featureKey)
        assertFalse(Features().sheetSync)
    }

    @Test
    fun noDuplicatesAndPrivilegedNotDeclared() {
        val names = PermissionCatalog.entries.map { it.permission }
        assertEquals(names.size, names.toSet().size)
        listOf("MODIFY_PHONE_STATE", "READ_PRIVILEGED_PHONE_STATE", "CAPTURE_AUDIO_OUTPUT", "WRITE_EMBEDDED_SUBSCRIPTIONS", "MANAGE_EXTERNAL_STORAGE", "USE_SIP", "USE_FINGERPRINT").forEach {
            assertFalse(it, "android.permission.$it" in PermissionCatalog.declared)
        }
        assertEquals(4, PermissionCatalog.roles.size)
    }

    @Test
    fun overlayIsSpecialOptionalWithSwitch() {
        val e = PermissionCatalog.entries.single { it.permission == "android.permission.SYSTEM_ALERT_WINDOW" }
        assertTrue(e.special)
        assertEquals(PermissionCatalog.Kind.OPTIONAL, e.kind)
        assertEquals("callerOverlay", e.featureKey)
        assertTrue(Features().callerOverlay)
    }

    /** 送信予約（D-027）：正確な時刻の許可は特別な許可で、スイッチ付き。常駐・再起動検知の権限は使わない。 */
    @Test
    fun exactAlarmIsSpecialOptional() {
        val e = PermissionCatalog.entries.single { it.permission == "android.permission.SCHEDULE_EXACT_ALARM" }
        assertTrue(e.special)
        assertEquals(PermissionCatalog.Kind.OPTIONAL, e.kind)
        assertEquals("scheduledSms", e.featureKey)
        assertEquals(31, e.minSdk)
        // FOREGROUND_SERVICE は 2026-12-23 から**録音のため**に宣言する（D-062）。
        // 通話用の常駐は引き続き採らない（C-5）ので、通話向けの種類は宣言しないまま。
        listOf("RECEIVE_BOOT_COMPLETED", "USE_EXACT_ALARM", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "FOREGROUND_SERVICE_PHONE_CALL").forEach {
            assertFalse(it, "android.permission.$it" in PermissionCatalog.declared)
        }
    }
}
