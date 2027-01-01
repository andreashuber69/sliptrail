package app.sliptrail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.core.formatMoney
import app.sliptrail.core.payback.Debt
import app.sliptrail.core.report.ReportExpense
import app.sliptrail.core.report.convertedMinor
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.ReimbursementRepository
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import app.sliptrail.text.asString
import java.time.LocalDate
import kotlinx.coroutines.launch

/** The payer that stands for the account, as a null that is saved would come back as the default. */
private const val ACCOUNT = 0L

/**
 * Records that somebody gave the money for [debt] of an account: which of its expenses, from whom and when. It starts with
 * all of them, today, and leaves once the payback is recorded or nothing of the debt is left. An expense whose rate is
 * pending cannot be paid back yet, as a payback keeps its total for good.
 */
@Composable
fun PaybackScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    people: PersonRepository,
    reimbursements: ReimbursementRepository,
    accountId: Long,
    debt: Debt,
    onBack: () -> Unit,
) {
    val account by produceState<Account?>(null, accountId) { value = accounts.get(accountId) }
    val details by remember(accountId) { expenses.observeByAccount(accountId) }.collectAsState(null)
    val others by people.others.collectAsState(emptyList())
    val names = remember(others) { others.associate { it.id to it.name } }
    val scope = rememberCoroutineScope()
    var payer by rememberSaveable { mutableStateOf(usualPayer(debt) ?: ACCOUNT) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var unchecked by rememberSaveable { mutableStateOf(arrayListOf<Long>()) }
    // True from a tap until the screen has left, so that a second tap cannot record it twice.
    var recording by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    val leave = { if (!left) { left = true; onBack() } }

    val current = account
    val owed = current?.let { shown -> details?.let { list -> owedIn(shown, list.map { it.paid }).firstOrNull { it.debt == debt } } }
    // Nothing is left to pay back, as when the screen was rebuilt while it recorded.
    if (current != null && details != null && owed == null) SideEffect(leave)

    Scaffold(
        topBar = {
            LedgerTopAppBar(
                title = {
                    if (debt.to == USER_ID) {
                        Text(stringResource(R.string.payback_title_to_you))
                    } else {
                        names[debt.to]?.let { Text(stringResource(R.string.payback_title, it)) }
                    }
                },
                navigationIcon = { BackButton(leave) },
            )
        },
    ) { padding ->
        if (current == null || owed == null) return@Scaffold
        val locale = AppLocale.current()
        val money = { minor: Long -> formatMoney(minor, current.currency, locale) }
        val chosen = owed.expenses.filter { it.convertedMinor(current.currency) != null && it.id !in unchecked }
        val from = payer.takeIf { it != ACCOUNT }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(owed.expenses, key = { it.id }) { expense ->
                CheckRow(expense, current.currency, checked = expense in chosen) { checked ->
                    unchecked = ArrayList(if (checked) unchecked - expense.id else unchecked + expense.id)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.payback_total), fontWeight = FontWeight.Medium)
                        Text(money(chosen.sumOf { it.convertedMinor(current.currency)!! }), fontWeight = FontWeight.Medium)
                    }
                    DropdownField(
                        label = stringResource(R.string.payback_from),
                        value = payer,
                        options = payers(debt, others.map { it.id }).map { it ?: ACCOUNT },
                        text = {
                            when (it) {
                                ACCOUNT -> stringResource(R.string.form_paid_by_account, current.name)
                                USER_ID -> stringResource(R.string.payback_from_own)
                                // Empty only until the people are read.
                                else -> names[it].orEmpty()
                            }
                        },
                        onSelect = { payer = it },
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        afterPayback(debt, from, current.name, names)?.let { Note(it.asString()) }
                        // In a household, the account may also have paid them itself.
                        val payee = names[debt.to]
                        if (current.tracking == Tracking.ACCOUNT_PAYS && debt.byAccount && from == USER_ID && payee != null) {
                            Note(stringResource(R.string.payback_from_account_hint, current.name, payee))
                        }
                    }
                    OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text(formatDate(date, locale)) }
                    BrandButton(
                        onClick = {
                            recording = true
                            scope.launch {
                                reimbursements.payBack(accountId, chosen.map { it.id }, date, from, debt.to)
                                leave()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !recording && chosen.isNotEmpty(),
                    ) { Text(stringResource(R.string.payback_record)) }
                }
            }
        }
    }
    if (picking) DatePickerDialogFor(date, onPick = { date = it; picking = false }, onDismiss = { picking = false })
}

@Composable
private fun Note(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

/** An expense with its share in the account's currency, to take into the payback or leave out; one without its rate stays out. */
@Composable
private fun CheckRow(expense: ReportExpense, currency: String, checked: Boolean, onCheck: (Boolean) -> Unit) {
    val locale = AppLocale.current()
    val amount = expense.convertedMinor(currency)
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked, enabled = amount != null, role = Role.Checkbox, onValueChange = onCheck)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null, enabled = amount != null)
        // The amount goes below the expense where a large font leaves no room beside it.
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 16.dp)) {
                Text(expense.merchant.ifBlank { formatMoney(expense.amountMinor, expense.currency, locale) })
                Text(formatDate(expense.date, locale), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (amount == null) {
                Text(stringResource(R.string.list_rate_pending), fontStyle = FontStyle.Italic)
            } else {
                Text(formatMoney(amount, currency, locale))
            }
        }
    }
}
