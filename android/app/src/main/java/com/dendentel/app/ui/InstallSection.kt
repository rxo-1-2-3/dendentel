package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.install.InstallIdentity
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * インストールごとの印と、取り込みの記録（2026-12-29 ユーザー要望 D-072）。
 *
 * 何台かの端末で同じ「すごい電話帳」を使うとき、**どのインストールがそのリストを入れたのか**をここで見る。
 * 名寄せ用の書き出しにも同じ印が入るので、肥し側で端末を見分けられる。
 */
@Composable
fun InstallSection(container: AppContainer) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val install = remember { InstallIdentity(context) }

    val installs by remember { container.db.installs().observeAll() }.collectAsState(initial = emptyList())
    val batches by remember { container.db.importBatches().observeAll() }.collectAsState(initial = emptyList())

    var label by rememberSaveable { mutableStateOf(install.label) }
    var saved by rememberSaveable { mutableStateOf(false) }

    Text("この端末のインストール", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("記号：${install.shortCode}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("install_short"))
            Spacer(Modifier.height(4.dp))
            Text("ID：${install.id}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("install_id"))
            Text("最初の起動：${stampOf(install.firstSeenAt)}", style = MaterialTheme.typography.bodySmall)
            Text("アプリの版：${install.appVersion}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { clipboard.setText(AnnotatedString(install.id)) },
                    modifier = Modifier.testTag("install_copy"),
                ) { Text("ID を写す") }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = label,
        onValueChange = { label = it; saved = false },
        label = { Text("この端末の名前（例：営業1号機）") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("install_label"),
    )
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = {
            install.label = label
            saved = true
            scope.launch {
                val now = System.currentTimeMillis()
                val seen = container.db.installs().byId(install.id)
                container.db.installs().put(
                    com.dendentel.app.data.InstallRecord(
                        installId = install.id,
                        label = install.label,
                        firstSeenAt = seen?.firstSeenAt ?: install.firstSeenAt.takeIf { it > 0 } ?: now,
                        lastSeenAt = now,
                        isSelf = true,
                    ),
                )
            }
        },
        modifier = Modifier.testTag("install_label_save"),
    ) { Text("名前を保存") }
    if (saved) {
        Spacer(Modifier.height(4.dp))
        Text("保存しました。これから入れるリストにこの名前が付きます。", style = MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.height(4.dp))
    Text(
        "印はアプリの更新やキャッシュの削除では変わりません。データの削除・アンインストールで消え、次の起動で別の印になります。" +
            "バックアップには入らないので、別の端末に戻しても印は混ざりません。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (installs.size > 1) {
        Spacer(Modifier.height(20.dp))
        Text("見たことのあるインストール（${installs.size} 個）", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "バックアップを戻すと、その端末のインストールもここに並びます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        installs.forEach { r ->
            Text(
                (if (r.isSelf) "● " else "○ ") + InstallIdentity.shortCodeOf(r.installId) +
                    (r.label.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: "") +
                    "・最後に見たのは ${stampOf(r.lastSeenAt)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    Spacer(Modifier.height(20.dp))
    Text("取り込みの記録（${batches.size} 件）", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    if (batches.isEmpty()) {
        Text("まだ記録がありません。", style = MaterialTheme.typography.bodySmall)
    } else {
        Text(
            "新しい順。「不明」はこの機能より前に取り込んだ分で、どのインストールが入れたのか記録が残っていません。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        // 画面が固まらないよう、この一覧は新しい 50 件までにする（D-067 の反省）。
        batches.take(SHOWN).forEach { b ->
            Card(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        stampOf(b.createdAt) + "・${b.rowCount} 件",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "入れたインストール：" + if (b.installId.isBlank()) {
                            "不明"
                        } else {
                            InstallIdentity.shortCodeOf(b.installId) +
                                (b.installLabel.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: "") +
                                (if (b.installId == install.id) "・この端末" else "")
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (b.sourceName.isNotBlank()) {
                        Text("ファイル：${b.sourceName}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (b.appVersion.isNotBlank()) {
                        Text("アプリの版：${b.appVersion}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (batches.size > SHOWN) {
            Text(
                "ほかに ${batches.size - SHOWN} 件あります（全部は名寄せ用の書き出しに入ります）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val SHOWN = 50

private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

private fun stampOf(at: Long): String =
    if (at <= 0L) "不明" else FORMAT.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
