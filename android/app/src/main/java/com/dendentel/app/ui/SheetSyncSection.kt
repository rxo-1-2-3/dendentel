package com.dendentel.app.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.dendentel.app.sync.SheetSync
import kotlinx.coroutines.launch

/**
 * 管理 → 設定 →「スプレッドシートへの反映」（D-025）。
 * Apps Script のウェブアプリの URL と合言葉を設定し、接続を確かめる。スクリプトは合言葉を入れた状態でコピーできる。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SheetSyncSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.state.collectAsState()
    var url by remember(settings.sheetUrl) { mutableStateOf(settings.sheetUrl) }
    var tabs by remember(settings.sheetTabs) { mutableStateOf(settings.sheetTabs) }
    var message by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val on = settings.features.sheetSync

    SectionTitle("スプレッドシートへの反映")
    Text(
        "架電結果を、マスターの Google スプレッドシートに自動で反映します。送るのは電話番号と結果の列（架電チェック・ステータス・最終架電・架電回数・メモ・SMS 送信済）だけです。" +
            "スプレッドシート側に、アプリからコピーしたスクリプトを入れて使います（Google のアカウントでの準備が必要です）。",
        style = MaterialTheme.typography.bodySmall,
    )
    if (!on) {
        Text("今はオフです。オンにすると、この機能のためだけにインターネットを使います。", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(
            onClick = {
                container.settings.updateFeatures { it.copy(sheetSync = true) }
                if (settings.sheetKey.isBlank()) container.settings.update { it.copy(sheetKey = SheetSync.newKey()) }
                scope.launch { container.audit.log("FEATURE_SWITCH", "外部との通信：オン") }
            },
            modifier = Modifier.testTag("sheet_sync_on"),
        ) { Text("スプレッドシートへの反映を使う") }
        return
    }

    Text("1. 合言葉入りのスクリプトをコピーします。スプレッドシートの「拡張機能 → Apps Script」で、左の「ファイル」の「＋ → スクリプト」から新しいファイルを作って貼り付けます。今あるスクリプト（メール送信など）は消さないでください。", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(
        value = tabs,
        onValueChange = { v -> tabs = v; container.settings.update { it.copy(sheetTabs = v) } },
        label = { Text("反映するタブの名前（、で区切る。例：M1000、N1000）") },
        modifier = Modifier.fillMaxWidth().testTag("sheet_tabs"),
    )
    Text("電話番号と架電ステータスがあるリストのタブだけを入れます。アポイントリストなど、関数で作られた抽出用のタブは入れないでください。", style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            enabled = SheetSync.tabs(tabs).isNotEmpty(),
            onClick = {
                val key = settings.sheetKey.ifBlank { SheetSync.newKey().also { k -> container.settings.update { it.copy(sheetKey = k) } } }
                val script = runCatching { context.assets.open("sheet_sync.gs").bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrNull()
                message = if (script == null) "スクリプトを読み込めませんでした。" else {
                    copy(context, "スクリプト", SheetSync.script(script, key, SheetSync.tabs(tabs)), sensitive = true)
                    "スクリプトをコピーしました（合言葉・タブの名前入り）。タブの名前を変えたら、コピーして貼り直してください。Apps Script で「＋ → スクリプト」で作った新しいファイルの中身を消して貼り付けてください（今あるファイルには触らない）。"
                }
            },
            modifier = Modifier.testTag("sheet_copy_script"),
        ) { Text("スクリプトをコピー") }
        OutlinedButton(onClick = {
            copy(context, "合言葉", settings.sheetKey, sensitive = true)
            message = "合言葉をコピーしました。"
        }, enabled = settings.sheetKey.isNotBlank()) { Text("合言葉をコピー") }
        OutlinedButton(onClick = {
            container.settings.update { it.copy(sheetKey = SheetSync.newKey()) }
            message = "合言葉を作り直しました。スクリプトをコピーし直して、Apps Script に貼り直してください（新しいデプロイは不要で、「デプロイを管理」から新しいバージョンにします）。"
        }) { Text("合言葉を作り直す") }
    }
    Text("2. Apps Script で「デプロイ → 新しいデプロイ → ウェブアプリ」、実行ユーザー「自分」、アクセスできるユーザー「全員」にして、出てきた URL を下に貼ります。", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(
        value = url,
        onValueChange = { v ->
            url = v.trim()
            if (SheetSync.validUrl(url) || url.isEmpty()) container.settings.update { it.copy(sheetUrl = url) }
        },
        label = { Text("ウェブアプリの URL（https://script.google.com/macros/s/…/exec）") },
        singleLine = true,
        isError = url.isNotEmpty() && !SheetSync.validUrl(url),
        modifier = Modifier.fillMaxWidth().testTag("sheet_url"),
    )
    if (url.isNotEmpty() && !SheetSync.validUrl(url)) {
        Text("Apps Script のウェブアプリの URL（…/exec で終わるもの）だけ使えます。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    Text("3. 「接続を確認」を押します（シートは何も変わりません）。", style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                checking = true
                message = null
                scope.launch {
                    message = try {
                        val r = container.importer.pingSheet(settings.sheetUrl, settings.sheetKey)
                        if (r.ok) "つながりました：タブ「${r.sheet}」。一括登録の画面で書き出すと、これらのタブに反映します。" +
                            (if (r.missingSheets.isNotEmpty()) "（見つからないタブ：${r.missingSheets.joinToString("、")}）" else "")
                        else "つながりましたが使えません：${r.error}"
                    } catch (e: Exception) {
                        "つながりませんでした：" + (e.message ?: "通信できません") + "。インターネットにつながっているか、URL が正しいか確認してください。"
                    }
                    checking = false
                }
            },
            enabled = !checking && SheetSync.validUrl(settings.sheetUrl) && settings.sheetKey.isNotBlank(),
            modifier = Modifier.testTag("sheet_ping"),
        ) { Text(if (checking) "確認中…" else "接続を確認") }
        OutlinedButton(onClick = {
            container.settings.updateFeatures { it.copy(sheetSync = false) }
            scope.launch { container.audit.log("FEATURE_SWITCH", "外部との通信：オフ") }
            message = null
        }) { Text("反映をやめる（オフ）") }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
    Text(
        "反映のしかた：電話番号で行を探し、架電チェック・ステータス・最終架電・架電回数を書き換え、メモと SMS 送信済は追記します。行の追加・削除や、ほかの列の変更はしません。" +
            "関数が入っているセル（チェック時の日時など）は書き換えず、関数をそのまま残します（架電チェックが入ると、シートの関数が日付を入れます）。",
        style = MaterialTheme.typography.bodySmall,
    )
}

private fun copy(context: Context, label: String, text: String, sensitive: Boolean) {
    val clip = ClipData.newPlainText(label, text)
    if (sensitive && Build.VERSION.SDK_INT >= 24) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
    }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}
