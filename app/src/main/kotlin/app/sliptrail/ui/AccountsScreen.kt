package app.sliptrail.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.backup.BackupReminder
import app.sliptrail.core.backup.backupAge
import app.sliptrail.core.backup.backupDue
import app.sliptrail.core.formatMoney
import app.sliptrail.core.payback.Owed
import app.sliptrail.core.targetCurrencies
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.PaidExpense
import app.sliptrail.data.PersonRepository
import app.sliptrail.text.UiText
import app.sliptrail.text.asString
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen(
    repository: AccountRepository,
    reminder: BackupReminder,
    hasExpenses: Flow<Boolean>,
    paid: Flow<List<PaidExpense>>,
    people: PersonRepository,
    onOpen: (Long) -> Unit,
    onSettings: () -> Unit,
    onBackup: () -> Unit,
) {
    val accounts by repository.accounts.collectAsState(null)
    val lastBackup by reminder.lastBackup.collectAsState()
    val interval by reminder.interval.collectAsState()
    val anyExpense by hasExpenses.collectAsState(false)
    val paidExpenses by paid.collectAsState(emptyList())
    val others by people.others.collectAsState(emptyList())
    val names = remember(others) { others.associate { it.id to it.name } }
    // Worked out as the screen opens, which is when the user comes back from a backup.
    val now = remember { Instant.now() }
    val due = backupDue(now, lastBackup, interval, anyExpense)
    val scope = rememberCoroutineScope()
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var tracking by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = accounts.orEmpty()

    Scaffold(
        topBar = {
            LedgerTopAppBar(
                title = { Text(stringResource(R.string.accounts_title)) },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.accounts_settings)) }
                },
            )
        },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }) { Text(stringResource(R.string.accounts_new)) } },
    ) { padding ->
        if (accounts?.isEmpty() == true) {
            Text(stringResource(R.string.accounts_empty), Modifier.padding(padding).padding(16.dp))
        }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            if (due) {
                item(key = "backup-reminder") {
                    ListItem(
                        onClick = onBackup,
                        supportingContent = { Text(stringResource(R.string.accounts_backup_hint)) },
                    ) { Text(backupAge(now, lastBackup).text().asString()) }
                }
            }
            items(list, key = { it.id }) { account ->
                AccountRow(
                    account,
                    owedIn(account, paidExpenses),
                    names,
                    onOpen = { onOpen(account.id) },
                    onRename = { renaming = account.id },
                    onTrack = { tracking = account.id },
                    onDelete = { deleting = account.id },
                )
            }
        }
    }

    if (creating) {
        AccountDialog(stringResource(R.string.accounts_new), null, onDismiss = { creating = false }) { name, currency ->
            repository.create(name, currency) != null
        }
    }
    list.firstOrNull { it.id == renaming }?.let { account ->
        AccountDialog(stringResource(R.string.accounts_rename), account, onDismiss = { renaming = null }) { name, _ ->
            repository.rename(account.id, name)
        }
    }
    list.firstOrNull { it.id == tracking }?.let { account ->
        TrackingDialog(account, onDismiss = { tracking = null }) { scope.launch { repository.setTracking(account.id, it) } }
    }
    list.firstOrNull { it.id == deleting }?.let { account ->
        DeleteDialog(account.id, repository::expenseCount, { deleteAccountPrompt(account.name, it) }, onDismiss = { deleting = null }) {
            scope.launch { repository.delete(account.id) }
        }
    }
}

/** The title and the body of the confirmation: expenses, which go with their photos, are named only when there are some. */
internal fun deleteAccountPrompt(name: String, expenses: Int): Pair<UiText, UiText?> =
    if (expenses == 0) {
        uiText(R.string.delete_title, name) to null
    } else {
        uiPlural(R.plurals.accounts_delete_title, expenses, name) to uiText(R.string.accounts_delete_body)
    }

@Composable
private fun AccountRow(account: Account, owed: List<Owed>, names: Map<Long, String>, onOpen: () -> Unit, onRename: () -> Unit, onTrack: () -> Unit, onDelete: () -> Unit) {
    val locale = AppLocale.current()
    ListItem(
        onClick = onOpen,
        supportingContent = {
            Column {
                Text(account.currency)
                for (debt in owed) {
                    owedNote(debt.debt, null, names, formatMoney(debt.totalMinor, account.currency, locale))?.let {
                        Text(it.asString(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge.balanced().copy(textAlign = TextAlign.Start))
                        if (debt.pendingCount > 0) Text(stringResource(R.string.list_without_rate, debt.pendingCount))
                    }
                }
            }
        },
        trailingContent = { RowMenu(account.name, onRename, onDelete, onTrack) },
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
    WideAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            DialogBody(spacing = 8.dp) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; taken = false },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                    isError = taken,
                    supportingText = { if (taken) Text(stringResource(R.string.accounts_name_taken)) },
                )
                // An account's currency is fixed: its converted amounts depend on it.
                CurrencyField(currency, { currency = it }, enabled = account == null)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { scope.launch { if (save(name, currency)) onDismiss() else taken = true } },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
