package ledger.receipt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import ledger.receipt.data.Account
import ledger.receipt.data.AccountRepository
import ledger.receipt.data.Expense
import ledger.receipt.data.ExpenseRepository

/** The expenses of one account, newest first, under a heading for each month. */
@Composable
fun ExpenseListScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    accountId: Long,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
) {
    val account by produceState<Account?>(null, accountId) { value = accounts.get(accountId) }
    val list by remember(accountId) { expenses.observeByAccount(accountId) }.collectAsState(null)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(account?.let { "${it.name} (${it.currency})" }.orEmpty()) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = onAdd) { Text("Add expense") } },
    ) { padding ->
        val current = account
        val shown = list
        when {
            current == null || shown == null -> Unit
            shown.isEmpty() -> Text("No expenses yet.", Modifier.padding(padding).padding(16.dp))
            else -> LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
                for ((month, group) in shown.groupBy { YearMonth.from(it.date) }) {
                    item(key = month.toString()) {
                        Text(
                            formatMonth(month),
                            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    items(group, key = { it.id }) { ExpenseRow(it, current.currency) { onOpen(it.id) } }
                }
            }
        }
    }
}

@Composable
private fun ExpenseRow(expense: Expense, accountCurrency: String, onClick: () -> Unit) {
    val converted = expense.rate?.let { convertMinor(expense.amountMinor, expense.currency, accountCurrency, it) }
    val details = listOfNotNull(
        formatDate(expense.date) + expense.time?.let { " ${formatTime(it)}" }.orEmpty(),
        expense.comment.takeIf { it.isNotBlank() },
    )
    ListItem(
        headlineContent = { Text(formatMoney(expense.amountMinor, expense.currency)) },
        supportingContent = { Text(details.joinToString(" · ")) },
        trailingContent = {
            when {
                converted != null -> Text(formatMoney(converted, accountCurrency))
                expense.isRatePending(accountCurrency) -> Text("rate pending", fontStyle = FontStyle.Italic)
                else -> Unit
            }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
