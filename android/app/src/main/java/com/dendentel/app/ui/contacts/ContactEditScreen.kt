package com.dendentel.app.ui.contacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dendentel.app.data.entity.Contact
import com.dendentel.app.di.AppContainer
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactEditScreen(container: AppContainer, nav: NavController, id: Long) {
    val scope = rememberCoroutineScope()
    val isNew = id == 0L

    var loaded by remember { mutableStateOf<Contact?>(if (isNew) Contact(displayName = "") else null) }
    var name by remember { mutableStateOf("") }
    var kana by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var department by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var numbers by remember { mutableStateOf("") }

    LaunchedEffect(id) {
        if (!isNew) {
            val detail = container.contactRepository.getContact(id)
            if (detail != null) {
                loaded = detail.contact
                name = detail.contact.displayName
                kana = detail.contact.phoneticName
                company = detail.contact.company
                department = detail.contact.department
                email = detail.contact.email
                address = detail.contact.address
                note = detail.contact.note
                numbers = detail.numbers.joinToString("; ") { it.number }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "連絡先の登録" else "連絡先の編集") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            field("表示名 *", name) { name = it }
            field("フリガナ", kana) { kana = it }
            field("会社", company) { company = it }
            field("部署", department) { department = it }
            field("メール", email) { email = it }
            field("住所", address) { address = it }
            field("メモ", note) { note = it }
            field("電話番号（複数は ; 区切り）", numbers) { numbers = it }

            Button(
                onClick = {
                    val base = loaded ?: Contact(displayName = "")
                    val toSave = base.copy(
                        displayName = name.trim(),
                        phoneticName = kana.trim(),
                        company = company.trim(),
                        department = department.trim(),
                        email = email.trim(),
                        address = address.trim(),
                        note = note.trim(),
                    )
                    if (toSave.displayName.isEmpty()) return@Button
                    val numList = numbers.split(';', '；', '\n').map { it.trim() }.filter { it.isNotEmpty() }
                    scope.launch {
                        container.contactRepository.saveContact(toSave, numList)
                        nav.popBackStack()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存") }
        }
    }
}

@Composable
private fun field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = label != "メモ" && label != "住所",
        modifier = Modifier.fillMaxWidth(),
    )
}
