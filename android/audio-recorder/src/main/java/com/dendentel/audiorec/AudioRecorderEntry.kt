@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.audiorec

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * 録音とノイズ抑制の画面（D-062、2026-12-25 に使えるところまで作り足し・D-063）。
 * アプリ本体からは、この 1 つを置くだけで使える。
 *
 * **はっきりさせておくこと**：ここで録れるのはこの端末のマイクが拾う音だけ。
 * 通話の相手の声は入らないし、ここで雑音を消しても相手に届く音は変わらない（C-43）。
 */
@Composable
fun AudioRecorderFeature(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val recorder = remember { NoiseCancelRecorder(context.applicationContext) }
    val transcriber = remember { SpeechTranscriber(context.applicationContext) }
    val caps = remember { AudioCapabilities.probe() }
    val mics = remember { MicDevices.list(context) }
    val modes = remember { transcriber.modes() }

    var settings by remember { mutableStateOf(AudioSettings.load(context)) }
    var files by remember { mutableStateOf(NoiseCancelRecorder.list(context)) }
    var notes by remember { mutableStateOf(RecordingNotes.load(context)) }
    var search by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }

    val rec by recorder.state.collectAsState()
    val speech by transcriber.state.collectAsState()

    var granted by remember { mutableStateOf(recorder.hasPermission()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted = result[Manifest.permission.RECORD_AUDIO] ?: recorder.hasPermission()
    }

    fun askPermissions() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            // 録音中の常駐は通知で知らせる。Android 13 以降は通知にも許可が要る
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ask.launch(wanted.toTypedArray())
    }

    DisposableEffect(Unit) {
        onDispose {
            if (rec.recording) {
                recorder.stop()
                RecordingService.stop(context)
            }
            transcriber.stop()
        }
    }

    fun update(next: AudioSettings) {
        settings = next
        AudioSettings.save(context, next)
    }

    fun refresh() {
        files = NoiseCancelRecorder.list(context)
        RecordingNotes.prune(context, files.map { it.name }.toSet())
        notes = RecordingNotes.load(context)
    }

    val mode = TranscribeMode.resolve(settings.transcribeMode, Build.VERSION.SDK_INT, transcriber.available())

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("録音とノイズ抑制", style = MaterialTheme.typography.titleLarge)
        Text(
            "この端末のマイクが拾う音を録ります。エアコンや打鍵音などの雑音を減らせます。" +
                "通話中に使っても相手の声は入らず、相手に届く音も変わりません。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(12.dp))
        if (!granted) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("マイクの許可が要ります", style = MaterialTheme.typography.titleSmall)
                    Text("録音にだけ使います。音はこの端末の中（アプリの保存場所）にだけ残ります。", style = MaterialTheme.typography.bodySmall)
                    TextButton(
                        onClick = { askPermissions() },
                        modifier = Modifier.testTag("rec_ask_permission"),
                    ) { Text("許可する") }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // ---- 録音 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (rec.recording || speech.listening) {
                                val f = if (mode.records) recorder.stop() else null
                                RecordingService.stop(context)
                                if (mode == TranscribeMode.MIC_ONLY) transcriber.stop()
                                refresh()
                                notice = when {
                                    !mode.records -> "文字起こしを止めました"
                                    f != null -> "保存しました：${f.name}"
                                    else -> "録音できませんでした"
                                }
                                if (mode == TranscribeMode.AFTER_RECORDING && f != null) {
                                    transcriber.clear()
                                    transcriber.transcribeFile(f)
                                    notice = "保存しました：${f.name}（文字にしています）"
                                }
                            } else {
                                notice = null
                                transcriber.clear()
                                if (mode.records) {
                                    RecordingService.start(context)
                                    if (!recorder.start(settings)) RecordingService.stop(context)
                                } else {
                                    transcriber.startFromMic()
                                }
                            }
                        },
                        enabled = granted,
                        modifier = Modifier.testTag("rec_toggle"),
                    ) {
                        Text(
                            when {
                                rec.recording || speech.listening -> "止める"
                                mode.records -> "録音する"
                                else -> "文字にする"
                            },
                        )
                    }
                    if (mode.records) {
                        Text(AudioSpec.clock(rec.elapsedMs), style = MaterialTheme.typography.titleMedium)
                    }
                    if (rec.silent) Text("無音（書いていません）", style = MaterialTheme.typography.bodySmall)
                }
                if (mode.records) {
                    LinearProgressIndicator(
                        progress = { rec.level },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("rec_level"),
                    )
                }
                if (rec.activeEffects.isNotEmpty()) {
                    Text("効いている処理：${rec.activeEffects.joinToString("・")}", style = MaterialTheme.typography.bodySmall)
                }
                rec.micWarning?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                rec.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
        }

        // ---- マイクを選ぶ ----
        Spacer(Modifier.height(12.dp))
        Text("どのマイクで録るか", style = MaterialTheme.typography.titleMedium)
        Text(
            "周りの音をいちばん減らせるのは、口元に近いマイクを使うことです。" +
                "ヘッドセットをつないでも本体のマイクのままになることがあるので、ここで選べます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("mic_list")) {
            mics.forEach { m ->
                FilterChip(
                    selected = settings.micDeviceId == m.id,
                    onClick = { update(settings.copy(micDeviceId = m.id)) },
                    enabled = !rec.recording,
                    label = { Text(m.name) },
                )
            }
        }
        if (mics.size <= 1) {
            Text(
                "ほかのマイクが見つかりません。ヘッドセットをつないでから、この画面を開き直してください。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---- 設定 ----
        Spacer(Modifier.height(12.dp))
        Text("雑音を減らす", style = MaterialTheme.typography.titleMedium)
        EffectSwitch("OS のノイズ抑制", "エアコンなど、ずっと鳴っている音に効きます。", caps.noiseSuppressor, settings.noiseSuppressor, rec.recording, "sw_ns") {
            update(settings.copy(noiseSuppressor = it))
        }
        EffectSwitch("エコー除去", "スピーカーから出た音がマイクに回り込むのを抑えます。", caps.echoCanceler, settings.echoCanceler, rec.recording, "sw_aec") {
            update(settings.copy(echoCanceler = it))
        }
        EffectSwitch("自動音量調整", "小さい声と大きい声の差をならします。", caps.autoGain, settings.autoGain, rec.recording, "sw_agc") {
            update(settings.copy(autoGain = it))
        }
        EffectSwitch("RNNoise（声と雑音を見分ける）", "打鍵音など突発的な音にも効きます。端末の負荷は少し増えます。", caps.rnnoise, settings.rnnoise, rec.recording, "sw_rnnoise") {
            update(settings.copy(rnnoise = it))
        }
        EffectSwitch("無音のところを書かない", "一定より静かな時間が続いたら、その間は保存しません。", true, settings.skipSilence, rec.recording, "sw_silence") {
            update(settings.copy(skipSilence = it))
        }
        Text(
            "録音中は切り替えられません（次の録音から反映されます）。" +
                "「対応していません」と出る項目は、この端末が持っていない処理です。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ---- 文字起こし ----
        Spacer(Modifier.height(12.dp))
        Text("文字起こし", style = MaterialTheme.typography.titleMedium)
        Text(
            "Android は 1 つのマイクを 2 つのアプリに同時には渡しません。" +
                "録音しながら同時に文字にはできないので、どちらにするか選びます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("transcribe_modes")) {
            modes.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { update(settings.copy(transcribeMode = m)) },
                    enabled = !rec.recording && !speech.listening,
                    label = { Text(m.label) },
                )
            }
        }
        Text(mode.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!transcriber.available()) {
            Text("この端末では音声認識を使えません。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } else if (!transcriber.fileSupported()) {
            Text(
                "録音したものを文字にするには Android 13 以降が要ります。この端末では「文字にするだけ」をお使いください。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (speech.working) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.height(18.dp))
                Text("文字にしています…", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (speech.text.isNotBlank() || speech.partial.isNotBlank()) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        speech.text.ifBlank { "（まだ確定していません）" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("rec_text"),
                    )
                    if (speech.partial.isNotBlank()) {
                        Text(speech.partial, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(speech.text)) }, enabled = speech.text.isNotBlank()) { Text("コピー") }
                        TextButton(onClick = { transcriber.clear() }) { Text("消す") }
                    }
                }
            }
        }
        speech.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

        // ---- 録音した一覧 ----
        Spacer(Modifier.height(12.dp))
        Text("録音したもの（${files.size} 件）", style = MaterialTheme.typography.titleMedium)
        if (files.size > 3) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("名前やメモで探す") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("rec_search"),
            )
        }
        val shown = files.filter { RecordingNotes.matches(it.name, notes[it.name].orEmpty(), search) }
        if (files.isEmpty()) {
            Text("まだありません。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (shown.isEmpty()) {
            Text("見つかりません。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        shown.forEach { f ->
            RecordingRow(
                file = f,
                note = notes[f.name].orEmpty(),
                canTranscribe = transcriber.fileSupported(),
                busy = rec.recording || speech.working,
                onNote = { text ->
                    RecordingNotes.set(context, f.name, text)
                    notes = RecordingNotes.load(context)
                },
                onTranscribe = {
                    transcriber.clear()
                    transcriber.transcribeFile(f)
                    notice = "「${f.name}」を文字にしています"
                },
                onNotice = { notice = it },
                onChanged = { refresh() },
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EffectSwitch(
    title: String,
    note: String,
    supported: Boolean,
    checked: Boolean,
    recording: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = checked && supported,
            onCheckedChange = onChange,
            enabled = supported && !recording,
            modifier = Modifier.testTag(tag),
        )
        Column(Modifier.padding(start = 10.dp)) {
            Text(title + if (!supported) "（この端末は対応していません）" else "", style = MaterialTheme.typography.bodyMedium)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 1 件の録音（聞く・名前を付ける・文字にする・渡す・保存する・消す）。 */
@Composable
private fun RecordingRow(
    file: File,
    note: String,
    canTranscribe: Boolean,
    busy: Boolean,
    onNote: (String) -> Unit,
    onTranscribe: () -> Unit,
    onNotice: (String) -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember(note) { mutableStateOf(note) }

    DisposableEffect(file) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }

    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(10.dp)) {
            if (note.isNotBlank()) {
                Text(note, style = MaterialTheme.typography.titleSmall)
            }
            Text(file.name, style = MaterialTheme.typography.bodyMedium)
            Text(
                "${AudioSpec.clock(AudioSpec.durationMs(file.length() - WavFileWriter.MIN_HEADER))}・${file.length() / 1024} KB",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (editing) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("相手の名前やひと言") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        onNote(draft)
                        editing = false
                    }) { Text("決定") }
                    TextButton(onClick = {
                        draft = note
                        editing = false
                    }) { Text("やめる") }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    if (playing) {
                        runCatching { player?.pause() }
                        playing = false
                    } else {
                        runCatching {
                            val p = player ?: MediaPlayer().apply {
                                setDataSource(file.absolutePath)
                                prepare()
                                setOnCompletionListener { playing = false }
                            }
                            player = p
                            p.start()
                            playing = true
                        }.onFailure { onNotice("再生できませんでした") }
                    }
                }) { Text(if (playing) "止める" else "聞く") }

                TextButton(onClick = { editing = !editing }) { Text(if (note.isBlank()) "名前を付ける" else "名前を直す") }

                if (canTranscribe) {
                    TextButton(onClick = onTranscribe, enabled = !busy) { Text("文字にする") }
                }

                TextButton(onClick = {
                    if (!Exporter.share(context, file, note)) onNotice("渡せませんでした")
                }) { Text("渡す") }

                TextButton(onClick = {
                    val problem = Exporter.saveToDownloads(context, file, note)
                    onNotice(problem ?: "「${Exporter.savedWhere()}」に保存しました")
                }) { Text("端末に保存") }

                TextButton(onClick = {
                    runCatching { player?.release() }
                    player = null
                    file.delete()
                    RecordingNotes.forget(context, file.name)
                    onChanged()
                }) { Text("削除") }
            }
        }
    }
}

/** Compose を使っていない画面からも開けるようにした入口。 */
class AudioRecorderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { AudioRecorderFeature() } }
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, AudioRecorderActivity::class.java))
        }
    }
}
