package com.dendentel.app.ui.contacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.dendentel.app.di.AppContainer
import com.dendentel.app.ui.nav.Routes
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailScreen(container: AppContainer, nav: NavController, id: Long) {
    val scope = rememberCoroutineScope()
    val cw by container.contactRepository.observeContact(id)
        .collectAsStateWithLifecycle(initialValue = null)
    var showDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("連絡先詳細") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { padding ->
        val contactWith = cw
        if (contactWith == null) {
            Text("読み込み中、または連絡先が見つかりません。", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        val c = contactWith.contact
        Column(
            Modifier.padding(padding).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text((if (c.isFavorite) "★ " else "") + c.displayName, style = MaterialTheme.typography.headlineSmall)
            if (c.phoneticName.isNotBlank()) Text("フリガナ: ${c.phoneticName}")
            if (c.company.isNotBlank()) Text("会社: ${c.company}  ${c.department}")
            if (c.email.isNotBlank()) Text("メール: ${c.email}")
            if (c.address.isNotBlank()) Text("住所: ${c.address}")
            if (c.note.isNotBlank()) Text("メモ: ${c.note}")

            Text("電話番号", style = MaterialTheme.typography.titleMedium)
            if (contactWith.numbers.isEmpty()) {
                Text("(番号なし)")
            } else {
                contactWith.numbers.forEach { n ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${n.label}: ${n.number}")
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { scope.launch { container.contactRepository.setFavorite(c.id, !c.isFavorite) } },
                ) { Text(if (c.isFavorite) "お気に入り解除" else "お気に入り") }
                OutlinedButton(onClick = { nav.navigate(Routes.contactEdit(c.id)) }) { Text("編集") }
            }

            // 発信は未実装（実発信しない）
            OutlinedButton(onClick = { }, enabled = false) { Text("発信（未実装・技術検証待ち）") }

            Button(onClick = { showDelete = true }) { Text("削除") }
        }

        if (showDelete) {
            AlertDialog(
                onDismissRequest = { showDelete = false },
                title = { Text("削除の確認") },
                text = { Text("「${c.displayName}」を削除しますか？") },
                confirmButton = {
                    TextButton(onClick = {
                        showDelete = false
                        scope.launch {
                            container.contactRepository.deleteContact(c)
                            nav.popBackStack()
                        }
                    }) { Text("削除") }
                },
                dismissButton = { TextButton(onClick = { showDelete = false }) { Text("キャンセル") } },
            )
        }
    }
}
