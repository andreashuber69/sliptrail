package app.sliptrail.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.sliptrail.backup.BackupSummary
import app.sliptrail.backup.LedgerBackup
import app.sliptrail.core.backup.BackupException
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saves everything to a ZIP file through the file picker, and brings it back from one. */
@Composable
fun BackupScreen(backup: LedgerBackup, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var busy by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }

    fun perform(task: suspend () -> String) {
        scope.launch {
            busy = true
            val message = try {
                task()
            } catch (e: BackupException) {
                e.message.orEmpty()
            } catch (e: Exception) {
                "Failed: ${e.message}"
            }
            busy = false
            snackbar.showSnackbar(message)
        }
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) perform { saveBackup(context, backup, uri) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform { restoreBackup(context, backup, uri) }
    }
    // The restore must not be left half way, so there is no way out while it runs.
    BackHandler(enabled = busy) {}

    Scaffold(
        topBar = {
            Column {
                LedgerTopAppBar(
                    title = { Text("Backup") },
                    navigationIcon = { BackButton(onBack, enabled = !busy) },
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "A backup is one ZIP file with all accounts, expenses, exchange rates and receipt photos. " +
                    "It holds your receipts as they are, so keep it somewhere safe.",
            )
            Button(
                onClick = { create.launch("sliptrail-${LocalDate.now()}.zip") },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Create backup") }
            OutlinedButton(onClick = { confirming = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Restore from backup")
            }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Restore a backup?") },
            text = { Text("All accounts, expenses and photos on this phone are replaced by those in the backup. Create a backup first if you still need what is here.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    },
                ) { Text("Choose backup") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}

/**
 * Writes the backup into the new document at [uri], and deletes the document if that fails. Runs to the end even if
 * the screen is left, so that a file is never left half written.
 */
private suspend fun saveBackup(context: Context, backup: LedgerBackup, uri: Uri): String = withContext(Dispatchers.IO + NonCancellable) {
    val resolver = context.contentResolver
    try {
        // "wt" truncates: the picker can return an existing file, and the default mode leaves the end of a longer old one.
        val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
        val summary = BufferedOutputStream(stream).use { backup.create(it) }
        val size = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
        "Backup saved: ${describe(summary)}" + size?.let { ", ${Formatter.formatShortFileSize(context, it)}" }.orEmpty()
    } catch (e: Throwable) {
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        throw e
    }
}

/** Reads the whole backup, or none of it: a backup that cannot be restored changes nothing. */
private suspend fun restoreBackup(context: Context, backup: LedgerBackup, uri: Uri): String = withContext(Dispatchers.IO + NonCancellable) {
    val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")
    "Restored ${describe(BufferedInputStream(stream).use { backup.restore(it) })}"
}

private fun describe(summary: BackupSummary): String {
    val photos = if (summary.photos == 1) "1 photo" else "${summary.photos} photos"
    val missing = if (summary.missingPhotos == 0) "" else ", ${summary.missingPhotos} missing"
    return (if (summary.expenses == 1) "1 expense" else "${summary.expenses} expenses") + ", $photos$missing"
}
