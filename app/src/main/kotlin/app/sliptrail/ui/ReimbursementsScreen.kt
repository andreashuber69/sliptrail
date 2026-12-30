package app.sliptrail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.core.formatMoney
import app.sliptrail.core.payback.Debt
import app.sliptrail.core.payback.Owed
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.Payback
import app.sliptrail.data.Person
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.ReimbursementRepository
import app.sliptrail.data.ReportState
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import app.sliptrail.text.asString
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What is still owed in an account, which [onPayBack] records a payback of, what is not submitted yet, with [onReport] to
 * make the report of it, and the submitted reports, which are marked as paid or rejected, or set back to open. Below
 * them are the paybacks, the latest of which can be deleted. What is paid back can be hidden, which is offered when a
 * report is marked as paid.
 */
@Composable
fun ReimbursementsScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    people: PersonRepository,
    reimbursements: ReimbursementRepository,
    accountId: Long,
    onBack: () -> Unit,
    onReport: () -> Unit,
    onPayBack: (Debt) -> Unit,
) {
    val account by produceState<Account?>(null, accountId) { value = accounts.get(accountId) }
    val details by remember(accountId) { expenses.observeByAccount(accountId) }.collectAsState(null)
    val reports by remember(accountId) { reimbursements.reports(accountId) }.collectAsState(null)
    val paybacks by remember(accountId) { reimbursements.paybacks(accountId) }.collectAsState(null)
    val others by people.others.collectAsState(emptyList())
    val names = remember(others) { others.associate { it.id to it.name } }
    val scope = rememberCoroutineScope()
    val appLocked = LocalAppLocked.current
    // The report that the user is asked about as they mark it as paid.
    var paying by rememberSaveable { mutableStateOf<Long?>(null) }
    // True while the user is asked about hiding what is paid back: of the report [hidingReport], or all of it when null.
    var hiding by rememberSaveable { mutableStateOf(false) }
    var hidingReport by rememberSaveable { mutableStateOf<Long?>(null) }
    // The payback that the user is asked about before it is deleted.
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    // True from a tap until the reports or the paybacks have changed, so that a second tap cannot make a change that no longer fits.
    var changing by remember(reports, paybacks) { mutableStateOf(false) }
    fun change(block: suspend () -> Unit) {
        if (changing) return
        changing = true
        scope.launch { block() }
    }

    Scaffold(
        topBar = {
            LedgerTopAppBar(
                title = { account?.let { Text(stringResource(R.string.reimbursements_title, it.name)) } },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        val current = account ?: return@Scaffold
        val paid = details?.map { it.paid } ?: return@Scaffold
        val lines = reportLines(reports ?: return@Scaffold, paybacks ?: return@Scaffold, paid, current.currency)
        val owed = owedIn(current, paid)
        // Where the user usually pays, what the account owes them stands at the top, and only other debts are listed below.
        val usual = current.tracking == Tracking.USER_PAYS
        val toUser = owed.firstOrNull { it.debt == Debt(null, USER_ID) }
        val listed = if (usual) owed.filter { it !== toUser } else owed
        val canHide = hideable(paid, current.currency).ids.isNotEmpty()
        // Those of a report show with it.
        val own = paybacks.orEmpty().filter { it.reportId == null }
        val canDelete = deletable(own, paid)
        val locale = AppLocale.current()
        val money = { minor: Long -> formatMoney(minor, current.currency, locale) }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (usual) {
                item {
                    Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)) {
                        Text(
                            stringResource(R.string.reimbursements_owes_you, current.name),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(money(toUser?.totalMinor ?: 0), style = MaterialTheme.typography.headlineLarge)
                        PendingNote(toUser?.pendingCount ?: 0)
                    }
                }
            }
            if (!usual || listed.isNotEmpty()) {
                item { Heading(stringResource(R.string.reimbursements_still_owed)) }
                if (listed.isEmpty()) item { Text(stringResource(R.string.reimbursements_nothing_owed), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                items(listed, key = { "debt ${it.debt.from} ${it.debt.to}" }) { DebtCard(current, it, names) { onPayBack(it.debt) } }
            }
            if (usual) {
                item { Heading(stringResource(R.string.report_not_submitted)) }
                item {
                    val next = notSubmitted(paid, current.currency)
                    if (next.count == 0) {
                        Text(stringResource(R.string.report_nothing_to_submit), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    } else {
                        ListItem(
                            supportingContent = {
                                Column {
                                    Text(pluralStringResource(R.plurals.count_expenses, next.count, next.count))
                                    PendingNote(next.pendingCount)
                                }
                            },
                            trailingContent = { OutlinedButton(onClick = onReport) { Text(stringResource(R.string.list_report)) } },
                        ) { Text(money(next.totalMinor)) }
                    }
                }
            }
            if (canHide) {
                item {
                    TextButton(onClick = { hidingReport = null; hiding = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(R.string.reimbursements_hide))
                    }
                }
            }
            if (lines.isNotEmpty()) item { Heading(stringResource(R.string.reimbursements_submitted_reports)) }
            items(lines, key = { it.report.id }) { line ->
                val id = line.report.id
                if (line.report.state == ReportState.OPEN) {
                    OpenReport(current, line, onPaid = { paying = id }, onRejected = { change { reimbursements.reject(id) } })
                } else {
                    ClosedReport(current, line, onReopen = { change { reimbursements.reopen(id) } })
                }
            }
            if (own.isNotEmpty()) item { Heading(stringResource(R.string.reimbursements_paybacks)) }
            items(own, key = { "payback ${it.id}" }) { payback ->
                PaybackRow(current, payback, names, onDelete = { deleting = payback.id }.takeIf { payback.id in canDelete })
            }
        }

        own.firstOrNull { it.id == deleting && it.id in canDelete }?.let { payback ->
            DeletePaybackDialog(
                hidden = paid.any { expense -> expense.expense.hidden && expense.paybacks.any { it.id == payback.id } },
                onDismiss = { deleting = null },
                onDelete = {
                    // Gone at once, so that a second tap cannot delete it again.
                    deleting = null
                    change { reimbursements.deletePayback(payback.id) }
                },
            )
        }

        lines.firstOrNull { it.report.id == paying && it.report.state == ReportState.OPEN }?.let { line ->
            PaidDialog(
                current,
                line,
                others,
                onDismiss = { paying = null },
                onPaid = { date, to ->
                    // Gone at once, so that a second tap cannot pay the report again.
                    paying = null
                    change {
                        reimbursements.pay(line.report.id, date, to)
                        hidingReport = line.report.id
                        hiding = true
                    }
                },
            )
        }

        // Shows once the flows have the expenses as paid back, and goes once they are hidden. After "Paid" it opens on its
        // own, so while the app is locked it waits for the unlock.
        val toHide = hideable(paid, current.currency, hidingReport)
        // A paid report of which nothing can be hidden, as all of it was refused, must not be asked about later.
        if (hiding && nothingToHide(paid, current.currency, hidingReport)) SideEffect { hiding = false }
        if (hiding && toHide.ids.isNotEmpty() && !appLocked) {
            HideDialog(
                current,
                toHide,
                openedItself = hidingReport != null,
                onDismiss = { hiding = false },
                onHide = {
                    hiding = false
                    scope.launch { reimbursements.hide(toHide.ids) }
                },
            )
        }
    }
}

/**
 * Asks before the expenses [toHide] leave the list, as their photos are deleted for good. When it [openedItself] after
 * "Paid", the button that hides them is where that one was, so it waits a moment: the second tap of a double tap must not
 * delete anything.
 */
@Composable
private fun HideDialog(account: Account, toHide: Hideable, openedItself: Boolean, onDismiss: () -> Unit, onHide: () -> Unit) {
    val ready by produceState(!openedItself) {
        delay(1000)
        value = true
    }
    val count = toHide.ids.size
    val total = formatMoney(toHide.sum.totalMinor, account.currency, AppLocale.current())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reimbursements_hide_title)) },
        text = {
            DialogBody(spacing = 12.dp) {
                Text(pluralStringResource(R.plurals.reimbursements_hide_body, count, count, total))
                PendingNote(toHide.sum.pendingCount)
            }
        },
        confirmButton = { TextButton(onClick = onHide, enabled = ready) { Text(stringResource(R.string.reimbursements_hide_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.reimbursements_hide_keep)) } },
    )
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
}

