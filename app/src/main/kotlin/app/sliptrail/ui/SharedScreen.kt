package app.sliptrail.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.MAX_PAGES
import app.sliptrail.scan.FileImport
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.scan.importFailure
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * What another app shared, as [files] in the cache, besides [skipped] that could not be taken and [cut] that did not
 * fit: asks which account the receipt goes to, reads the files as its pages, and calls [onImported] with that account and
 * the pages. Leaving with [onBack] throws the files away.
 */
@Composable
fun SharedScreen(
    accounts: AccountRepository,
    scanner: ReceiptScanner,
    files: List<String>,
    skipped: Int,
    cut: Int,
    onImported: (Long, FileImport) -> Unit,
    onBack: () -> Unit,
) {
    val list by accounts.accounts.collectAsState(null)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var importing by remember { mutableStateOf(false) }

    fun import(accountId: Long) {
        scope.launch {
            importing = true
            try {
                onImported(accountId, scanner.importStaged(files, MAX_PAGES))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbar.showSnackbar(importFailure(e).resolve(resources))
            } finally {
                importing = false
            }
        }
    }

    Scaffold(
        topBar = {
            Column {
                LedgerTopAppBar(title = { Text(stringResource(R.string.shared_title)) }, navigationIcon = { BackButton(onBack) })
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val accountList = list
        when {
            accountList == null -> Unit
            accountList.isEmpty() -> Text(stringResource(R.string.shared_no_account), Modifier.padding(padding).padding(16.dp))
            else -> LazyColumn(Modifier.padding(padding)) {
                item {
                    val count = files.size + skipped + cut
                    Text(
                        pluralStringResource(R.plurals.shared_count, count, count),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                items(accountList, key = { it.id }) { account ->
                    ListItem(onClick = { if (!importing) import(account.id) }, supportingContent = { Text(account.currency) }) { Text(account.name) }
                }
            }
        }
    }
}
