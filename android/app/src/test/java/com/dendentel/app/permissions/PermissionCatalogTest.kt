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
        listOf("PROCESS_OUTGOING_CALLS", "BIND_INCALL_SERVICE", "BIND_SCREENING_SERVICE", "BIND_CALL_REDIRECTION_SERVICE", "WRITE_CALL_LOG", "INTERNET").forEach {
            assertFalse(it, "android.permission.$it" in PermissionCatalog.declared)
        }
    }

    @Test
    fun biometricIsOffByDefault() {
        assertFalse(Features().biometric)
    }
}
