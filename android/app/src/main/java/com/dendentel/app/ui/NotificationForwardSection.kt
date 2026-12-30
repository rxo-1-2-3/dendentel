package com.dendentel.app.ui

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.forward.NotificationAccess
import com.dendentel.app.forward.WatchedApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 他アプリの通知の転送（2026-12-31 ユーザー要望 D-076・第 3 段階）。
 *
 * 1 件目が流れるまでに**4 つ**要る：通知アクセスの許可・転送の大元のスイッチ・
 * 通知の転送のスイッチ・見張るアプリの選択。どれか欠けていれば何も転送しない。
 */
@Composable
fun NotificationForwardSection() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(NotificationAccess.granted(context)) }
    var on by remember { mutableStateOf(NotificationAccess.watchEnabled(context)) }
    var watched by remember { mutableStateOf(WatchedApps.get(context)) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var filter by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(false) }

    // 設定画面から戻ってきたときに、許可の状態を取り直す
    LaunchedEffect(lifecycleOwner) {
        granted = NotificationAccess.granted(context)
    }

    LaunchedEffect(open) {
        if (open && apps.isEmpty()) {
            apps = withContext(Dispatchers.IO) { installedApps(context) }
        }
    }

    SectionTitle("他アプリの通知の転送")
    Text(
        "選んだアプリの通知を、SMS と同じルールで転送します。通知の「題名」と「本文」をつないだものが本文になります。",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "通知アクセスを許すと、この端末に出る**すべてのアプリ**の通知が読めるようになります。" +
            "銀行・メッセージ・健康など、あらゆる中身が通ります。だからこのアプリは、見張るアプリを選んでもらう形にしています。" +
            "選んでいないアプリの通知は転送しません。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("notif_warning"),
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "通知を消すことと、通知の中のボタンを押すことはしません。読むだけです。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // ---- 許可 ----
    Spacer(Modifier.height(12.dp))
    Text(
        if (granted) "通知アクセス：許可されています" else "通知アクセス：許可されていません",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("notif_granted"),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { NotificationAccess.openSettings(context) },
            modifier = Modifier.testTag("notif_open_settings"),
        ) { Text(if (granted) "設定を開く" else "通知アクセスを許可する") }
        TextButton(onClick = { granted = NotificationAccess.granted(context) }) { Text("状態を見直す") }
    }
    if (!granted) {
        Text(
            "設定画面で「すごい電話帳（通知の転送）」を入にしてから、ここへ戻って「状態を見直す」を押してください。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // ---- 入/切 ----
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = on,
            enabled = granted,
            onCheckedChange = { v -> NotificationAccess.setWatchEnabled(context, v); on = v },
            modifier = Modifier.testTag("notif_switch"),
        )
        Text(if (on) "  通知も転送する" else "  通知は転送しない", style = MaterialTheme.typography.bodyMedium)
    }

    // ---- 見張るアプリ ----
    Spacer(Modifier.height(12.dp))
    Text("見張るアプリ（${watched.size} 個）", style = MaterialTheme.typography.titleSmall)
    if (watched.isEmpty()) {
        Text(
            "1 つも選んでいないので、通知は転送されません。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        apps.filter { it.first in watched }.forEach { (_, label) ->
            Text("・$label", style = MaterialTheme.typography.bodySmall)
        }
    }
    TextButton(onClick = { open = !open }, modifier = Modifier.testTag("notif_pick_toggle")) {
        Text(if (open) "アプリの一覧を閉じる" else "アプリを選ぶ")
    }

    if (open) {
        if (apps.isEmpty()) {
            Text("読み込んでいます…", style = MaterialTheme.typography.bodySmall)
        } else {
            OutlinedTextField(
                value = filter, onValueChange = { filter = it },
                label = { Text("名前で絞る") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("notif_filter"),
            )
            Spacer(Modifier.height(8.dp))
            val shown = apps.filter { filter.isBlank() || it.second.contains(filter, ignoreCase = true) }.take(60)
            shown.forEach { (pkg, label) ->
                Card(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = pkg in watched,
                            onCheckedChange = { v ->
                                WatchedApps.toggle(context, pkg, v)
                                watched = WatchedApps.get(context)
                            },
                            modifier = Modifier.testTag("notif_app_$pkg"),
                        )
                        Column {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (apps.size > shown.size) {
                Text(
                    "ほかにもあります。名前で絞ってください。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    Text(
        "通知向けのルールは、ルールの「何を転送するか」で「他アプリの通知」を選んでください。" +
            "ルールの「送信元」にはアプリの名前が入ります。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 入っているアプリ（画面に出るものだけ）。名前の順。 */
private fun installedApps(context: android.content.Context): List<Pair<String, String>> = runCatching {
    val pm = context.packageManager
    pm.getInstalledApplications(0)
        .filter { it.packageName != context.packageName }
        // 画面から開けるアプリだけ。裏方のパッケージまで並べても選びようがないため
        .filter { pm.getLaunchIntentForPackage(it.packageName) != null || it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
        .map { it.packageName to runCatching { pm.getApplicationLabel(it).toString() }.getOrDefault(it.packageName) }
        .distinctBy { it.first }
        .sortedBy { it.second }
}.getOrDefault(emptyList())
