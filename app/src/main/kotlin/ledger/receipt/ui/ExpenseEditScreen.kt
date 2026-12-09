package ledger.receipt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch
import ledger.receipt.data.Account
import ledger.receipt.data.AccountRepository
import ledger.receipt.data.Expense
import ledger.receipt.data.ExpenseEdit
import ledger.receipt.data.ExpenseRepository

private class Loaded(val expense: Expense?)

/** Shows an expense for editing, or an empty form for a new one when [expenseId] is null. */
@Composable
fun ExpenseEditScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    accountId: Long,
    expenseId: Long?,
    onBack: () -> Unit,
) {
    val accountList by accounts.accounts.collectAsState(null)
    val loaded by produceState<Loaded?>(null, expenseId) { value = Loaded(expenseId?.let { expenses.get(it) }) }
    val list = accountList
    val original = loaded
    when {
        list == null || original == null -> Unit
        expenseId != null && original.expense == null -> LaunchedEffect(Unit) { onBack() }
        else -> ExpenseForm(list, original.expense, accountId, expenses, onBack)
    }
}

@Composable
private fun ExpenseForm(
    accounts: List<Account>,
    original: Expense?,
    defaultAccountId: Long,
    repository: ExpenseRepository,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var accountId by rememberSaveable { mutableStateOf(original?.accountId ?: defaultAccountId) }
    var date by rememberSaveable { mutableStateOf(original?.date ?: LocalDate.now()) }
    var time by rememberSaveable { mutableStateOf(original?.time) }
    var amount by rememberSaveable { mutableStateOf(original?.let { amountText(it.amountMinor, it.currency) }.orEmpty()) }
    var currency by rememberSaveable {
        mutableStateOf(original?.currency ?: accounts.first { it.id == defaultAccountId }.currency)
    }
    var comment by rememberSaveable { mutableStateOf(original?.comment.orEmpty()) }
    var rateField by rememberSaveable { mutableStateOf(original?.takeIf { it.rateManual }?.rate?.let(::rateText).orEmpty()) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val account = accounts.first { it.id == accountId }
    val minor = parseMinor(amount, currency)
    val amountInvalid = amount.isNotBlank() && minor == null
    val converts = currency != account.currency
    val typedRate = if (converts) parseRate(rateField) else null
    val rateInvalid = converts && rateField.isNotBlank() && typedRate == null

    fun save() = scope.launch {
        busy = true
        val text = comment.trim()
        if (original == null) {
            repository.add(
                Expense(
                    accountId = account.id, date = date, time = time, amountMinor = minor!!, currency = currency,
                    rate = typedRate, rateManual = typedRate != null, comment = text,
                ),
            )
        } else {
            repository.updateWithRate(ExpenseEdit(original.id, account.id, date, time, minor!!, currency, text), typedRate)
        }
        onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (original == null) "New expense" else "Expense") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    if (original != null) TextButton(enabled = !busy, onClick = { confirmingDelete = true }) { Text("Delete") }
                    TextButton(enabled = minor != null && !rateInvalid && !busy, onClick = { save() }) { Text("Save") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DropdownField("Account", account, accounts, { "${it.name} (${it.currency})" }, { accountId = it.id })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.weight(1f)) { Text(formatDate(date)) }
                OutlinedButton(onClick = { pickingTime = true }, modifier = Modifier.weight(1f)) {
                    Text(time?.let(::formatTime) ?: "No time")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Amount") },
                    singleLine = true,
                    isError = amountInvalid,
                    supportingText = { if (amountInvalid) Text("A positive amount that fits $currency") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                DropdownField("Currency", currency, CURRENCIES, { it }, { currency = it }, Modifier.width(128.dp))
            }
            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Comment") },
                minLines = 2,
            )
            if (converts) {
                OutlinedTextField(
                    value = rateField,
                    onValueChange = { rateField = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Rate: ${account.currency} per $currency (optional)") },
                    singleLine = true,
                    isError = rateInvalid,
                    supportingText = { Text(if (rateInvalid) "A positive number like 1.0710" else "Empty: the ECB rate is looked up") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(rateNote(original, accounts, account, currency, date, minor, typedRate), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (pickingDate) {
        DatePickerDialogFor(date, onPick = { date = it; pickingDate = false }, onDismiss = { pickingDate = false })
    }
    if (pickingTime) {
        TimePickerDialogFor(time, onPick = { time = it; pickingTime = false }, onDismiss = { pickingTime = false })
    }
    if (confirmingDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Delete this expense?") },
            text = { Text("Its photo is deleted too.") },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; scope.launch { repository.delete(original.id); onBack() } }) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") } },
        )
    }
}

/**
 * What the form says about the rate. A saved, fetched rate stays unless the edit changes what it converts, as
 * [ledger.receipt.data.ExpenseDao.update] decides; a typed rate is saved as it stands in the field.
 */
private fun rateNote(
    original: Expense?,
    accounts: List<Account>,
    account: Account,
    currency: String,
    date: LocalDate,
    minor: Long?,
    typedRate: BigDecimal?,
): String {
    val originalAccountCurrency = original?.let { o -> accounts.first { it.id == o.accountId }.currency }
    val keepsRate = original != null && currency == original.currency && account.currency == originalAccountCurrency &&
        (date == original.date || original.rateManual)
    val fetchedRate = original?.takeIf { keepsRate && !it.rateManual }?.rate
    val rate = typedRate ?: fetchedRate
    return when {
        rate != null -> buildString {
            append("1 $currency = ${rateText(rate)} ${account.currency}")
            append(if (typedRate != null) " (typed)" else " (ECB)")
            if (minor != null) append("\n= ${formatMoney(convertMinor(minor, currency, account.currency, rate), account.currency)}")
        }
        original == null || !keepsRate || original.rateManual -> "The rate is looked up after saving."
        else -> "Rate pending: it is looked up while the app is open."
    }
}
