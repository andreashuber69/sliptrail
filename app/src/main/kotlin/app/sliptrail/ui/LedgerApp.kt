package app.sliptrail.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import app.sliptrail.LedgerApplication
import app.sliptrail.core.payback.Debt
import app.sliptrail.scan.PageSource
import app.sliptrail.scan.goesToReview
import app.sliptrail.selftest.SelfTestScreen
import app.sliptrail.text.UiText
import java.io.Serializable

/** A screen. A [Serializable] route lets the back stack survive rotation and process death. */
sealed interface Route : Serializable {
    data object Accounts : Route

    data class Expenses(val accountId: Long) : Route

    /** [expenseId] is null for a new expense in the account. */
    data class Edit(val accountId: Long, val expenseId: Long?) : Route

    /**
     * The pages of a new receipt, [first] of them so far, from [source]; the screen keeps the pages it adds. [skipped] images
     * could not be read, and [cut] pages of a PDF did not fit.
     */
    data class Pages(val accountId: Long, val first: ArrayList<String>, val source: PageSource, val skipped: Int = 0, val cut: Int = 0) : Route

    /** Files from another app's Share menu, [files] staged in the cache ([skipped] could not be taken, [cut] did not fit), waiting for the account they go to. */
    data class Shared(val files: ArrayList<String>, val skipped: Int, val cut: Int) : Route

    /** A new expense in the account, read from the scans with these ids, one for each of its pages. */
    data class Review(val accountId: Long, val pages: ArrayList<String>) : Route

    /** A PDF or CSV report of an account's expenses. */
    data class Report(val accountId: Long) : Route

    /** What an account that tracks reimbursements still owes, and its submitted reports. */
    data class Reimbursements(val accountId: Long) : Route

    /** Recording a payback of what the person [toId] is owed in an account by the person [fromId], or by the account when that is null. */
    data class Payback(val accountId: Long, val fromId: Long?, val toId: Long) : Route

    /** The settings, from which the backup and the OCR self-test open. */
    data object Settings : Route

    /** The categories of expenses, from the settings. */
    data object Categories : Route

    /** The tags of expenses, from the settings. */
    data object Tags : Route

    /** The people who pay with their own money, from the settings. */
    data object People : Route

    /** Backup and restore of everything on the phone. */
    data object Backup : Route

    data object SelfTest : Route
}

