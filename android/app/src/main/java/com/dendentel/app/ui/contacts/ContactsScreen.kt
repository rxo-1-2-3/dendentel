package com.dendentel.app.ui.contacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.dendentel.app.di.AppContainer
import com.dendentel.app.ui.nav.Routes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(container: AppContainer, nav: NavController) {
    var query by remember { mutableStateOf("") }
    val flow = remember(query) { container.contactRepository.observeContacts(query) }
    val contacts by flow.collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = { TopAppBar(title = { Text("電話帳 (${contacts.size})") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { nav.navigate(Routes.contactEdit(0)) }) {
                Icon(Icons.Filled.Add, contentDescription = "連絡先を追加")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("名前・フリガナ・会社・番号で検索") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
            if (contacts.isEmpty()) {
                Text("連絡先がありません。右下＋から追加できます。", Modifier.padding(16.dp))
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(contacts, key = { it.contact.id }) { cw ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { nav.navigate(Routes.contactDetail(cw.contact.id)) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                (if (cw.contact.isFavorite) "★ " else "") + cw.contact.displayName,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val sub = cw.numbers.firstOrNull()?.number ?: "(番号なし)"
                            Text(sub, style = MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
