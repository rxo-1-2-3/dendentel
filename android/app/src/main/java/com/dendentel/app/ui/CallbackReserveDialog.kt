@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.automation.CallbackPolicy
import com.dendentel.app.data.CallbackReservation
import com.dendentel.app.stats.DayRange
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val reserveTime = DateTimeFormatter.ofPattern("M/d（E） HH:mm", Locale.JAPANESE)

/** 予約の時刻の表示（日本時間）。 */
fun callbackTimeText(at: Long): String = Instant.ofEpochMilli(at).atZone(DayRange.JST).format(reserveTime)

/**
 * 再コール予約を入れる画面（2026-12-19 ユーザー要望・D-061）。
 * 目安（1 時間後など）を押すか、「日時を選ぶ」で端末の選択画面から決める。メモは任意。
 * 同じ番号に片付いていない予約があるときは、その予約の時刻を変える（二重に知らせない）。
 */
@Composable
fun CallbackReserveDialog(
    container: AppContainer,
    name: String,
    number: String,
    contactId: Long? = null,
    callEventId: Long? = null,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    var at by remember { mutableLongStateOf(CallbackPolicy.presetAt(now, 60)) }
    var note by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val exact = remember { container.callbacks.canExact() }
    val settings by container.settings.state.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("かけ直す時刻を決める") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    name.ifBlank { "（名前なし）" } + if (number.isNotBlank()) "（$number）" else "",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text("決めた時刻にお知らせします。お知らせから番号を入れたダイヤル画面を開けます（発信ボタンはご自分で押します）。", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CallbackPolicy.PRESET_CHOICES.forEach { (minutes, label) ->
                        val value = CallbackPolicy.presetAt(now, minutes)
                        FilterChip(
                            selected = at == value,
                            onClick = { at = value; error = null },
                            label = { Text(label) },
                            modifier = Modifier.testTag("callback_preset_$minutes"),
                        )
                    }
                    TextButton(
                        onClick = {
                            pickCallbackDateTime(context, at) { picked -> at = picked; error = null }
                        },
                        modifier = Modifier.testTag("callback_pick"),
                    ) { Text("日時を選ぶ") }
                }
                Text("予定：${callbackTimeText(at)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("callback_at"))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text("覚え書き（任意）") },
                    modifier = Modifier.fillMaxWidth().testTag("callback_note"),
                )
                if (!settings.features.callbackReminders) {
                    Text(
                        "いまは再コール予約のお知らせがオフです（管理 → 機能）。予約は残りますが、時刻にお知らせは出ません。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (!exact) {
                    Text(
                        "「アラームとリマインダー」が許可されていないため、お知らせが数分〜十数分遅れることがあります（管理 → 権限）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val bad = CallbackPolicy.validateTime(at, System.currentTimeMillis())
                    if (bad != null) {
                        error = bad
                        return@TextButton
                    }
                    scope.launch {
                        container.callbacks.reserve(
                            CallbackReservation(
                                contactId = contactId,
                                callEventId = callEventId,
                                name = name,
                                number = number,
                                scheduledAt = at,
                                note = note.trim(),
                            ),
                        )
                        onDone("${callbackTimeText(at)} に ${name.ifBlank { "この人" }} へかけ直す予約を入れました。")
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("callback_save"),
            ) { Text("予約する") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}

/** 日付→時刻の順に選ぶ（端末の標準の選択画面。SMS の送信予約と同じ作り）。 */
fun pickCallbackDateTime(context: android.content.Context, start: Long, onPicked: (Long) -> Unit) {
    val base = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDateTime()
    android.app.DatePickerDialog(context, { _, y, m, d ->
        android.app.TimePickerDialog(context, { _, h, min ->
            onPicked(LocalDateTime.of(y, m + 1, d, h, min).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        }, base.hour, base.minute, true).show()
    }, base.year, base.monthValue - 1, base.dayOfMonth).show()
}
