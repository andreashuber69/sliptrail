package app.sliptrail.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.core.convertMinor
import app.sliptrail.core.formatMoney
import app.sliptrail.core.payback.Owed
import app.sliptrail.core.search.ExpenseFilter
import app.sliptrail.core.search.Reimbursement
import app.sliptrail.core.search.SearchResult
import app.sliptrail.core.search.SearchableExpense
import app.sliptrail.core.search.search
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.MAX_PAGES
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.ReimbursementRepository
import app.sliptrail.data.Tracking
import app.sliptrail.data.toReportExpense
import app.sliptrail.scan.PageSource
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.scan.Shot
import app.sliptrail.scan.endsOnPages
import app.sliptrail.scan.goesToReview
import app.sliptrail.scan.importFailure
import app.sliptrail.text.UiText
import app.sliptrail.text.asString
import java.time.YearMonth
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * The expenses of one account, newest first, under a heading for each month, narrowed by a search field and the filters
 * of [FilterDialog]; the number and the total of what is shown stand above them, and the choice stays while an expense is
 * open. Adding one starts from a
 * photo (scanned in the app, taken in the camera app or chosen, then [onReview] with the new scan's id, or [onPages]
 * with the ids of its pages and the number of images that could not be read, when that is where the source ends) or from nothing ([onAdd]).
 */
