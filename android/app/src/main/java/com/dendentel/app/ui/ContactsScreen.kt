package com.dendentel.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.dendentel.app.R
import com.dendentel.app.contacts.Contact
import com.dendentel.app.contacts.ContactMerger
import com.dendentel.app.contacts.ContactsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 電話帳一覧（SCR 電話帳一覧の最小版）。読み取りと検索のみ。
 * 行をタップしても発信はしない（発信機能は未実装）。
 */
@Composable
fun ContactsScreen(repository: ContactsRepository) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var askedOnce by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        askedOnce = true
    }

    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        Text(
            text = stringResource(R.string.test_mode_banner),
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.tertiaryContainer)
                .padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (granted) {
            ContactsList(repository)
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(stringResource(if (askedOnce) R.string.permission_denied else R.string.permission_rationale))
                Spacer(Modifier.height(16.dp))
                Button(onClick = { launcher.launch(Manifest.permission.READ_CONTACTS) }) {
                    Text(stringResource(R.string.permission_button))
                }
            }
        }
    }
}

@Composable
private fun ContactsList(repository: ContactsRepository) {
    var contacts by remember { mutableStateOf<List<Contact>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        try {
            contacts = withContext(Dispatchers.IO) { repository.loadContacts() }
        } catch (e: Exception) {
            // 個人情報を含む可能性があるため例外内容は表示・ログ出力しない。
            failed = true
        }
    }

    val all = contacts
    when {
        failed -> Text(stringResource(R.string.load_error), modifier = Modifier.padding(16.dp))
        all == null -> Text("…", modifier = Modifier.padding(16.dp))
        else -> {
            val shown = ContactMerger.filter(all, query)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Text(
                stringResource(R.string.contacts_count, shown.size),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            if (shown.isEmpty()) {
                Text(stringResource(R.string.contacts_empty), modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(shown, key = { it.id }) { contact ->
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(contact.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (contact.phoneNumbers.isEmpty()) stringResource(R.string.no_number)
                                else contact.phoneNumbers.joinToString("\n"),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
