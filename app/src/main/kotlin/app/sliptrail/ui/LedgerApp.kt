package app.sliptrail.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import app.sliptrail.LedgerApplication
import app.sliptrail.selftest.SelfTestScreen
import java.io.Serializable

/** A screen. A [Serializable] route lets the back stack survive rotation and process death. */
sealed interface Route : Serializable {
    data object Accounts : Route

    data class Expenses(val accountId: Long) : Route

    /** [expenseId] is null for a new expense in the account. */
    data class Edit(val accountId: Long, val expenseId: Long?) : Route

    /** A new expense in the account, read from the scan with this id. */
    data class Review(val accountId: Long, val scanId: String) : Route

    /** A PDF report of an account's expenses. */
    data class Report(val accountId: Long) : Route

    /** The settings, from which the backup and the OCR self-test open. */
    data object Settings : Route

    /** The categories of expenses, from the settings. */
    data object Categories : Route

    /** The tags of expenses, from the settings. */
    data object Tags : Route

    /** Backup and restore of everything on the phone. */
    data object Backup : Route

    data object SelfTest : Route
}

@Composable
fun LedgerApp(app: LedgerApplication) {
    var stack by rememberSaveable { mutableStateOf<List<Route>>(listOf(Route.Accounts)) }
    // Keeps the state (scroll position, typed text) of the screens below the top one until they are popped.
    val states = rememberSaveableStateHolder()
    // What the list says when it is shown again, such as that an expense was copied.
    var notice by remember { mutableStateOf<String?>(null) }
    val open = { route: Route -> stack = stack + route }
    val back = {
        val top = stack.last()
        // The scan's file is no longer needed: either the expense has its own copy, or the user gave up.
        if (top is Route.Review) app.scanner.discard(top.scanId)
        states.discard(top)
        stack = stack.dropLast(1)
    }
    BackHandler(enabled = stack.size > 1, onBack = back)

    val route = stack.last()
    states.SaveableStateProvider(route) {
        when (route) {
            is Route.Accounts -> AccountsScreen(app.accounts, onOpen = { open(Route.Expenses(it)) }, onSettings = { open(Route.Settings) })
            is Route.Expenses -> ExpenseListScreen(
                app.accounts,
                app.expenses,
                app.scanner,
                route.accountId,
                onBack = back,
                onOpen = { open(Route.Edit(route.accountId, it)) },
                onAdd = { open(Route.Edit(route.accountId, null)) },
                onReview = { open(Route.Review(route.accountId, it)) },
                onReport = { open(Route.Report(route.accountId)) },
                notice = notice,
                onNoticeShown = { notice = null },
            )
            is Route.Edit -> ExpenseEditScreen(
                app.accounts,
                app.expenses,
                app.categories,
                app.tags,
                route.accountId,
                route.expenseId,
                onBack = back,
                onCopied = { message -> notice = message; back() },
            )
            is Route.Review -> ReviewScreen(app.accounts, app.expenses, app.categories, app.tags, app.scanner, route.accountId, route.scanId, onBack = back)
            is Route.Report -> ReportScreen(app.accounts, app.expenses, route.accountId, onBack = back)
            is Route.Settings -> SettingsScreen(
                app.multiShot,
                onCategories = { open(Route.Categories) },
                onTags = { open(Route.Tags) },
                onBackup = { open(Route.Backup) },
                onSelfTest = { open(Route.SelfTest) },
                onBack = back,
            )
            is Route.Categories -> CategoriesScreen(app.categories, onBack = back)
            is Route.Tags -> TagsScreen(app.tags, onBack = back)
            is Route.Backup -> BackupScreen(app.backup, onBack = back)
            is Route.SelfTest -> SelfTestScreen(onBack = back)
        }
    }
}

/**
 * Forgets what the screen for [key] has kept, so that it starts over the next time it is opened. While the screen is
 * shown, [SaveableStateHolder.removeState] only stops its state from being saved when it goes. A copy that the activity
 * saved on the way, for instance when the app was stopped, stays, and the next call is the one that removes it.
 */
internal fun SaveableStateHolder.discard(key: Any) {
    removeState(key)
    removeState(key)
}
