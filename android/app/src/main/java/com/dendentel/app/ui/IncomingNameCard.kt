package com.dendentel.app.ui

import android.app.role.RoleManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import kotlinx.coroutines.launch

/** このアプリが「着信の判定アプリ」（ROLE_CALL_SCREENING）になっているか。Android 9 以下は常に false。 */
fun Context.holdsCallScreeningRole(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        runCatching { getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true }.getOrDefault(false)

/**
 * 着信時の名前表示（v0.7.0・2026-12-02 ユーザー要望）の設定カード。
 * 「着信の判定アプリ」をこのアプリにすると、着信のときアプリの中の連絡先の名前を小窓で出す（[com.dendentel.app.effects.IncomingCallScreening]）。
 * 参考：[RoleManager.createRequestRoleIntent](https://developer.android.com/reference/android/app/role/RoleManager#createRequestRoleIntent(java.lang.String))（確認日 2026-12-02）
 */
@Composable
fun IncomingNameCard(container: AppContainer, refreshKey: Int) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    var bump by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        bump++
        val held = context.holdsCallScreeningRole()
        info = if (held) "設定しました。着信のとき、アプリの中の連絡先なら名前を出します。" else "設定されませんでした（あとからでも設定できます）。"
        container.scope.launch { container.audit.log("ROLE_CALL_SCREENING", if (held) "着信の判定アプリに設定" else "未設定のまま") }
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("incoming_name_card")) {
        Column(Modifier.padding(12.dp)) {
            Text("着信のとき相手の名前を出す", style = MaterialTheme.typography.titleSmall)
            Text(
                "一括登録した連絡先（アプリの中に保存）から電話がかかってきたとき、電話の画面の上に名前・会社・番号・メール・前回の架電を小窓で出します。" +
                    "連絡先は端末の電話帳や Google には保存しません。着信はそのまま通し、拒否はしません。",
                style = MaterialTheme.typography.bodySmall,
            )
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                Text("この機能は Android 10 以上で使えます。", color = WarnColor, style = MaterialTheme.typography.labelSmall)
            } else {
            val held = remember(refreshKey, bump) { context.holdsCallScreeningRole() }
            val overlay = remember(refreshKey, bump) { android.provider.Settings.canDrawOverlays(context) }
            Text(
                "① 着信の判定アプリ：" + if (held) "このアプリに設定済み" else "未設定",
                color = if (held) SmsColor else WarnColor,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                "② 他のアプリの上に重ねて表示：" + if (overlay) "許可済み" else "未許可",
                color = if (overlay) SmsColor else WarnColor,
                style = MaterialTheme.typography.labelSmall,
            )
            if (!settings.features.callerOverlay) {
                Text("機能スイッチ「他のアプリの上に重ねて表示」がオフのため、小窓は出ません。", color = WarnColor, style = MaterialTheme.typography.labelSmall)
            }
            info?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            if (!held) {
                OutlinedButton(
                    onClick = {
                        val rm = context.getSystemService(RoleManager::class.java)
                        if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                            info = "この端末では「着信の判定アプリ」を設定できません。"
                        } else {
                            runCatching { launcher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)) }
                                .onFailure { info = "設定画面を開けませんでした。" }
                        }
                    },
                    modifier = Modifier.testTag("request_call_screening"),
                ) { Text("① 着信の判定アプリにする") }
            } else {
                Text(
                    "やめるとき：端末の設定 → アプリ → デフォルトのアプリ → 「発信者番号と迷惑電話」（機種により名前が違います）で変更します。",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (!overlay) TextButton(onClick = { context.openOverlaySettings() }, modifier = Modifier.testTag("incoming_overlay_permission")) { Text("② 重ねて表示を許可する（設定を開く）") }
            }
        }
    }
}
