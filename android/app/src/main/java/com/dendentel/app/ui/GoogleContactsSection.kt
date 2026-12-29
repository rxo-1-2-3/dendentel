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
import com.dendentel.app.export.GoogleContacts
import com.dendentel.app.importer.CsvReader
import com.dendentel.app.stats.DayRange
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Google 連絡先とのやりとり（2026-12-28 ユーザー要望・D-069）。
 *
 * - **書き出し**：Google 連絡先がそのまま取り込める CSV を作る（列は Google の並びのまま）。
 * - **読み込み**：Google 連絡先から出した CSV を読んで、何件入るかを先に見せる。
 *
 * **アプリはどこにも送りません。** 保存先も読み込み元も、利用者がファイルの画面で選びます。
 * Google のアカウントにはつなぎません（外部送信の承認が要るため・AP-11〜16）。
 */
@Composable
fun GoogleContactsSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(GoogleContacts.MIME),
    ) { uri: Uri? ->
        if (uri == null) {
            message = "書き出しを取り消しました。"
            return@rememberLauncherForActivityResult
        }
        busy = true
        message = null
        scope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    val contacts = container.db.appContacts().all()
                    val ids = container.db.customerIds().all().associate { it.numberKey to it.customerNo }
                    // 一括登録の ID ではなく、実際の所属で引く（100 件ずつのグループは同じ ID を持つ・D-072）
                    val groupNames = GoogleContacts.groupNames(container.db.groups().all(), container.db.groups().allMembers())
                    val text = GoogleContacts.csv(
                        contacts = contacts,
                        groupOf = { groupNames[it.id].orEmpty() },
                        customerNoOf = { c ->
                            GoogleContacts.unpack(c.phones).firstOrNull()
                                ?.let { ids[com.dendentel.app.importer.ImportPlanner.numberKey(it)] }
                        },
                    )
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("保存先を開けませんでした")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    contacts.size
                }
                message = "${"%,d".format(count)} 件を書き出しました。" +
                    "Google 連絡先の「インポート」で、このファイルを選べば取り込めます。"
            } catch (e: Exception) {
                container.errors.record("Google 連絡先への書き出し", e)
                message = "書き出しに失敗しました（${e.javaClass.simpleName}）。"
            } finally {
                busy = false
            }
        }
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        message = null
        scope.launch {
            try {
                message = withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: error("読み込めませんでした")
                    val rows = CsvReader.parse(text).map { row -> row.map { it.text } }
                    if (rows.isEmpty()) return@withContext "中身が空でした。"
                    val headers = rows.first()
                    if (!GoogleContacts.looksLikeGoogle(headers)) {
                        return@withContext "Google 連絡先の形ではないようです（`Phone 1 - Value` の列が見つかりません）。" +
                            "取り込みは「電話帳 → リストの取り込み」からお試しください。"
                    }
                    val people = rows.drop(1).map { GoogleContacts.parse(headers, it) }
                    val usable = people.count { it.usable }
                    "読めました：${rows.size - 1} 行のうち ${usable} 件が使えます" +
                        "（名前か電話番号があるもの）。" +
                        "取り込みはまだ作っていません。中身の確認だけです。"
                }
            } catch (e: Exception) {
                container.errors.record("Google 連絡先の読み込み", e)
                message = "読み込めませんでした（${e.javaClass.simpleName}）。"
            } finally {
                busy = false
            }
        }
    }

    SectionTitle("Google 連絡先")
    Text(
        "Google 連絡先がそのまま取り込める形（CSV）で書き出します。列は Google の並びに合わせてあります。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        "氏名は姓と名に分け、フリガナ・会社・部署・電話（最大 9 件）・メール（最大 3 件）・住所・メモ・" +
            "グループ・顧客IDをそれぞれの列に入れます。当てはまらない列は空のまま出します。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "アプリは Google のアカウントにはつなぎません。ファイルを作るだけで、どこにも送りません。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val stamp = LocalDateTime.now(DayRange.JST).format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
                saver.launch(GoogleContacts.fileName(stamp))
            },
            enabled = !busy,
            modifier = Modifier.testTag("google_export"),
        ) { Text(if (busy) "処理中…" else "Google 連絡先用に書き出す") }
        OutlinedButton(
            onClick = { opener.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) },
            enabled = !busy,
            modifier = Modifier.testTag("google_check"),
        ) { Text("Google の CSV を調べる") }
    }
    message?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}
