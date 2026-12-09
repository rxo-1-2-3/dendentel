package com.dendentel.app.ui

import android.Manifest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dendentel.app.AppContainer
import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.contacts.CallerLookup
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Consent
import com.dendentel.app.telephony.CallGateway
import com.dendentel.app.telephony.DialInput
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * ダイヤル（番号入力）画面（2026-12-02 ユーザー要望 v0.7.5）。
 * - テンキーで番号を入れて発信する。0 の長押しで +、⌫ の長押しで全部消す。コピーした番号の貼り付けもできる。
 * - 電話帳（アプリの中の連絡先を含む）にある番号なら名前・会社を表示し、その人の記録として残す。
 * - 発信前に確認画面を出す。テストモードでは発信せず記録だけ。拒否の連絡先・緊急/特殊番号は直接発信しない
 *   （緊急通報などは標準の電話アプリのダイヤル画面を開き、利用者自身が発信する）。
 * - 発信後は、通話中の名前の小窓・履歴での結果とメモの入力など、電話帳からの発信と同じ流れ。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialPadScreen(container: AppContainer, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val settings by container.settings.state.collectAsState()
    val contactsState by container.contacts.state.collectAsState()
    val metas by remember { container.db.contactMeta().observeAll() }.collectAsState(initial = emptyList())
    var number by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    val request = rememberPermissionRequester()

    // 電話帳を一度も開いていないときも名前を出せるように読み込む
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (container.contacts.state.value is com.dendentel.app.contacts.ContactsStore.State.NotLoaded) container.contacts.refresh()
    }
    val allContacts = (contactsState as? com.dendentel.app.contacts.ContactsStore.State.Loaded)?.contacts.orEmpty()
    val match = remember(number, allContacts) { CallerLookup.find(allContacts, number) }
    val denied = match != null && metas.firstOrNull { it.contactId == match.id }?.consent == Consent.DENIED
    val check = remember(number) { AutomationPolicy.checkNumber(number) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("dialpad"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("ダイヤル", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose, modifier = Modifier.testTag("dial_close")) { Text("閉じる") }
                }
                ModeBanner(settings.testMode)
                Spacer(Modifier.weight(1f))
                Text(
                    DialInput.pretty(number).ifEmpty { " " },
                    fontSize = 34.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().testTag("dial_number"),
                    maxLines = 1,
                )
                Text(
                    when {
                        match != null -> match.displayName + if (match.company.isNotBlank()) "（${match.company}）" else ""
                        number.isNotEmpty() -> "電話帳にない番号"
                        else -> " "
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (match != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("dial_match"),
                )
                // 番号の種別と番号帯の指定事業者（F23 第 1 段階・D-032）。端末の中だけで判定し、外部へは送らない。
                if (number.length >= 6) {
                    Text(
                        com.dendentel.app.screening.NumberScreener
                            .screen(number, com.dendentel.app.screening.NumberBands.current()).summary(withArea = true),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("dial_screening"),
                    )
                }
                if (denied) Text("この連絡先は拒否・連絡停止に設定されています", color = WarnColor, style = MaterialTheme.typography.bodySmall)
                info?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
                TextButton(onClick = {
                    clipboard.getText()?.text?.let { number = DialInput.clean(it); info = null }
                }, modifier = Modifier.testTag("dial_paste")) { Text("コピーした番号を貼り付け") }
                Spacer(Modifier.height(8.dp))
                val rows = listOf(
                    listOf('1' to "", '2' to "ABC", '3' to "DEF"),
                    listOf('4' to "GHI", '5' to "JKL", '6' to "MNO"),
                    listOf('7' to "PQRS", '8' to "TUV", '9' to "WXYZ"),
                    listOf('*' to "", '0' to "+", '#' to ""),
                )
                Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            row.forEach { (k, sub) ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f).aspectRatio(1.35f)
                                        .combinedClickable(
                                            onClick = { number = DialInput.press(number, k); info = null },
                                            onLongClick = { if (k == '0') { number = DialInput.press(number, '+'); info = null } },
                                        )
                                        .testTag("dial_key_$k"),
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Text(k.toString(), fontSize = 28.sp)
                                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f))
                    Button(
                        onClick = { info = null; confirm = true },
                        enabled = number.isNotEmpty() && number != "+",
                        colors = ButtonDefaults.buttonColors(containerColor = SmsColor),
                        modifier = Modifier.weight(1.4f).height(64.dp).testTag("dial_call"),
                    ) { Text("📞 発信", fontSize = 20.sp) }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.combinedClickable(
                                enabled = number.isNotEmpty(),
                                onClick = { number = DialInput.backspace(number) },
                                onLongClick = { number = "" },
                            ).testTag("dial_backspace"),
                        ) { Text("⌫", fontSize = 28.sp, modifier = Modifier.padding(12.dp)) }
                    }
                }
                Text("⌫ 長押しで全部消す・0 長押しで +", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.weight(1f))
            }
        }

        if (confirm) {
            val name = match?.displayName ?: "（電話帳にない番号）"
            when {
                denied -> ConfirmDialog("発信できません", "この連絡先は拒否・連絡停止に設定されています。", "閉じる", { confirm = false }, { confirm = false })
                check != AutomationPolicy.NumberCheck.OK -> ConfirmDialog(
                    "このアプリからは直接発信しません",
                    "${AutomationPolicy.reasonLabel(check)}。標準の電話アプリのダイヤル画面に番号を入れて開くので、必要な場合はそこからご自身で発信してください。",
                    "電話アプリで開く",
                    onConfirm = {
                        confirm = false
                        if (!CallGateway.openDialer(context, number)) info = "電話アプリを開けませんでした。"
                    },
                    onDismiss = { confirm = false },
                )
                settings.testMode -> ConfirmDialog(
                    "テストモード（発信しません）",
                    "相手：$name\n番号：${DialInput.pretty(number)}\n\nテストとして記録します。",
                    "テスト記録",
                    onConfirm = {
                        confirm = false
                        scope.launch {
                            container.db.calls().insert(
                                CallEvent(
                                    callId = UUID.randomUUID().toString(), startedAt = System.currentTimeMillis(),
                                    contactId = match?.id, contactName = match?.displayName ?: "（ダイヤル入力）", number = number,
                                    device = android.os.Build.MODEL ?: "", method = CallMethod.TEST,
                                )
                            )
                        }
                        info = "テストとして記録しました（履歴で結果を入力できます）"
                    },
                    onDismiss = { confirm = false },
                )
                else -> {
                    val line = remember(settings.lineId) { container.lines.find(settings.lineId) }
                    ConfirmDialog(
                        "実際に発信します",
                        "相手：$name\n番号：${DialInput.pretty(number)}\n回線：${line?.label ?: "端末の既定"}\n\nよろしいですか？",
                        "発信する",
                        onConfirm = {
                            confirm = false
                            if (!CallGateway.hasCallPermission(context)) {
                                request(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE))
                                info = "電話をかける権限を許可してから、もう一度押してください。"
                                return@ConfirmDialog
                            }
                            val r = CallGateway.placeCall(context, number, line?.handle)
                            if (r == CallGateway.PlaceResult.Placed) {
                                container.callerOverlay.showForManualCall(
                                    com.dendentel.app.effects.CallerOverlay.Info(
                                        match?.displayName ?: "電話帳にない番号", match?.company.orEmpty(), DialInput.pretty(number), match?.emails?.firstOrNull().orEmpty(),
                                    )
                                )
                            }
                            scope.launch {
                                container.audit.log("MANUAL_CALL_APPROVED", "ダイヤル画面から直接発信")
                                container.db.calls().insert(
                                    CallEvent(
                                        callId = UUID.randomUUID().toString(), startedAt = System.currentTimeMillis(),
                                        contactId = match?.id, contactName = match?.displayName ?: "（ダイヤル入力）", number = number,
                                        lineLabel = line?.label ?: "既定", device = android.os.Build.MODEL ?: "", method = CallMethod.CALL,
                                        result = if (r == CallGateway.PlaceResult.Placed) CallResult.PENDING else CallResult.FAILED,
                                    )
                                )
                            }
                            info = if (r == CallGateway.PlaceResult.Placed) "発信しました。通話後に「履歴」で結果とメモを入力できます。" else "発信できませんでした。"
                        },
                        onDismiss = { confirm = false },
                    )
                }
            }
        }
    }
}
