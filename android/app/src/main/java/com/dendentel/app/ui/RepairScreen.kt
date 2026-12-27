package com.dendentel.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.data.DatabaseHealth
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 直す画面（2026-12-28・D-068）。
 *
 * データベースが開けないときに、**普通の画面の代わりに**出す。
 * 落ちて何もできないより、せめて
 * 1. 中身をそのまま取り出せる（あとで直せる・人に渡せる）
 * 2. エラーの記録だけ捨てて直せる（履歴は残る）
 * 3. どうしようもなければ作り直す（**全部消える**ので最後の手段）
 * ができるようにしておく。
 *
 * 2 は v0.9.29 の不具合（失敗の記録を間引かずに残して file が膨らむ）からの復帰を想定している。
 */
@Composable
fun RepairScreen(container: AppContainer, reason: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(DatabaseHealth.totalSize(context)) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            message = withContext(Dispatchers.IO) {
                runCatching {
                    val files = DatabaseHealth.files(context)
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        ZipOutputStream(out).use { zip ->
                            files.forEach { f ->
                                zip.putNextEntry(ZipEntry(f.name))
                                f.inputStream().use { it.copyTo(zip) }
                                zip.closeEntry()
                            }
                        }
                    } ?: error("保存先を開けませんでした")
                    "取り出しました（${files.size} 個・${DatabaseHealth.readableSize(files.sumOf(File::length))}）。" +
                        "この file があれば、あとから中身を取り出せます。"
                }.getOrElse { "取り出せませんでした（${it.javaClass.simpleName}）。端末の空き容量をあけてからお試しください。" }
            }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("データを読み込めませんでした", style = MaterialTheme.typography.titleLarge)
        Text(
            "アプリの中のデータベースを開けなかったため、普通の画面を出せません。" +
                "ここから取り出しと手当てができます。",
            style = MaterialTheme.typography.bodyMedium,
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("分かっていること", style = MaterialTheme.typography.titleSmall)
                Text("理由：$reason", style = MaterialTheme.typography.bodySmall)
                Text("データの大きさ：${DatabaseHealth.readableSize(size)}", style = MaterialTheme.typography.bodySmall)
                Text("アプリの版：${container.versionName}", style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("1. まず中身を取り出す", style = MaterialTheme.typography.titleSmall)
        Text(
            "データベースをそのまま zip にして保存します。中が壊れていても取り出せます。" +
                "保存先はご自分で選べます。**先にこれをしてください。**",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = { saver.launch("dendentel_data.zip") },
            enabled = !busy,
            modifier = Modifier.testTag("repair_export"),
        ) { Text("データをそのまま取り出す") }

        Spacer(Modifier.height(4.dp))
        Text("2. エラーの記録だけ捨てて直す", style = MaterialTheme.typography.titleSmall)
        Text(
            "失敗の記録が増えすぎて開けなくなっている場合に効きます。" +
                "架電履歴・連絡先・日報・設定は**消えません**。",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = {
                busy = true
                scope.launch {
                    message = withContext(Dispatchers.IO) {
                        runCatching { DatabaseHealth.clearErrorsAndShrink(container.db, context) }
                            .getOrElse { "うまくいきませんでした（${it.javaClass.simpleName}）。" }
                    }
                    size = DatabaseHealth.totalSize(context)
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.testTag("repair_clear_errors"),
        ) { Text("エラーの記録を捨てる") }

        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "直ったら、アプリをいったん終わらせてから開き直してください。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { android.os.Process.killProcess(android.os.Process.myPid()) },
            enabled = !busy,
            modifier = Modifier.testTag("repair_quit"),
        ) { Text("アプリを終わらせる") }
    }
}
