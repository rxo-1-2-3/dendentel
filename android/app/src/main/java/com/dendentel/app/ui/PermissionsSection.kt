package com.dendentel.app.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.permissions.PermissionCatalog
import com.dendentel.app.permissions.PermissionCatalog.Kind
import com.dendentel.app.security.BiometricGate
import kotlinx.coroutines.launch

/**
 * 「権限と機能」：必須の権限、スイッチでオフにできる機能（とその権限）、使わない権限（理由）を表示する。
 * スイッチをオフにすると、その機能を止めて権限を使わなくなる。Android の許可そのものは、
 * Android 13 以降は「アプリを閉じたときに取り消す」要求（revokeSelfPermissionOnKill）、それ以前は端末の設定画面で取り消す。
 * インストール時に自動で付く権限（振動・スリープ抑制・生体認証）は、Android の仕組み上アプリからは取り消せないため、スイッチで使用を止める。
 * 参考：[Context.revokeSelfPermissionOnKill](https://developer.android.com/reference/android/content/Context#revokeSelfPermissionOnKill(java.lang.String))（確認日 2026-11-30）
 */
@Composable
fun PermissionsSection(container: AppContainer, refreshKey: Int, refresh: () -> Unit, request: (Array<String>) -> Unit) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    var info by remember { mutableStateOf<String?>(null) }
    var showUnused by remember { mutableStateOf(false) }
    val sdk = Build.VERSION.SDK_INT

    SectionTitle("権限と機能")
    Text(
        "「必須」はアプリの中心機能に使う権限です。そのほかは機能ごとにスイッチでオフにでき、オフの機能はその権限を使いません。",
        style = MaterialTheme.typography.bodySmall,
    )
    info?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }

    key(refreshKey, settings.features) {
        PermissionCatalog.entries.filter { it.kind != Kind.NOT_USED }.forEach { e ->
            val applicable = sdk >= e.minSdk
            val granted = if (e.special) (!applicable || context.specialGranted(e.permission)) else !e.runtime || !applicable || context.hasPermission(e.permission)
            val on = PermissionCatalog.enabled(settings.features, e.featureKey)
            Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.label, style = MaterialTheme.typography.bodyMedium)
                            Text(e.permission.removePrefix("android.permission."), style = MaterialTheme.typography.labelSmall)
                        }
                        if (e.kind == Kind.REQUIRED) {
                            Badge("必須", SmsColor)
                        } else {
                            Switch(
                                checked = on,
                                onCheckedChange = { v ->
                                    val key = e.featureKey!!
                                    if (v && key == "biometric") {
                                        BiometricGate.availability(context)?.let { info = "指紋・顔認証は使えません：$it"; return@Switch }
                                    }
                                    container.settings.updateFeatures { PermissionCatalog.set(it, key, v) }
                                    container.scope.launch { container.audit.log("FEATURE_SWITCH", "${e.label}：${if (v) "オン" else "オフ"}") }
                                    if (v && e.special && applicable && !granted) context.openSpecialSettings(e.permission)
                                    else if (v && e.runtime && applicable && !context.hasPermission(e.permission)) request(arrayOf(e.permission))
                                    info = null
                                },
                                modifier = Modifier.testTag("feature_${e.featureKey}"),
                            )
                        }
                    }
                    Text(e.note, style = MaterialTheme.typography.bodySmall)
                    when {
                        e.special && !applicable -> Text("この Android では許可は不要です。", style = MaterialTheme.typography.labelSmall)
                        e.special -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (granted) "端末の設定：許可済み" else "端末の設定：未許可",
                                color = if (granted) SmsColor else WarnColor,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { context.openSpecialSettings(e.permission) }, modifier = Modifier.testTag(if (e.featureKey == "callerOverlay") "open_overlay_settings" else "open_special_${e.featureKey}")) {
                                Text(if (granted) "設定を開く" else "許可する（設定を開く）")
                            }
                        }
                        !applicable -> Text("この Android では許可は不要です。", style = MaterialTheme.typography.labelSmall)
                        !e.runtime -> Text("インストール時に自動で付く権限です（アプリからは取り消せないため、スイッチで使用を止めます）。", style = MaterialTheme.typography.labelSmall)
                        granted -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Android の許可：許可済み", color = SmsColor, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            if (e.kind == Kind.OPTIONAL && !on) {
                                TextButton(onClick = {
                                    if (sdk >= 33) {
                                        context.revokeSelfPermissionOnKill(e.permission)
                                        info = "「${e.label}」の許可は、アプリを完全に終了したときに取り消されます（最近使ったアプリから閉じてください）。"
                                    } else {
                                        context.openAppDetails()
                                    }
                                }) { Text("許可も取り消す") }
                            }
                        }
                        else -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Android の許可：未許可", color = WarnColor, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            if (on) TextButton(onClick = { request(arrayOf(e.permission)) }) { Text("許可する") }
                        }
                    }
                }
            }
        }
    }
    IncomingNameCard(container, refreshKey)
    OutlinedButton(onClick = { context.openAppDetails() }) { Text("アプリ情報を開く（権限の許可・変更・取り消し）") }
    key(refreshKey) {
        if (sdk >= 33 && RESTRICTED_PERMISSIONS.any { !context.hasPermission(it) }) {
            Text(restrictedSettingsSteps(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        }
    }
    TextButton(onClick = { showUnused = !showUnused }, modifier = Modifier.testTag("show_unused_permissions")) {
        Text(if (showUnused) "使わない権限を閉じる" else "使わない権限と理由を見る（${PermissionCatalog.entries.count { it.kind == Kind.NOT_USED }} 件）")
    }
    if (showUnused) {
        PermissionCatalog.entries.filter { it.kind == Kind.NOT_USED }.forEach { e ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("${e.label}（${e.permission.removePrefix("android.permission.")}）", style = MaterialTheme.typography.bodyMedium)
                Text(e.note, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
        }
        Text("Android の「役割」（権限ではない）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        PermissionCatalog.roles.forEach { (name, why) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(name, style = MaterialTheme.typography.bodyMedium)
                Text(why, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Text("権限を取り消すと、その機能は停止します。標準の電話アプリ・SMS アプリへの置き換えは未対応（未確定 Q-043）。", style = MaterialTheme.typography.bodySmall)
}

/** 特別な許可（端末の設定画面でオンにするもの）が許可済みか。 */
fun android.content.Context.specialGranted(permission: String): Boolean = when (permission) {
    android.Manifest.permission.SYSTEM_ALERT_WINDOW -> android.provider.Settings.canDrawOverlays(this)
    "android.permission.SCHEDULE_EXACT_ALARM" ->
        Build.VERSION.SDK_INT < 31 || getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
    else -> false
}

/** 特別な許可の設定画面を開く。 */
fun android.content.Context.openSpecialSettings(permission: String) = when (permission) {
    "android.permission.SCHEDULE_EXACT_ALARM" -> com.dendentel.app.messaging.SmsScheduler.openExactAlarmSettings(this)
    else -> openOverlaySettings()
}
