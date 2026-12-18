package app.sliptrail.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sliptrail.core.convertMinor
import app.sliptrail.core.formatMoney
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.MAX_PAGES
import app.sliptrail.scan.PageSource
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.scan.Shot
import app.sliptrail.scan.endsOnPages
import app.sliptrail.scan.importFailure
import java.time.YearMonth
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * The expenses of one account, newest first, under a heading for each month. Adding one starts from a
 * photo (scanned in the app, taken in the camera app or chosen, then [onReview] with the new scan's id, or [onPages]
 * with the ids of its pages and the number of images that could not be read, when that is where the source ends) or from nothing ([onAdd]).
 */
@Composable
fun ExpenseListScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    scanner: ReceiptScanner,
    accountId: Long,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onReview: (List<String>) -> Unit,
    onPages: (List<String>, PageSource, Int, Int) -> Unit,
    onReport: () -> Unit,
    notice: String? = null,
    onNoticeShown: () -> Unit = {},
) {
    val account by produceState<Account?>(null, accountId) { value = accounts.get(accountId) }
    val list by remember(accountId) { expenses.observeByAccount(accountId) }.collectAsState(null)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // The note is cleared at once, so that it is not shown again when the list is shown next; the snackbar outlives this effect.
    LaunchedEffect(notice) {
        notice?.let { message ->
            onNoticeShown()
            scope.launch { snackbar.showSnackbar(message) }
        }
    }
    var importing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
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
                    ids.isEmpty() -> snackbar.showSnackbar("Cannot read this image")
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
                if (imported.ids.size == 1) onReview(imported.ids) else onPages(imported.ids, PageSource.PICKER, imported.failed, imported.cut)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbar.showSnackbar(importFailure(e))
            } finally {
                importing = false
            }
        }
    }
    val capture = rememberCapture(
        scanner,
        MAX_PAGES,
        onImages = { source, uris -> startImport(uris.map { listOf(Shot(it)) }, source) },
        onFailed = { message, settings -> scope.launch { snackbar.showFailure(message, settings) } },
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
                    title = { Text(account?.let { "${it.name} (${it.currency})" }.orEmpty()) },
                    navigationIcon = { BackButton(onBack) },
                    actions = { BarTextButton(onClick = onReport) { Text("Report") } },
                )
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(onClick = { if (!importing) adding = true }) { Text("Add expense") }
                DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                    DropdownMenuItem(text = { Text("Scan a receipt") }, onClick = { adding = false; capture.withCamera { multiPage = false; scanning = true } })
                    DropdownMenuItem(text = { Text("Use the camera app") }, onClick = { adding = false; capture.takePhoto() })
                    DropdownMenuItem(text = { Text("Choose a photo") }, onClick = { adding = false; capture.pickPhotos() })
                    DropdownMenuItem(text = { Text("Choose a PDF") }, onClick = { adding = false; capture.pickPdf() })
                    DropdownMenuItem(text = { Text("Enter by hand") }, onClick = { adding = false; onAdd() })
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val current = account
        val shown = list
        when {
            current == null || shown == null -> Unit
            shown.isEmpty() -> Text("No expenses yet.", Modifier.padding(padding).padding(16.dp))
            else -> LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
                for ((month, group) in shown.groupBy { YearMonth.from(it.expense.date) }) {
                    item(key = month.toString()) {
                        Text(
                            formatMonth(month),
                            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    items(group, key = { it.expense.id }) { ExpenseRow(it, current.currency) { onOpen(it.expense.id) } }
                }
            }
        }
    }
}

@Composable
private fun ExpenseRow(details: ExpenseDetails, accountCurrency: String, onClick: () -> Unit) {
    val expense = details.expense
    // What counts in the account's currency: the share of the receipt, which the headline amount shows whole.
    val counted = when {
        expense.currency == accountCurrency -> if (expense.share.isAll) null else expense.share.of(expense.amountMinor)
        else -> expense.rate?.let { convertMinor(expense.amountMinor, expense.currency, accountCurrency, it, expense.share) }
    }
    // The merchant is the title where there is one, and the amount then leads the details.
    val merchant = expense.merchant.takeIf { it.isNotBlank() }
    val line = listOfNotNull(
        merchant?.let { formatMoney(expense.amountMinor, expense.currency) },
        formatDate(expense.date) + expense.time?.let { " ${formatTime(it)}" }.orEmpty(),
        expense.share.takeIf { !it.isAll }?.let { "share $it" },
        details.category?.name,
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
                counted != null -> Text(formatMoney(counted, accountCurrency))
                expense.isRatePending(accountCurrency) -> Text("rate pending", fontStyle = FontStyle.Italic)
                else -> Unit
            }
        },
    ) { Text(merchant ?: formatMoney(expense.amountMinor, expense.currency), maxLines = 1, overflow = TextOverflow.Ellipsis) }
}