/** Says how many expenses a total leaves out, as their rates are pending; nothing when it has them all. */
@Composable
private fun PendingNote(count: Int) {
    if (count > 0) Text(stringResource(R.string.list_without_rate, count), style = MaterialTheme.typography.bodySmall)
}

/** One debt of the account: who owes whom, the amount and how many expenses it is for, and the way to record a payback. */
@Composable
private fun DebtCard(account: Account, owed: Owed, names: Map<Long, String>, onPayBack: () -> Unit) {
    val title = debtTitle(owed.debt, account.name, names) ?: return
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        // The button goes below the amount where a large font leaves no room beside it.
        FlowRow(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(title.asString(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Text(formatMoney(owed.totalMinor, account.currency, AppLocale.current()), style = MaterialTheme.typography.headlineSmall)
                Text(pluralStringResource(R.plurals.count_expenses, owed.expenses.size, owed.expenses.size), style = MaterialTheme.typography.bodyMedium)
                PendingNote(owed.pendingCount)
            }
            // What the user is owed, they got back; the rest they see paid.
            BrandButton(onClick = onPayBack) {
                Text(stringResource(if (owed.debt.to == USER_ID) R.string.reimbursements_got_back else R.string.reimbursements_pay_back))
            }
        }
    }
}

/** A report that waits for the account: it is marked as paid or as rejected. */
@Composable
private fun OpenReport(account: Account, line: ReportLine, onPaid: () -> Unit, onRejected: () -> Unit) {
    val locale = AppLocale.current()
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text(formatMoney(line.report.totalMinor, account.currency, locale), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.reimbursements_open, formatDate(line.report.date, locale)), style = MaterialTheme.typography.bodyMedium)
            }
            // A payback keeps its total for good, so it needs every rate.
            val ratePending = line.due.pendingCount > 0
            if (ratePending) Text(stringResource(R.string.reimbursements_waits_for_rate), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrandButton(onClick = onPaid, modifier = Modifier.weight(1f), enabled = !ratePending) { Text(stringResource(R.string.reimbursements_mark_paid)) }
                OutlinedButton(onClick = onRejected, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.reimbursements_mark_rejected)) }
            }
        }
    }
}

