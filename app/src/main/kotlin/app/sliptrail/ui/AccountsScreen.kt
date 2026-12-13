package app.sliptrail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.sliptrail.core.targetCurrencies
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.ocr.isOcrHelperInstalled
import app.sliptrail.ocr.ocrHelperUninstallIntent
import app.sliptrail.scan.MultiShot
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen(repository: AccountRepository, multiShot: MultiShot, onOpen: (Long) -> Unit, onBackup: () -> Unit, onSelfTest: () -> Unit) {
    val accounts by repository.accounts.collectAsState(null)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    // Looked up whenever the menu opens, because the helper can be uninstalled in Android's settings too.
    var helperInstalled by remember { mutableStateOf(false) }
    var removingHelper by rememberSaveable { mutableStateOf(false) }
    var settingShots by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = accounts.orEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Accounts") },
                actions = {
                    TextButton(onClick = onBackup) { Text("Backup") }
                    Box {
                        OverflowButton("More options") { helperInstalled = isOcrHelperInstalled(context); menu = true }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Photos per scan") }, onClick = { menu = false; settingShots = true })
                            DropdownMenuItem(text = { Text("OCR self-test") }, onClick = { menu = false; onSelfTest() })
                            if (helperInstalled) {
                                DropdownMenuItem(text = { Text("Remove OCR helper") }, onClick = { menu = false; removingHelper = true })
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }) { Text("New account") } },
    ) { padding ->
        if (accounts?.isEmpty() == true) {
            Text(
                "No accounts yet. Add one for each wallet or card: its expenses are converted to its currency.",
                Modifier.padding(padding).padding(16.dp),
            )
        }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            items(list, key = { it.id }) { account ->
                AccountRow(
                    account,
                    onOpen = { onOpen(account.id) },
                    onRename = { renaming = account.id },
                    onDelete = { deleting = account.id },
                )
            }
        }
    }

    if (settingShots) MultiShotDialog(multiShot, onDismiss = { settingShots = false })
    if (removingHelper) {
        AlertDialog(
            onDismissRequest = { removingHelper = false },
            title = { Text("Remove the OCR helper?") },
            text = {
                Text(
                    "The OCR helper app reads the text on your receipts. Without it, scanning stops working until you " +
                        "install it again. Your saved expenses and photos are not affected. Uninstalling SlipTrail " +
                        "leaves the helper behind, so remove it here first. Android asks you to confirm.",
                )
            },
            confirmButton = {
                TextButton(onClick = { removingHelper = false; context.startActivity(ocrHelperUninstallIntent()) }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removingHelper = false }) { Text("Cancel") } },
        )
    }
    if (creating) {
        AccountDialog("New account", null, onDismiss = { creating = false }) { name, currency ->
            repository.create(name, currency) != null
        }
    }
    list.firstOrNull { it.id == renaming }?.let { account ->
        AccountDialog("Rename account", account, onDismiss = { renaming = null }) { name, _ ->
            repository.rename(account.id, name)
        }
    }
    list.firstOrNull { it.id == deleting }?.let { account ->
        val count by produceState<Int?>(null, account.id) { value = repository.expenseCount(account.id) }
        val (title, body) = deleteAccountPrompt(account.name, count ?: 0)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(title) },
            text = body?.let { { Text(it) } },
            confirmButton = {
                TextButton(enabled = count != null, onClick = { deleting = null; scope.launch { repository.delete(account.id) } }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/** The title and the body of the confirmation: expenses, which go with their photos, are named only when there are some. */
internal fun deleteAccountPrompt(name: String, expenses: Int): Pair<String, String?> =
    if (expenses == 0) {
        "Delete $name?" to null
    } else {
        "Delete $name and its ${if (expenses == 1) "1 expense" else "$expenses expenses"}?" to
            "The receipt photos are deleted too. This can't be undone, so make a backup first if you may need them again."
    }

@Composable
private fun AccountRow(account: Account, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        onClick = onOpen,
        supportingContent = { Text(account.currency) },
        trailingContent = {
            Box {
                OverflowButton("Options for ${account.name}") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        },
    ) { Text(account.name) }
}

/**
 * Asks for the name of [account], or of a new account when it is null, and for the currency of a new one.
 * [save] returns false when another account has the name.
 */
@Composable
private fun AccountDialog(title: String, account: Account?, onDismiss: () -> Unit, save: suspend (String, String) -> Boolean) {
    var name by rememberSaveable { mutableStateOf(account?.name.orEmpty()) }
    var currency by rememberSaveable { mutableStateOf(account?.currency ?: targetCurrencies.first()) }
    var taken by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; taken = false },
                    label = { Text("Name") },
                    singleLine = true,
                    isError = taken,
                    supportingText = { if (taken) Text("Another account has this name") },
                )
                // An account's currency is fixed: its converted amounts depend on it.
                CurrencyField(currency, { currency = it }, enabled = account == null)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { scope.launch { if (save(name, currency)) onDismiss() else taken = true } },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
