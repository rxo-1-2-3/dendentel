package com.dendentel.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.dendentel.app.export.PdfTableWriter
import com.dendentel.app.export.TableFormats
import com.dendentel.app.export.TableFormats.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 書き出しボタン：押すと形式（xlsx・CSV・TSV・ODS・PDF・Markdown・ZIP）を選び、保存先を選んで保存する（2026-12-03 ユーザー要望）。
 * build は保存先を選んだあとに呼ぶ（表を作る）。onDone に結果の文を返す。onSaved は保存できたときだけ呼ぶ（スプレッドシートへの反映など）。
 */
@Composable
fun ExportFormatButton(
    label: String,
    baseName: String,
    enabled: Boolean = true,
    tag: String = "export",
    build: suspend () -> TableFormats.Table,
    onDone: (String) -> Unit,
    onSaved: (suspend (Format) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(baseName) }

    fun save(format: Format, uri: Uri?) {
        if (uri == null) { onDone("保存を取り消しました。"); return }
        scope.launch {
            val ok = try {
                val table = build()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out -> TableFormats.write(format, table, out, PdfTableWriter, name) }
                        ?: error("保存先を開けませんでした")
                }
                onDone("${format.label.substringBefore("（")} で保存しました（${table.rows.size - 1} 行）。")
                true
            } catch (e: TableFormats.TooManyRowsException) {
                // 作りかけの空のファイルは消す（消せなくても続ける）
                runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                onDone(e.message ?: "行が多すぎるため、この形式では保存できません。")
                false
            } catch (e: Exception) {
                onDone("保存に失敗しました（${format.label.substringBefore("（")}）。")
                false
            }
            if (ok) onSaved?.invoke(format)
        }
    }

    // 形式ごとに保存先の選択画面を用意する（形式の種類は決まっているので順番は変わらない）
    val launchers = Format.entries.associateWith { f ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(f.mime)) { uri -> save(f, uri) }
    }

    Box {
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.testTag(tag)) { Text("$label ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Format.entries.forEach { f ->
                DropdownMenuItem(
                    text = { Text(f.label) },
                    onClick = {
                        open = false
                        name = baseName + "_" + LocalDateTime.now(com.dendentel.app.stats.DayRange.JST).format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
                        launchers.getValue(f).launch("$name.${f.ext}")
                    },
                    modifier = Modifier.testTag("${tag}_${f.ext}"),
                )
            }
        }
    }
}
