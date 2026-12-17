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
import androidx.compose.ui.unit.dp
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.CategoryRepository
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.TagRepository
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.scan.Scan
import app.sliptrail.scan.draftOf
import kotlin.coroutines.cancellation.CancellationException

/**
 * Reads scan [scanId], then shows what it found in the expense form for the user to correct and save.
 * A receipt that can't be read still gets the form, with its photo, to fill in by hand.
 */
@Composable
fun ReviewScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    categories: CategoryRepository,
    tags: TagRepository,
    scanner: ReceiptScanner,
    accountId: Long,
    scanId: String,
    onBack: () -> Unit,
) {
    val accountList by accounts.accounts.collectAsState(null)
    val result by produceState<Result<Scan>?>(null, scanId) {
        value = try {
            Result.success(scanner.read(scanId).await())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val list = accountList
    val read = result
    if (list == null || read == null) {
        Reading(onBack)
    } else {
        val currency = list.first { it.id == accountId }.currency
        val review = remember(read, currency) {
            val scan = read.getOrNull()
            val problem = read.exceptionOrNull()?.let { "The receipt could not be read: ${reason(it)}. Fill in the fields yourself." }
            Review(scanner.file(scanId), draftOf(scan?.parsed, currency), scan?.lines, scan?.record, problem)
        }
        ExpenseForm(list, null, accountId, expenses, categories, tags, onBack, review)
    }
}

@Composable
private fun Reading(onBack: () -> Unit) {
    Scaffold(
        topBar = { LedgerTopAppBar(title = { Text("Review receipt") }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Text("Reading the receipt…")
        }
    }
}

/** The first line of the failure's message: the OCR service adds a stack trace to its own. */
private fun reason(e: Throwable): String =
    e.message?.lineSequence()?.first()?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