/** A report that was paid or rejected. Its menu takes that back, unless one of its expenses has gone into a later one. */
@Composable
private fun ClosedReport(account: Account, line: ReportLine, onReopen: () -> Unit) {
    val locale = AppLocale.current()
    val report = line.report
    val submitted = formatDate(report.date, locale)
    var menu by remember { mutableStateOf(false) }
    ListItem(
        supportingContent = {
            Column {
                Text(
                    when {
                        report.state == ReportState.REJECTED -> stringResource(R.string.reimbursements_rejected, submitted)
                        else -> stringResource(R.string.reimbursements_paid, submitted, line.paidOn?.let { formatDate(it, locale) }.orEmpty())
                    },
                )
                if (report.state == ReportState.REJECTED && line.notResubmitted.count > 0) {
                    Text(stringResource(R.string.reimbursements_not_resubmitted, formatMoney(line.notResubmitted.totalMinor, account.currency, locale)))
                    PendingNote(line.notResubmitted.pendingCount)
                }
            }
        },
        trailingContent = if (report.resubmitted) null else {
            {
                Box {
                    OverflowButton(stringResource(R.string.reimbursements_report_options, submitted)) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.reimbursements_reopen)) }, onClick = { menu = false; onReopen() })
                    }
                }
            }
        },
    ) { Text(formatMoney(report.totalMinor, account.currency, locale)) }
}

/** Money that someone got outside a report: how much, when and who gave it. [onDelete] is null while a later one follows it. */
@Composable
private fun PaybackRow(account: Account, payback: Payback, names: Map<Long, String>, onDelete: (() -> Unit)?) {
    val locale = AppLocale.current()
    val date = formatDate(payback.date, locale)
    val note = paybackNote(payback, account.name, names)?.asString()
    var menu by remember { mutableStateOf(false) }
    ListItem(
        supportingContent = { Text(listOfNotNull(date, note).joinToString(" · ")) },
        trailingContent = onDelete?.let {
            {
                Box {
                    OverflowButton(stringResource(R.string.reimbursements_payback_options, date)) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        },
    ) { Text(formatMoney(payback.totalMinor, account.currency, locale)) }
}

/** Asks before a payback is deleted, which makes its expenses owed again; [hidden] ones then show again. */
@Composable
private fun DeletePaybackDialog(hidden: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.payback_delete_title)) },
        text = {
            DialogBody(spacing = 12.dp) {
                Text(stringResource(R.string.payback_delete_body))
                if (hidden) Text(stringResource(R.string.payback_delete_hidden))
            }
        },
        confirmButton = { TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * Asks when the account paid what it owes of the report of [line], and who got the money if someone else paid one of its
 * expenses, the user or one of the [others]; [onPaid] gets the day and that person.
 */
@Composable
private fun PaidDialog(account: Account, line: ReportLine, others: List<Person>, onDismiss: () -> Unit, onPaid: (LocalDate, Long) -> Unit) {
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var to by rememberSaveable { mutableStateOf(USER_ID) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val locale = AppLocale.current()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (line.asksRecipient) R.string.reimbursements_paid_title_other else R.string.reimbursements_paid_title, account.name))
        },
        text = {
            DialogBody(spacing = 12.dp) {
                Text(
                    stringResource(
                        R.string.reimbursements_paid_body,
                        formatMoney(line.due.totalMinor, account.currency, locale),
                        formatDate(line.report.date, locale),
                    ),
                )
                if (line.asksRecipient) {
                    DropdownField(
                        label = stringResource(R.string.reimbursements_paid_to),
                        value = to,
                        options = listOf(USER_ID) + others.map { it.id },
                        text = { id -> if (id == USER_ID) stringResource(R.string.form_paid_by_me) else others.firstOrNull { it.id == id }?.name.orEmpty() },
                        onSelect = { to = it },
                    )
                }
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.reimbursements_paid_on, formatDate(date, locale)))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPaid(date, to) }) { Text(stringResource(R.string.reimbursements_mark_paid)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    if (picking) DatePickerDialogFor(date, onPick = { date = it; picking = false }, onDismiss = { picking = false })
}
