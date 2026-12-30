package com.dendentel.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.dendentel.app.merge.MergeExport
import com.dendentel.app.stats.DayRange
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 管理タブの「名寄せ用の 1 枚を書き出す」（2026-12-26 ユーザー要望・D-064）。
 *
 * 複数のリストに散らばった同じ相手を、外（「貯めて溜めて肥し」）の名寄せで寄せ直すための入力を作る。
 * **アプリはファイルを書き出すだけで、どこにも送らない。** 置き場所は利用者がファイルの選択画面で選ぶ
 * （Google ドライブに直接保存もできる）。
 */
@Composable
fun MergeExportSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val session by container.autoDial.session.collectAsState()
    val autoDialActive = session?.active == true

    fun stamp(): String = LocalDateTime.now(DayRange.JST).format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))

    val cellStamp: (Long) -> String = { at ->
        LocalDateTime.ofInstant(Instant.ofEpochMilli(at), DayRange.JST)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MergeExport.MIME)) { uri: Uri? ->
        if (uri == null) {
            message = "書き出しを取り消しました。"
            return@rememberLauncherForActivityResult
        }
        busy = true
        message = null
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    val contacts = container.db.appContacts().all()
                    val ids = container.db.customerIds().all().associate { it.numberKey to it.customerNo }
                    val batches = container.db.importBatches().all().associateBy { it.batchId }
                    val rows = MergeExport.rows(contacts, ids, batches)
                    MergeExport.csv(rows, cellStamp) to rows.size
                }
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("保存先を開けませんでした")
                    out.use { it.write(text.first.toByteArray(Charsets.UTF_8)) }
                }
                message = "書き出しました（${"%,d".format(text.second)} 行）。\n" +
                    "氏名・電話番号・メールが入っています。共有のフォルダに置くときは、見える人の範囲を確かめてください。"
            } catch (e: Exception) {
                runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                message = "書き出しに失敗しました（${e.javaClass.simpleName}）。今のデータは変わっていません。"
            } finally {
                busy = false
            }
        }
    }

    SectionTitle("名寄せ用の 1 枚を書き出す")
    Text(
        "複数のリストに散らばった同じ相手を、外の名寄せで寄せ直すための表を作ります。" +
            "電話番号ごとに 1 行で、顧客ID・氏名・会社・メールなどを並べます。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        "寄せる鍵は 2 段です。電話番号の正規形を親キーにし、同じ番号の中だけ氏名で枝を分けます。" +
            "こうすると、同姓同名が 1 人にまとまる事故も、法人の代表番号で担当者が 1 人に潰れる事故も避けられます。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "アプリはファイルを書き出すだけで、どこにも送りません。置き場所は次の画面で選びます。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { saver.launch(MergeExport.fileName(stamp())) },
            enabled = !busy && !autoDialActive,
            modifier = Modifier.testTag("merge_export"),
        ) { Text(if (busy) "書き出し中…" else "書き出す") }
    }
    if (autoDialActive) {
        Text("自動発信中は書き出せません。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    message?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}
