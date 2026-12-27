package com.dendentel.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.audit.LogExport
import com.dendentel.app.audit.RuntimeLog
import com.dendentel.app.stats.DayRange
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ログの閲覧と書き出し（D-065・2026-12-28 ユーザー要望
 * 「アプリ内からの行為を全てわかるように、実行ログと error ログのプレビューとログを書き出す機能」）。
 *
 * 3 つをここにまとめた。
 * - **操作ログ** … 人が何をしたか（承認・開始・停止など）。前からある記録。
 * - **エラーログ** … 失敗したこと・落ちたこと。今回から残すようにした。
 * - **実行ログ** … アプリが動きながら出した記録そのもの。ライブラリの分も入る。
 *
 * 書き出しは 3 つまとめて 1 つのテキストにする。保存先は利用者が選ぶ（アプリは送信しない）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogsSection(container: AppContainer) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val audits by remember { container.db.audit().observeRecent(500) }.collectAsState(initial = emptyList())
    val errors by remember { container.db.errors().observeRecent(500) }.collectAsState(initial = emptyList())

    var kind by remember { mutableStateOf(0) } // 0=操作 1=エラー 2=実行
    var query by remember { mutableStateOf("") }
    var runtime by remember { mutableStateOf<List<RuntimeLog.Line>>(emptyList()) }
    var runtimeProblem by remember { mutableStateOf<String?>(null) }
    var errorsOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var openDetail by remember { mutableStateOf<Long?>(null) }

    val zone = DayRange.JST
    val shortStamp = remember { DateTimeFormatter.ofPattern("MM/dd HH:mm:ss") }

    suspend fun loadRuntime() {
        val lines = withContext(Dispatchers.IO) { RuntimeLog.read() }
        runtime = lines
        runtimeProblem = RuntimeLog.lastProblem
    }

    // 実行ログのタブを開いたときに読む（開くまで読まない。読み出しに少し時間がかかるため）
    LaunchedEffect(kind) {
        if (kind == 2 && runtime.isEmpty() && runtimeProblem == null) loadRuntime()
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(LogExport.MIME)) { uri: Uri? ->
        if (uri == null) {
            message = "書き出しを取り消しました。"
            return@rememberLauncherForActivityResult
        }
        busy = true
        message = null
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    val lines = RuntimeLog.read()
                    LogExport.build(
                        header = mapOf(
                            "書き出した時刻" to LogExport.time(System.currentTimeMillis(), zone),
                            "アプリの版" to container.versionName,
                            "端末" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
                            "Android" to "${android.os.Build.VERSION.RELEASE}（API ${android.os.Build.VERSION.SDK_INT}）",
                        ),
                        errors = container.db.errors().recent(1_000),
                        audits = container.db.audit().recent(2_000),
                        runtime = lines,
                        runtimeProblem = RuntimeLog.lastProblem,
                        zone = zone,
                    )
                }
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("保存先を開けませんでした")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                message = "書き出しました。番号とメールアドレスは伏せてありますが、操作の中身は残ります。渡す相手にご注意ください。"
            } catch (e: Exception) {
                container.errors.record("ログの書き出し", e)
                message = "書き出しに失敗しました（${e.javaClass.simpleName}）。"
            } finally {
                busy = false
            }
        }
    }

    SectionTitle("ログ")
    Text(
        "アプリの中で起きたことを 3 つに分けて残しています。",
        style = MaterialTheme.typography.bodySmall,
    )

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("log_kinds")) {
        FilterChip(kind == 0, { kind = 0 }, { Text("操作（${audits.size}）") })
        FilterChip(kind == 1, { kind = 1 }, { Text("エラー（${errors.size}）") })
        FilterChip(kind == 2, { kind = 2 }, { Text("実行") })
    }
    Text(
        when (kind) {
            0 -> "人が何をしたか。承認・開始・停止など。"
            1 -> "失敗したことと、アプリが落ちたこと。30 日より古いものは消えます。"
            else -> "アプリが動きながら出した記録です。ライブラリの分も入ります。ほかのアプリの分は読めません。"
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text("言葉で絞る") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("log_search"),
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val stamp = LocalDateTime.now(zone).format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
                saver.launch(LogExport.fileName(stamp))
            },
            enabled = !busy,
            modifier = Modifier.testTag("log_export"),
        ) { Text(if (busy) "書き出し中…" else "3 つまとめて書き出す") }
        if (kind == 2) {
            OutlinedButton(onClick = { scope.launch { loadRuntime() } }) { Text("読み直す") }
            FilterChip(errorsOnly, { errorsOnly = !errorsOnly }, { Text("エラーだけ") })
        }
    }
    message?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
    Spacer(Modifier.height(8.dp))

    when (kind) {
        0 -> {
            val shown = audits.filter { LogExport.matches(it.action, it.detail, query = query) }
            Empty(audits.isEmpty(), shown.isEmpty())
            shown.forEach { a ->
                Text(
                    "${LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(a.at), zone).format(shortStamp)}  " +
                        "${a.action}  ${a.detail}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 1.dp),
                )
            }
        }

        1 -> {
            val shown = errors.filter { LogExport.matches(it.source, it.message, it.detail, query = query) }
            Empty(errors.isEmpty(), shown.isEmpty(), emptyText = "エラーはありません。")
            shown.forEach { e ->
                Card(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text(
                            "${LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(e.at), zone).format(shortStamp)}  " +
                                "${e.level}  ${e.source}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (e.level == "WARN") {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                        Text(e.message, style = MaterialTheme.typography.bodySmall)
                        if (e.detail.isNotBlank()) {
                            TextButton(onClick = { openDetail = if (openDetail == e.id) null else e.id }) {
                                Text(if (openDetail == e.id) "詳しい中身を閉じる" else "詳しい中身")
                            }
                            if (openDetail == e.id) {
                                Text(
                                    e.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString("${e.source}\n${e.message}\n${e.detail}"))
                                }) { Text("コピー") }
                            }
                        }
                    }
                }
            }
        }

        else -> {
            runtimeProblem?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            val shown = runtime
                .filter { !errorsOnly || it.isError }
                .filter { LogExport.matches(it.tag, it.message, query = query) }
            if (runtime.isNotEmpty()) {
                Empty(false, shown.isEmpty())
                shown.forEach { l ->
                    Text(
                        "${l.at}  ${RuntimeLog.levelLabel(l.level)}  ${l.tag}: ${l.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (l.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Empty(nothing: Boolean, filteredOut: Boolean, emptyText: String = "記録はまだありません。") {
    if (nothing) {
        Text(emptyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else if (filteredOut) {
        Text("当てはまるものがありません。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
