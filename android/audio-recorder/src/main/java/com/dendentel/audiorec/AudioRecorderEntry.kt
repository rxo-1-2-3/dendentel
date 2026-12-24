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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
 * 録音とノイズ抑制の画面（2026-12-23 ユーザー要望・D-062）。
 * アプリ本体からは、この 1 つを置くだけで使える。
 *
 * **はっきりさせておくこと**：ここで録れるのは**この端末のマイクが拾う音**だけ。
 * 通話の相手の声は入らないし、ここで雑音を消しても**相手に届く音は変わらない**（C-43）。
 */
@Composable
fun AudioRecorderFeature(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val recorder = remember { NoiseCancelRecorder(context.applicationContext) }
    val transcriber = remember { SpeechTranscriber(context.applicationContext) }
    val caps = remember { AudioCapabilities.probe() }
    var settings by remember { mutableStateOf(AudioSettings.load(context)) }
    var files by remember { mutableStateOf(NoiseCancelRecorder.list(context)) }
    var transcribe by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    val rec by recorder.state.collectAsState()
    val speech by transcriber.state.collectAsState()

    var granted by remember { mutableStateOf(recorder.hasPermission()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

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

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("録音とノイズ抑制", style = MaterialTheme.typography.titleLarge)
        Text(
            "この端末のマイクが拾う音を録ります。エアコンや打鍵音などの雑音を減らせます。" +
                "通話中に使っても**相手の声は入らず、相手に届く音も変わりません**。",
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
                        onClick = { ask.launch(Manifest.permission.RECORD_AUDIO) },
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
                            if (rec.recording) {
                                val f = recorder.stop()
                                RecordingService.stop(context)
                                if (transcribe) transcriber.stop()
                                files = NoiseCancelRecorder.list(context)
                                notice = if (f != null) "保存しました：${f.name}" else "録音できませんでした"
                            } else {
                                notice = null
                                RecordingService.start(context)
                                if (!recorder.start(settings)) RecordingService.stop(context)
                                if (transcribe) {
                                    transcriber.clear()
                                    transcriber.start()
                                }
                            }
                        },
                        enabled = granted,
                        modifier = Modifier.testTag("rec_toggle"),
                    ) { Text(if (rec.recording) "止める" else "録音する") }
                    Text(AudioSpec.clock(rec.elapsedMs), style = MaterialTheme.typography.titleMedium)
                    if (rec.silent) Text("無音（書いていません）", style = MaterialTheme.typography.bodySmall)
                }
                LinearProgressIndicator(
                    progress = { rec.level },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("rec_level"),
                )
                if (rec.activeEffects.isNotEmpty()) {
                    Text("効いている処理：${rec.activeEffects.joinToString("・")}", style = MaterialTheme.typography.bodySmall)
                }
                rec.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(
                checked = transcribe,
                onCheckedChange = { transcribe = it },
                enabled = !rec.recording && transcriber.available(),
                modifier = Modifier.testTag("sw_transcribe"),
            )
            Text(
                if (transcriber.available()) "録音と同時に、端末の音声認識で文字にする" else "この端末では音声認識を使えません",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            "録音したファイルを後から文字にすることはできません（Android の音声認識はマイクから直に聞く作りのため）。" +
                "端末によっては通信が要ります。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (speech.text.isNotBlank() || speech.partial.isNotBlank()) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(speech.text.ifBlank { "（まだ確定していません）" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("rec_text"))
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
        if (files.isEmpty()) {
            Text("まだありません。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        files.forEach { f ->
            RecordingRow(f) { files = NoiseCancelRecorder.list(context) }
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

/** 1 件の録音（再生・削除）。 */
@Composable
private fun RecordingRow(file: File, onChanged: () -> Unit) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(file) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }
    LaunchedEffect(playing) {
        if (!playing) {
            runCatching { player?.pause() }
        }
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(10.dp)) {
            Text(file.name, style = MaterialTheme.typography.bodyMedium)
            Text(
                "${AudioSpec.clock(AudioSpec.durationMs(file.length() - 44))}・${file.length() / 1024} KB",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    if (playing) {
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
                        }
                    }
                }) { Text(if (playing) "止める" else "聞く") }
                TextButton(onClick = {
                    runCatching { player?.release() }
                    player = null
                    file.delete()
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

/** Android 13 以降で通知を出すのに要る許可（常駐の表示に使う）。画面側から必要に応じて求める。 */
val notificationPermission: String? =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null