@Composable
fun ExpenseListScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    people: PersonRepository,
    reimbursements: ReimbursementRepository,
    scanner: ReceiptScanner,
    accountId: Long,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onReview: (List<String>) -> Unit,
    onPages: (List<String>, PageSource, Int, Int) -> Unit,
    onReport: () -> Unit,
    onReimbursements: () -> Unit,
    notice: UiText? = null,
    onNoticeShown: () -> Unit = {},
) {
    val account by produceState<Account?>(null, accountId) { value = accounts.get(accountId) }
    val list by remember(accountId) { expenses.observeByAccount(accountId) }.collectAsState(null)
    val reports by remember(accountId) { reimbursements.reports(accountId) }.collectAsState(emptyList())
    val paybacks by remember(accountId) { reimbursements.paybacks(accountId) }.collectAsState(emptyList())
    val others by people.others.collectAsState(emptyList())
    val names = remember(others) { others.associate { it.id to it.name } }
    val scope = rememberCoroutineScope()
    val locale = AppLocale.current()
    val snackbar = remember { SnackbarHostState() }
    // The note is cleared at once, so that it is not shown again when the list is shown next; the snackbar outlives this effect.
    val noticeText = notice?.asString()
    val cannotRead = stringResource(R.string.list_cannot_read_image)
    val resources = LocalResources.current
    LaunchedEffect(notice) {
        noticeText?.let { message ->
            onNoticeShown()
            scope.launch { snackbar.showSnackbar(message) }
        }
    }
    var importing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    // The search and the filters are kept as long as the account's list is open, also while an expense is.
    var chosen by rememberSaveable { mutableStateOf(ExpenseFilter()) }
    var filtering by rememberSaveable { mutableStateOf(false) }
    val tracking = account?.tracking ?: Tracking.OFF
    // With tracking off, nothing is hidden, no expense has a state and nobody is owed.
    val searchable = remember(list, tracking) {
        list.orEmpty().map { details ->
            val paid = details.paid.takeIf { tracking != Tracking.OFF }
            SearchableExpense(details.toReportExpense(), paid?.reimbursement, paid?.debt?.to)
        }
    }
    val choices = remember(list, tracking, names) { filterChoices(list.orEmpty(), tracking, names) }
    // A category, tag, currency, reimbursement or person that no expense has any more is no filter, so that what is shown matches what the dialog shows.
    val filter = chosen.copy(
        category = chosen.category?.takeIf { it in choices.categories },
        tag = chosen.tag?.takeIf { it in choices.tags },
        currency = chosen.currency?.takeIf { it in choices.currencies },
        reimbursement = chosen.reimbursement?.takeIf { it in choices.reimbursements },
        owedTo = chosen.owedTo?.takeIf { it in choices.owedTo },
    )
    val currency = account?.currency
    val result = remember(searchable, filter, currency) { currency?.let { search(searchable, filter, it) } }
    val byId = remember(list) { list.orEmpty().associateBy { it.expense.id } }
    var scanning by rememberSaveable { mutableStateOf(false) }
    // The in-app camera's Multi-page switch, off for every new scan.
    var multiPage by rememberSaveable { mutableStateOf(false) }
    // [pages] are the shots of each page; the Pages screen follows when [source] ends there.
    val startImport = { pages: List<List<Shot>>, source: PageSource ->
        scope.launch {
            importing = true
            try {
                val imported = scanner.importPages(pages)
                val ids = imported.ids
                when {
                    ids.isEmpty() -> snackbar.showSnackbar(cannotRead)
                    endsOnPages(source, pages.size, multiPage) -> onPages(ids, source, imported.failed, 0)
                    else -> onReview(ids)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                importing = false
            }
        }
    }
    // A PDF of several pages ends on the Pages screen, whose Add photo then picks photos; one page goes to the review.
    val startPdf: (Uri) -> Unit = { pdf ->
        scope.launch {
            importing = true
            try {
                val imported = scanner.importPdf(pdf, MAX_PAGES)
                if (goesToReview(imported.ids.size, imported.failed, imported.cut)) onReview(imported.ids) else onPages(imported.ids, PageSource.PICKER, imported.failed, imported.cut)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbar.showSnackbar(importFailure(e).resolve(resources))
            } finally {
                importing = false
            }
        }
    }
    val capture = rememberCapture(
        scanner,
        MAX_PAGES,
        onImages = { source, uris -> startImport(uris.map { listOf(Shot(it)) }, source) },
        onFailed = { message, settings -> scope.launch { snackbar.showFailure(message, resources, settings) } },
        onPdf = startPdf,
    )

    if (scanning) {
        BackHandler { scanning = false }
        CameraScreen(
            multiShot = scanner.multiShot,
            newCapture = scanner::newCapture,
            onShots = { shots ->
                scanning = false
                startImport(listOf(shots), PageSource.IN_APP)
            },
            onBack = { scanning = false },
            multiPage = multiPage,
            onMultiPage = { multiPage = it },
        )
        return
    }

    Scaffold(
        topBar = {
            Column {
                LedgerTopAppBar(
                    title = { Text(account?.let { stringResource(R.string.field_account_name_currency, it.name, it.currency) }.orEmpty()) },
                    navigationIcon = { BackButton(onBack) },
                    actions = { BarTextButton(onClick = onReport) { Text(stringResource(R.string.list_report)) } },
                )
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(onClick = { if (!importing) adding = true }) { Text(stringResource(R.string.list_add)) }
                DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                    MenuItem(stringResource(R.string.list_scan), onClick = { adding = false; capture.withCamera { multiPage = false; scanning = true } })
                    MenuItem(stringResource(R.string.list_camera_app), onClick = { adding = false; capture.takePhoto() })
                    MenuItem(stringResource(R.string.list_choose_photo), onClick = { adding = false; capture.pickPhotos() })
                    MenuItem(stringResource(R.string.list_choose_pdf), onClick = { adding = false; capture.pickPdf() })
                    MenuItem(stringResource(R.string.list_enter_by_hand), onClick = { adding = false; onAdd() })
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val current = account
        val shown = list
        // The way to the Reimbursements screen, once it has something to show. Submitted reports and paybacks stay when their
        // expenses go, and hiding what is paid back is only there.
        val reimbursementsLine = @Composable {
            if (current != null && shown != null && current.tracking != Tracking.OFF) {
                val owed = owedIn(current, shown.map { it.paid })
                if (owed.isNotEmpty() || reports.isNotEmpty() || paybacks.isNotEmpty()) ReimbursementsLine(current, owed, names, onReimbursements)
            }
        }
        when {
            current == null || shown == null || result == null -> Unit
            shown.isEmpty() -> Column(Modifier.padding(padding)) {
                reimbursementsLine()
                Text(stringResource(R.string.list_empty), Modifier.padding(16.dp))
            }
            else -> Column(Modifier.padding(padding)) {
                SearchAndFilter(filter, { chosen = it }, onFilter = { filtering = true })
                // What the filters narrow: the hidden expenses if they ask for those, else all the others.
                val all = searchable.count { (it.reimbursement == Reimbursement.HIDDEN) == (filter.reimbursement == Reimbursement.HIDDEN) }
                Summary(result, all, current.currency)
                reimbursementsLine()
                val rows = remember(result, byId) { result.expenses.map { byId.getValue(it.id) } }
                if (rows.isEmpty()) {
                    // Without a search or a filter, nothing shows only while every expense is hidden.
                    val narrowed = filter != ExpenseFilter()
                    Text(stringResource(if (narrowed) R.string.list_no_match else R.string.list_all_hidden), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    if (narrowed) {
                        TextButton(onClick = { chosen = ExpenseFilter() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.list_clear_filters)) }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 88.dp)) {
                        for ((month, group) in rows.groupBy { YearMonth.from(it.expense.date) }) {
                            item(key = month.toString()) {
                                Text(
                                    formatMonth(month, locale),
                                    Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            items(group, key = { it.expense.id }) { ExpenseRow(it, current, names) { onOpen(it.expense.id) } }
                        }
                    }
                }
            }
        }
    }

    if (filtering && currency != null) FilterDialog(filter, currency, choices, names, onChange = { chosen = it }, onDismiss = { filtering = false })
}

/** What is owed in [account], above its expenses; it opens the Reimbursements screen. With nothing owed, it says so. */
@Composable
private fun ReimbursementsLine(account: Account, owed: List<Owed>, names: Map<Long, String>, onClick: () -> Unit) {
    val locale = AppLocale.current()
    val money = { minor: Long -> formatMoney(minor, account.currency, locale) }
    Card(onClick, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (owed.isEmpty()) {
                    // A household owes several people, so it does not name the user alone.
                    val nothing = if (account.tracking == Tracking.USER_PAYS) {
                        stringResource(R.string.list_owes_you, account.name, money(0))
                    } else {
                        stringResource(R.string.reimbursements_nothing_owed)
                    }
                    OwedLine(nothing, pendingCount = 0)
                }
                for (debt in owed) {
                    owedNote(debt.debt, account.name, names, money(debt.totalMinor))?.let { OwedLine(it.asString(), debt.pendingCount) }
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A line of [ReimbursementsLine], with how many expenses its amount leaves out, as their rates are pending. */
@Composable
private fun OwedLine(text: String, pendingCount: Int) {
    Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge.balanced().copy(textAlign = TextAlign.Start))
    if (pendingCount > 0) Text(stringResource(R.string.list_without_rate, pendingCount), style = MaterialTheme.typography.bodySmall)
}

/** The search field, with the button of the filters: it shows how many are set. */
@Composable
private fun SearchAndFilter(filter: ExpenseFilter, onChange: (ExpenseFilter) -> Unit, onFilter: () -> Unit) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = filter.query,
            onValueChange = { onChange(filter.copy(query = it)) },
            modifier = Modifier.weight(1f),
            placeholder = { Text(stringResource(R.string.list_search), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { onChange(filter.copy(query = "")) }) { Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.list_search_clear)) }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        BrandFilterChip(selected = filter.count > 0, onClick = onFilter, label = { Text(if (filter.count == 0) stringResource(R.string.list_filter) else stringResource(R.string.list_filter_count, filter.count)) })
    }
}

/** How many expenses are shown, out of how many [all], and what they add up to, as the report counts it. */
@Composable
private fun Summary(result: SearchResult, all: Int, accountCurrency: String) {
    val count = result.expenses.size
    val locale = AppLocale.current()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        // The total goes below the count where a large font leaves no room beside it.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // The form of the noun follows the number of all the expenses, which the count of those shown is "of".
            Text(
                if (count == all) pluralStringResource(R.plurals.count_expenses, all, all) else pluralStringResource(R.plurals.list_count_of, all, all, count),
                Modifier.padding(end = 16.dp),
                style = MaterialTheme.typography.titleSmall,
            )
            if (count > 0) Text(stringResource(R.string.list_total, formatMoney(result.totalMinor, accountCurrency, locale)), style = MaterialTheme.typography.titleSmall)
        }
        if (result.pendingCount > 0) Text(stringResource(R.string.list_without_rate, result.pendingCount), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ExpenseRow(details: ExpenseDetails, account: Account, names: Map<Long, String>, onClick: () -> Unit) {
    val expense = details.expense
    val accountCurrency = account.currency
    // What counts in the account's currency: the share of the receipt, which the headline amount shows whole.
    val counted = when {
        expense.currency == accountCurrency -> if (expense.share.isAll) null else expense.share.of(expense.amountMinor)
        else -> expense.rate?.let { convertMinor(expense.amountMinor, expense.currency, accountCurrency, it, expense.share) }
    }
    // The merchant is the title where there is one, and the amount then leads the details.
    val merchant = expense.merchant.takeIf { it.isNotBlank() }
    val locale = AppLocale.current()
    val line = listOfNotNull(
        merchant?.let { formatMoney(expense.amountMinor, expense.currency, locale) },
        formatDate(expense.date, locale) + expense.time?.let { " ${formatTime(it, locale)}" }.orEmpty(),
        expense.share.takeIf { !it.isAll }?.let { stringResource(R.string.list_share, it.toString()) },
        details.category?.name,
        paidByNote(account, expense.paidById, names)?.asString(),
        stringResource(R.string.list_not_reimbursed).takeIf { account.tracking != Tracking.OFF && expense.notReimbursed },
    )
    ListItem(
        onClick = onClick,
        supportingContent = {
            Column {
                Text(line.joinToString(" · "))
                if (details.tags.isNotEmpty()) Text(details.tags.joinToString(", ") { it.name }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // The list is the overview: one line of the comment, all of it on the edit screen.
                if (expense.comment.isNotBlank()) {
                    Text(expense.comment.lines().joinToString(" "), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        trailingContent = {
            when {
                counted != null -> Text(formatMoney(counted, accountCurrency, locale))
                expense.isRatePending(accountCurrency) -> Text(stringResource(R.string.list_rate_pending), fontStyle = FontStyle.Italic)
                else -> Unit
            }
        },
    ) { Text(merchant ?: formatMoney(expense.amountMinor, expense.currency, locale), maxLines = 1, overflow = TextOverflow.Ellipsis) }
}
