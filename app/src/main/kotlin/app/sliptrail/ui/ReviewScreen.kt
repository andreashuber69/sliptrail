package app.sliptrail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.core.parser.ParsedReceipt
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.CategoryRepository
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.NewPage
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.TagRepository
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.scan.Scan
import app.sliptrail.scan.draftOf
import app.sliptrail.scan.gonePages
import app.sliptrail.scan.gonePhotosNote
import app.sliptrail.scan.mergedReading
import app.sliptrail.scan.readingProblem
import app.sliptrail.scan.recordOf
import app.sliptrail.text.joinedText
import kotlin.coroutines.cancellation.CancellationException

/**
 * Reads the scans of [pages], one for each page, then shows the one reading that they make together in the expense form
 * for the user to correct and save. A receipt that can't be read still gets the form, with its photos, to fill in by hand.
 */
@Composable
fun ReviewScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    categories: CategoryRepository,
    tags: TagRepository,
    people: PersonRepository,
    scanner: ReceiptScanner,
    accountId: Long,
    scanned: List<String>,
    onBack: () -> Unit,
) {
    // Scans whose files the cache lost (process death, the sweep) are left out.
    val gone = remember(scanned) { gonePages(scanned, scanner::file) }
    val pages = remember(scanned) { scanned - gone.toSet() }
    val accountList by accounts.accounts.collectAsState(null)
    val result by produceState<Read?>(null, pages) {
        val read = pages.map { id ->
            try {
                Result.success(scanner.read(id).await())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        val parsed = mergedReading(read.map { it.getOrNull()?.parsed })
        value = Read(read, parsed, parsed?.merchant?.let { expenses.storedSpellingOf(it.value) })
    }
    val list = accountList
    val read = result
    if (list == null || read == null) {
        Reading(onBack)
    } else {
        val currency = list.first { it.id == accountId }.currency
        val review = remember(read, currency) {
            val scans = read.pages.map { it.getOrNull() }
            val problem = joinedText(listOfNotNull(gonePhotosNote(gone.size), readingProblem(read.pages.map { page -> page.exceptionOrNull()?.let(::reason) })))
            val newPages = pages.zip(scans) { id, scan -> NewPage(scanner.file(id), scan?.lines) }
            val record = recordOf(scans.map { it?.record })
            Review(newPages, draftOf(read.parsed, currency, read.storedMerchant), record?.first, record?.second ?: 1, problem)
        }
        ExpenseForm(list, null, accountId, expenses, categories, tags, people, onBack, review)
    }
}

/**
 * The scan of each page, or why it failed, what the pages read together, and how an earlier expense spells the merchant
 * that was read, if one does.
 */
private class Read(val pages: List<Result<Scan>>, val parsed: ParsedReceipt?, val storedMerchant: String?)

@Composable
private fun Reading(onBack: () -> Unit) {
    Scaffold(
        topBar = { LedgerTopAppBar(title = { Text(stringResource(R.string.review_title)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Text(stringResource(R.string.review_reading))
        }
    }
}

/** The first line of the failure's message: the OCR service adds a stack trace to its own. */
private fun reason(e: Throwable): String =
    e.message?.lineSequence()?.first()?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