@Composable
fun LedgerApp(app: LedgerApplication) {
    var stack by rememberSaveable { mutableStateOf<List<Route>>(listOf(Route.Accounts)) }
    // Keeps the state (scroll position, typed text) of the screens below the top one until they are popped.
    val states = rememberSaveableStateHolder()
    // Files that another app shared come in as the top screen, whatever was open, which keeps its state below. They wait
    // while the backup screen is open, as a restore must not be cut short by a screen that covers it.
    val staged by app.shares.staged.collectAsState()
    val waiting = stack.last() is Route.Backup
    LaunchedEffect(staged, waiting) {
        staged?.takeIf { !waiting }?.let {
            app.shares.taken()
            stack = stack + Route.Shared(ArrayList(it.ids), it.skipped, it.cut)
        }
    }
    // What the list says when it is shown again, such as that an expense was copied.
    var notice by remember { mutableStateOf<UiText?>(null) }
    val open = { route: Route ->
        // The backup screen starts with empty password fields, whatever was typed into them before.
        if (route is Route.Backup) app.backupRunner.typed.forget()
        stack = stack + route
    }
    val back = {
        val top = stack.last()
        // The scans' files are no longer needed: either the expense has its own copies, or the user gave up.
        if (top is Route.Review) top.pages.forEach(app.scanner::discard)
        if (top is Route.Shared) app.scanner.discardStaged(top.files)
        if (top is Route.Backup) app.backupRunner.typed.forget()
        states.discard(top)
        stack = stack.dropLast(1)
    }
    // The pages go on to the review, which discards them: the screen below is forgotten but the scans are not.
    val replace = { route: Route ->
        states.discard(stack.last())
        stack = stack.dropLast(1) + route
    }
    BackHandler(enabled = stack.size > 1, onBack = back)

    val route = stack.last()
    states.SaveableStateProvider(route) {
        when (route) {
            is Route.Accounts -> AccountsScreen(
                app.accounts,
                app.backupReminder,
                app.expenses.anyExpense,
                app.reimbursements.paid,
                app.people,
                onOpen = { open(Route.Expenses(it)) },
                onSettings = { open(Route.Settings) },
                onBackup = { open(Route.Backup) },
            )
            is Route.Expenses -> ExpenseListScreen(
                app.accounts,
                app.expenses,
                app.people,
                app.reimbursements,
                app.scanner,
                route.accountId,
                onBack = back,
                onOpen = { open(Route.Edit(route.accountId, it)) },
                onAdd = { open(Route.Edit(route.accountId, null)) },
                onReview = { open(Route.Review(route.accountId, ArrayList(it))) },
                onPages = { pages, source, skipped, cut -> open(Route.Pages(route.accountId, ArrayList(pages), source, skipped, cut)) },
                onReport = { open(Route.Report(route.accountId)) },
                onReimbursements = { open(Route.Reimbursements(route.accountId)) },
                notice = notice,
                onNoticeShown = { notice = null },
            )
            is Route.Edit -> ExpenseEditScreen(
                app.accounts,
                app.expenses,
                app.categories,
                app.tags,
                app.people,
                app.reimbursements,
                route.accountId,
                route.expenseId,
                onBack = back,
                onCopied = { message -> notice = message; back() },
            )
            is Route.Pages -> PagesScreen(
                app.scanner,
                route.first,
                route.source,
                route.skipped,
                route.cut,
                onDone = { replace(Route.Review(route.accountId, ArrayList(it))) },
                onBack = back,
            )
            is Route.Shared -> SharedScreen(
                app.accounts,
                app.scanner,
                route.files,
                route.skipped,
                route.cut,
                onImported = { accountId, imported ->
                    val pages = ArrayList(imported.ids)
                    val failed = imported.failed + route.skipped
                    val cut = imported.cut + route.cut
                    replace(if (goesToReview(pages.size, failed, cut)) Route.Review(accountId, pages) else Route.Pages(accountId, pages, PageSource.PICKER, failed, cut))
                    // Not before: a screen that was turned away mid-import still has the files to import again.
                    app.scanner.discardStaged(route.files)
                },
                onBack = back,
            )
            is Route.Review -> ReviewScreen(app.accounts, app.expenses, app.categories, app.tags, app.people, app.scanner, route.accountId, route.pages, onBack = back)
            is Route.Report -> ReportScreen(app.accounts, app.expenses, app.people, app.reimbursements, route.accountId, onBack = back)
            is Route.Reimbursements -> ReimbursementsScreen(
                app.accounts,
                app.expenses,
                app.people,
                app.reimbursements,
                route.accountId,
                onBack = back,
                onReport = { open(Route.Report(route.accountId)) },
                onPayBack = { open(Route.Payback(route.accountId, it.from, it.to)) },
            )
            is Route.Payback -> PaybackScreen(app.accounts, app.expenses, app.people, app.reimbursements, route.accountId, Debt(route.fromId, route.toId), onBack = back)
            is Route.Settings -> SettingsScreen(
                app.accounts,
                app.people,
                app.multiShot,
                app.screenshots,
                app.lock,
                onCategories = { open(Route.Categories) },
                onTags = { open(Route.Tags) },
                onPeople = { open(Route.People) },
                onBackup = { open(Route.Backup) },
                onSelfTest = { open(Route.SelfTest) },
                onBack = back,
            )
            is Route.Categories -> CategoriesScreen(app.categories, onBack = back)
            is Route.Tags -> TagsScreen(app.tags, onBack = back)
            is Route.People -> PeopleScreen(app.people, onBack = back)
            is Route.Backup -> BackupScreen(app.backup, app.backupReminder, app.backupRunner, onBack = back)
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
