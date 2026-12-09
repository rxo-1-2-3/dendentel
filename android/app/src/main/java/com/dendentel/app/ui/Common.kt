package com.dendentel.app.ui

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/** いまダーク表示かどうか（設定「画面の色」と端末の設定から決まる）。 */
val LocalDarkTheme = androidx.compose.runtime.staticCompositionLocalOf { false }

/** アプリ全体の配色。設定の「画面の色」（端末に合わせる／ライト／ダーク・v0.7.3）に従う。 */
@Composable
fun DendentelTheme(mode: com.dendentel.app.settings.ThemeMode = com.dendentel.app.settings.ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = mode.isDark(isSystemInDarkTheme())
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    androidx.compose.runtime.CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

fun Context.hasPermission(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** 実行時権限の要求。戻り値の関数に権限名を渡すと要求ダイアログが出る。結果後に onResult が呼ばれる。 */
@Composable
fun rememberPermissionRequester(onResult: (Map<String, Boolean>) -> Unit = {}): (Array<String>) -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    var blocked by remember { mutableStateOf<List<String>>(emptyList()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // 拒否されたうえに再度の確認も出せない＝「今後表示しない」または Android の制限付き設定。端末の設定へ案内する。
        val activity = context.findActivity()
        blocked = result.filter { (p, granted) ->
            !granted && (activity == null || !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, p))
        }.keys.toList()
        onResult(result)
    }
    if (blocked.isNotEmpty()) PermissionHelpDialog(blocked) { blocked = emptyList() }
    return { perms -> launcher.launch(perms) }
}

private fun Context.findActivity(): android.app.Activity? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

/** Android 13 以降、ストア以外から入れたアプリでは SMS・通話履歴の権限が「制限付き設定」になり、そのままでは許可できない。 */
val RESTRICTED_PERMISSIONS = setOf(
    android.Manifest.permission.SEND_SMS,
    android.Manifest.permission.READ_CALL_LOG,
)

fun restrictedSettingsSteps(): String =
    "【SMS・通話履歴が許可できない（灰色で押せない）とき】\n" +
        "Android 13 以降では、Play ストア以外から入れたアプリの SMS・通話履歴の権限は「制限付き設定」になっています。次の手順で許可できます。\n" +
        "1. 下の「アプリ情報を開く」を押す\n" +
        "2. 「権限」→「SMS」（または「通話履歴」）を押す。「制限付き設定」の案内が出たら「OK」\n" +
        "3. アプリ情報の画面に戻り、右上の「︙」→「制限付き設定を許可」を押す（画面ロックの確認が出ます）\n" +
        "4. もう一度「権限」→「SMS」→「許可」を選ぶ\n" +
        "※ メニューの名前や場所は機種によって少し違います。"

/**
 * 「新しい連絡先の既定の保存先」を選ぶ画面を開く（Android 13 以降。端末の連絡帳アプリが対応している場合）。開けなければ端末の設定を開く。
 * 参考：[ContactsContract.Settings.ACTION_SET_DEFAULT_ACCOUNT](https://developer.android.com/reference/android/provider/ContactsContract.Settings#ACTION_SET_DEFAULT_ACCOUNT)（確認日 2026-11-30）
 */
fun Context.openDefaultContactsAccountSettings() {
    val intents = buildList {
        if (android.os.Build.VERSION.SDK_INT >= 33) add(android.content.Intent(android.provider.ContactsContract.Settings.ACTION_SET_DEFAULT_ACCOUNT))
        add(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
    }
    for (i in intents) {
        try {
            startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: android.content.ActivityNotFoundException) {
            // 次の候補へ
        }
    }
}

fun Context.openAppDetails() {
    startActivity(
        android.content.Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package", packageName, null),
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
fun PermissionHelpDialog(permissions: List<String>, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val restricted = android.os.Build.VERSION.SDK_INT >= 33 && permissions.any { it in RESTRICTED_PERMISSIONS }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("端末の設定で許可してください") },
        text = {
            Text(
                "この画面からは許可できませんでした（以前「許可しない」を選んだか、Android の制限がかかっています）。\n\n" +
                    if (restricted) restrictedSettingsSteps()
                    else "「アプリ情報を開く」→「権限」から許可してください。",
            )
        },
        confirmButton = { TextButton(onClick = { onDismiss(); context.openAppDetails() }) { Text("アプリ情報を開く") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
}

/** 端末の設定から戻ってきたとき（画面の再開時）に呼ぶ。権限の表示を更新するため。 */
@Composable
fun OnResume(action: () -> Unit) {
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        action()
        onPauseOrDispose { }
    }
}

/** 権限の状態が変わったときに画面を更新するためのカウンター。 */
@Composable
fun rememberRefreshKey(): Pair<Int, () -> Unit> {
    var key by remember { mutableIntStateOf(0) }
    return key to { key++ }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = if (LocalDarkTheme.current) Color(0xFF1B1B1B) else Color.White,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier
            .background(color, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

// 文字・バッジの色。ダーク表示では暗い背景でも読める明るい色にする（v0.7.3）
val TestColor: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = if (LocalDarkTheme.current) Color(0xFFB0B0B0) else Color(0xFF6D6D6D)
val SmsColor: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = if (LocalDarkTheme.current) Color(0xFF81C784) else Color(0xFF1E7D32)
val CallColor: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = if (LocalDarkTheme.current) Color(0xFF90CAF9) else Color(0xFF1565C0)
val WarnColor: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = if (LocalDarkTheme.current) Color(0xFFEF9A9A) else Color(0xFFC62828)
val UnknownColor: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = if (LocalDarkTheme.current) Color(0xFFFFD54F) else Color(0xFF8D6E00)

@Composable
fun ModeBanner(testMode: Boolean) {
    val (text, color) = if (testMode) {
        "テストモード：実際の発信・SMS 送信はしません" to MaterialTheme.colorScheme.tertiaryContainer
    } else {
        "実発信モード：確認後に実際に発信・送信します" to MaterialTheme.colorScheme.errorContainer
    }
    Text(
        text,
        modifier = Modifier.fillMaxWidth().background(color).padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun InfoCard(title: String, body: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

@Composable
fun LabeledRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun rememberMessage(): Pair<String?, (String?) -> Unit> {
    var msg by remember { mutableStateOf<String?>(null) }
    return msg to { m: String? -> msg = m }
}

/**
 * 選択肢をボタン 1 つにまとめたドロップダウン（グループが 50 個などに増えても画面を占領しない・2026-12-02 実機報告）。
 * 開いた一覧は長ければその中でスクロールする。各項目の testTag は「${itemTagPrefix}${項目名}」。
 * closeOnPick = false にすると、複数選ぶ（所属の付け外し）ときに一覧を開いたままにする。
 */
@Composable
fun <T> PickerDropdown(
    label: String,
    items: List<Pair<T, String>>,
    isChecked: (T) -> Boolean,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemTagPrefix: String = "pick_",
    closeOnPick: Boolean = true,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    // 項目が多い（一括登録の 100 件ずつのグループ 50 個など）ときは、全部をスクロールで選べる一覧の画面にする（2026-12-02 実機報告）
    if (items.size > LIST_DIALOG_THRESHOLD) {
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = modifier) {
            Text("$label ▼", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (open) {
            AlertDialog(
                onDismissRequest = { open = false },
                title = { Text("選んでください（${items.size} 件）") },
                text = {
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 480.dp).testTag("picker_list")) {
                        items(items.size) { i ->
                            val (value, text) = items[i]
                            Text(
                                (if (isChecked(value)) "✓ " else "　 ") + text,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPick(value)
                                        if (closeOnPick) open = false
                                    }
                                    .padding(vertical = 12.dp)
                                    .testTag(itemTagPrefix + text),
                            )
                            androidx.compose.material3.HorizontalDivider()
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { open = false }) { Text("閉じる") } },
            )
        }
        return
    }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, enabled = enabled) {
            Text("$label ▼", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 440.dp)) {
            items.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text((if (isChecked(value)) "✓ " else "　 ") + text) },
                    onClick = {
                        onPick(value)
                        if (closeOnPick) open = false
                    },
                    modifier = Modifier.testTag(itemTagPrefix + text),
                )
            }
        }
    }
}

/** 「他のアプリの上に重ねて表示」の設定画面を開く（通話中の名前の小窓・D-018）。 */
fun Context.openOverlaySettings() {
    try {
        startActivity(
            android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: android.content.ActivityNotFoundException) {
        openAppDetails()
    }
}

/** これより多い選択肢は、ドロップダウンではなく一覧の画面で選ぶ。 */
private const val LIST_DIALOG_THRESHOLD = 12
