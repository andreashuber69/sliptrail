package ledger.receipt.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.io.Serializable
import ledger.receipt.LedgerApplication
import ledger.receipt.selftest.SelfTestScreen

/** A screen. A [Serializable] route lets the back stack survive rotation and process death. */
sealed interface Route : Serializable {
    data object Accounts : Route

    data class Expenses(val accountId: Long) : Route

    /** [expenseId] is null for a new expense in the account. */
    data class Edit(val accountId: Long, val expenseId: Long?) : Route

    data object SelfTest : Route
}

@Composable
fun LedgerApp(app: LedgerApplication) {
    var stack by rememberSaveable { mutableStateOf<List<Route>>(listOf(Route.Accounts)) }
    val open = { route: Route -> stack = stack + route }
    val back = { stack = stack.dropLast(1) }
    BackHandler(enabled = stack.size > 1, onBack = back)

    when (val route = stack.last()) {
        is Route.Accounts -> AccountsScreen(
            app.accounts,
            onOpen = { open(Route.Expenses(it)) },
            onSelfTest = { open(Route.SelfTest) },
        )
        is Route.Expenses -> ExpenseListScreen(
            app.accounts,
            app.expenses,
            route.accountId,
            onBack = back,
            onOpen = { open(Route.Edit(route.accountId, it)) },
            onAdd = { open(Route.Edit(route.accountId, null)) },
        )
        is Route.Edit -> ExpenseEditScreen(app.accounts, app.expenses, route.accountId, route.expenseId, onBack = back)
        is Route.SelfTest -> SelfTestScreen()
    }
}
