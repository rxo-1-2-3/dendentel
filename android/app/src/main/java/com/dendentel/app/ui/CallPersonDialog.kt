package com.dendentel.app.ui

import android.Manifest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.contacts.AppContacts
import com.dendentel.app.contacts.CallerLookup
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Consent
import com.dendentel.app.effects.CallerOverlay
import com.dendentel.app.telephony.CallGateway
import com.dendentel.app.telephony.DialInput
import com.dendentel.app.telephony.ManualCallCheck
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * 履歴で人の名前をタップしたときに出す画面（2026-12-09 ユーザー要望 D-039）。
 *
 * 相手の名前・番号・回線を見せ、「この人に電話をかける」を押したときだけ発信する。
 * 名前のタップ 1 回では発信しない（この画面が誤発信を防ぐ確認になる）。
 * テストモード・拒否の連絡先・緊急/特殊番号・自動発信の実行中の扱いは、電話帳・ダイヤル画面からの発信と同じ（[ManualCallCheck]）。
 * 発信したら履歴に「直接発信」として残り、通話中の名前の小窓・結果とメモの入力もこれまでどおり使える。
 *
 * [actions] には「架電履歴を見る」など、これまで名前のタップで開いていた画面への入口を並べる。
 */
@Composable
fun CallPersonDialog(
    container: AppContainer,
    name: String,
    number: String,
    contactId: Long?,
    /** 監査ログに残す発信の入口（例「履歴から直接発信」）。 */
    via: String,
    onDismiss: () -> Unit,
    onInfo: (String) -> Unit,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    val session by container.autoDial.session.collectAsState()
    val contactsState by container.contacts.state.collectAsState()
    // 電話帳を一度も開いていないときも名前・会社・連絡許可を出せるように読み込む
    LaunchedEffect(Unit) {
        if (container.contacts.state.value is ContactsStore.State.NotLoaded) container.contacts.refresh()
    }
    val all = (contactsState as? ContactsStore.State.Loaded)?.contacts.orEmpty()
    // 記録の連絡先。記録に連絡先がない（ダイヤル入力など）ときは番号で電話帳を探す
    val contact = remember(contactId, number, all) { container.contacts.find(contactId) ?: CallerLookup.find(all, number) }
    val metaId = contactId ?: contact?.id
    // かける番号：記録の番号。メールの記録（宛先がメールアドレス）などで電話番号がないときは、電話帳の最初の番号
    val callNumber = number.takeIf { it.isNotBlank() && '@' !in it } ?: contact?.phoneNumbers?.firstOrNull().orEmpty()
    // 連絡許可を読み終わるまでは発信ボタンを押せないようにする（拒否の人に一瞬かけられる隙をなくす）。
    // 読んだ連絡先 ID も一緒に持ち、電話帳の読み込みで相手が見つかって ID が変わったときは読み直すまで押せない
    val consent by produceState<Pair<Long?, String?>?>(null, metaId) {
        value = metaId to metaId?.let { container.db.contactMeta().get(it)?.consent }
    }
    val consentLoaded = consent != null && consent?.first == metaId
    val consentValue = consent?.second
    val decision = ManualCallCheck.decide(
        number = callNumber,
        denied = consentValue == Consent.DENIED,
        autoDialRunning = session?.active == true,
        testMode = settings.testMode,
    )
    val line = remember(settings.lineId) { container.lines.find(settings.lineId) }
    val request = rememberPermissionRequester()
    var note by remember { mutableStateOf<String?>(null) }
    val shownName = contact?.displayName ?: name

    fun record(method: String, result: String, lineLabel: String = "") {
        // 画面を閉じても記録が消えないよう、アプリ全体のスコープで書き込む
        container.scope.launch {
            if (method == CallMethod.CALL) container.audit.log("MANUAL_CALL_APPROVED", via)
            container.db.calls().insert(
                CallEvent(
                    callId = UUID.randomUUID().toString(), startedAt = System.currentTimeMillis(),
                    contactId = metaId, contactName = shownName, number = callNumber,
                    lineLabel = lineLabel, device = android.os.Build.MODEL ?: "", method = method, result = result,
                )
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("call_person_dialog"),
        title = { Text(shownName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                contact?.company?.takeIf { it.isNotBlank() }?.let { Text(it) }
                Text(
                    "番号：" + DialInput.pretty(callNumber).ifBlank { "（なし）" },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("call_person_number"),
                )
                if (!settings.testMode) Text("回線：${line?.label ?: "端末の既定"}", style = MaterialTheme.typography.bodySmall)
                when (decision) {
                    is ManualCallCheck.Decision.Ready -> Text(
                        if (decision.test) "テストモードのため実際には発信しません（テストとして記録だけ残します）。"
                        else "「この人に電話をかける」を押すと、すぐに発信します。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    is ManualCallCheck.Decision.Blocked -> Text(
                        decision.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnColor,
                        modifier = Modifier.testTag("call_person_blocked"),
                    )
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                Button(
                    onClick = {
                        val d = decision as? ManualCallCheck.Decision.Ready ?: return@Button
                        if (d.test) {
                            record(CallMethod.TEST, CallResult.PENDING)
                            onInfo("テストとして記録しました（履歴で結果を入力できます）")
                            onDismiss()
                        } else if (!CallGateway.hasCallPermission(context)) {
                            // 権限の確認を出す間はこの画面を開いたままにする（許可したらもう一度押してもらう）
                            request(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE))
                            note = "電話をかける権限を許可してから、もう一度押してください。"
                        } else {
                            val r = CallGateway.placeCall(context, callNumber, line?.handle)
                            val placed = r == CallGateway.PlaceResult.Placed
                            if (placed) {
                                container.callerOverlay.showForManualCall(
                                    CallerOverlay.Info(
                                        shownName, contact?.company.orEmpty(), DialInput.pretty(callNumber), contact?.emails?.firstOrNull().orEmpty(),
                                        note = contact?.let { AppContacts.summary(it) }.orEmpty(),
                                    )
                                )
                            }
                            record(CallMethod.CALL, if (placed) CallResult.PENDING else CallResult.FAILED, line?.label ?: "既定")
                            onInfo(if (placed) "${shownName}さんに発信しました。通話後に履歴から結果とメモを入力できます。" else "発信できませんでした。")
                            onDismiss()
                        }
                    },
                    enabled = decision is ManualCallCheck.Decision.Ready && consentLoaded,
                    modifier = Modifier.fillMaxWidth().testTag("call_person_call"),
                ) {
                    Text(if ((decision as? ManualCallCheck.Decision.Ready)?.test == true) "テスト記録（発信しません）" else "この人に電話をかける")
                }
                if ((decision as? ManualCallCheck.Decision.Blocked)?.dialerOk == true) {
                    OutlinedButton(
                        onClick = { if (CallGateway.openDialer(context, callNumber)) onDismiss() else note = "電話アプリを開けませんでした。" },
                        modifier = Modifier.fillMaxWidth().testTag("call_person_dialer"),
                    ) { Text("電話アプリのダイヤル画面で開く") }
                }
                actions.forEachIndexed { i, (label, action) ->
                    OutlinedButton(
                        onClick = { onDismiss(); action() },
                        modifier = Modifier.fillMaxWidth().testTag("call_person_action_$i"),
                    ) { Text(label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("call_person_close")) { Text("閉じる") } },
    )
}
