package app.sliptrail.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.backup.BackupReminder
import app.sliptrail.backup.BackupSummary
import app.sliptrail.backup.LedgerBackup
import app.sliptrail.core.backup.BackupException
import app.sliptrail.core.backup.BackupProblem
import app.sliptrail.core.backup.PasswordRequiredException
import app.sliptrail.core.backup.PasswordStrength
import app.sliptrail.core.backup.ReminderInterval
import app.sliptrail.core.backup.WrongPasswordException
import app.sliptrail.core.backup.passwordStrength
import app.sliptrail.text.UiText
import app.sliptrail.text.asString
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saves everything to a ZIP file through the file picker, with a password if asked to, and brings it back from one. */
@Composable
fun BackupScreen(backup: LedgerBackup, reminder: BackupReminder, onBack: () -> Unit) {
    val context = LocalContext.current
    val locale = AppLocale.current()
    val lastBackup by reminder.lastBackup.collectAsState()
    val interval by reminder.interval.collectAsState()
    val scope = rememberCoroutineScope()
    val appLocked = LocalAppLocked.current
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var busy by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var protect by rememberSaveable { mutableStateOf(false) }
    // Passwords are not saved with the screen's state, so they are gone when the process is.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    // The encrypted backup that waits for its password, and what was typed for it.
    var locked by rememberSaveable { mutableStateOf<Uri?>(null) }
    var unlockWith by remember { mutableStateOf("") }
    var wrongPassword by remember { mutableStateOf(false) }

    // A task that ends with a message ends what it was doing; one that returns null goes on, in the dialog.
    fun perform(task: suspend () -> UiText?) {
        scope.launch {
            busy = true
            val message = try {
                task()
            } catch (e: BackupException) {
                e.problem.text()
            } catch (e: Exception) {
                uiText(R.string.backup_failed, e.message.toString())
            }
            busy = false
            if (message != null) {
                locked = null
                unlockWith = ""
                snackbar.showSnackbar(message.resolve(resources))
            }
        }
    }

    fun restore(uri: Uri, withPassword: String?) = perform {
        try {
            restoreBackup(context, backup, uri, withPassword)
        } catch (e: PasswordRequiredException) {
            locked = uri
            wrongPassword = false
            null
        } catch (e: WrongPasswordException) {
            wrongPassword = true
            null
        }
    }

    fun create(uri: Uri, withPassword: String?) = perform {
        saveBackup(context, backup, uri, withPassword).also {
            reminder.backedUp()
            if (withPassword != null) {
                password = ""
                repeat = ""
            }
        }
    }

    val createPlain = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) create(uri, null)
    }
    // An encrypted backup is no ZIP, so its file is not offered as one.
    val createEncrypted = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) create(uri, password)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restore(uri, null)
    }
    // The restore must not be left half way, so there is no way out while it runs.
    BackHandler(enabled = busy) {}

    Scaffold(
        topBar = {
            Column {
                LedgerTopAppBar(
                    title = { Text(stringResource(R.string.backup_title)) },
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
            Text(stringResource(R.string.backup_explanation))
            Text(
                lastBackup?.let { stringResource(R.string.backup_last, formatDate(it.atZone(ZoneId.systemDefault()).toLocalDate(), locale)) }
                    ?: stringResource(R.string.backup_none),
            )
            DropdownField(stringResource(R.string.backup_remind), interval, ReminderInterval.entries, { it.text().asString() }, reminder::remindAfter)
            Row(
                Modifier.fillMaxWidth().toggleable(protect, enabled = !busy, role = Role.Switch) {
                    protect = it
                    if (!it) {
                        password = ""
                        repeat = ""
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.backup_protect), Modifier.weight(1f))
                Switch(protect, onCheckedChange = null, enabled = !busy)
            }
            if (protect) {
                val differs = repeat.isNotEmpty() && repeat != password
                PasswordField(
                    stringResource(R.string.backup_password), password, { password = it }, enabled = !busy,
                    strength = if (password.isEmpty()) null else passwordStrength(password),
                )
                PasswordField(
                    stringResource(R.string.backup_password_repeat), repeat, { repeat = it }, enabled = !busy,
                    error = if (differs) stringResource(R.string.backup_passwords_differ) else null,
                )
                Text(
                    stringResource(R.string.backup_password_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            val ready = !protect || (password.isNotEmpty() && password == repeat)
            BrandButton(
                onClick = {
                    val day = LocalDate.now()
                    if (protect) createEncrypted.launch("sliptrail-$day.zip.enc") else createPlain.launch("sliptrail-$day.zip")
                },
                enabled = !busy && ready,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (protect) R.string.backup_create_encrypted else R.string.backup_create)) }
            OutlinedButton(onClick = { confirming = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.backup_restore))
            }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.backup_restore_title)) },
            text = { Text(stringResource(R.string.backup_restore_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    },
                ) { Text(stringResource(R.string.backup_choose)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    // An encrypted backup that was chosen while the app locks asks for its password after the unlock: a dialog that opens by itself lies above the lock screen.
    locked?.takeIf { !appLocked }?.let { uri ->
        fun cancel() {
            locked = null
            unlockWith = ""
        }
        AlertDialog(
            onDismissRequest = { if (!busy) cancel() },
            title = { Text(stringResource(R.string.backup_unlock_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.backup_unlock_body))
                    PasswordField(
                        stringResource(R.string.backup_password), unlockWith, { unlockWith = it; wrongPassword = false }, enabled = !busy,
                        error = if (wrongPassword) stringResource(R.string.backup_wrong_password) else null,
                    )
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { restore(uri, unlockWith) }, enabled = !busy && unlockWith.isNotEmpty()) { Text(stringResource(R.string.backup_restore_confirm)) } },
            dismissButton = { TextButton(onClick = ::cancel, enabled = !busy) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun PasswordField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    error: String? = null,
    strength: PasswordStrength? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = when {
            error != null -> { { Text(error) } }
            strength != null -> { { StrengthIndicator(strength) } }
            else -> null
        },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Three bars and a word under a new password: it advises, the backup can be made with any password. */
@Composable
private fun StrengthIndicator(strength: PasswordStrength) {
    val (bars, color, text) = when (strength) {
        PasswordStrength.WEAK -> Triple(1, MaterialTheme.colorScheme.error, stringResource(R.string.backup_strength_weak))
        PasswordStrength.FAIR -> Triple(2, MaterialTheme.colorScheme.tertiary, stringResource(R.string.backup_strength_fair))
        PasswordStrength.STRONG -> Triple(3, MaterialTheme.colorScheme.primary, stringResource(R.string.backup_strength_strong))
    }
    // The word names the level, so the colour is not all that tells it; the text changes only with the level, which a screen reader announces.
    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) {
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (it < bars) color else MaterialTheme.colorScheme.outlineVariant))
            }
        }
        Text(text, Modifier.padding(top = 4.dp))
    }
}

/**
 * Writes the backup into the new document at [uri], encrypted with [password] unless that is null, and deletes the document
 * if that fails. Runs to the end even if the screen is left, so that a file is never left half written.
 */
private suspend fun saveBackup(context: Context, backup: LedgerBackup, uri: Uri, password: String?): UiText = withContext(Dispatchers.IO + NonCancellable) {
    val resolver = context.contentResolver
    try {
        // The screen forgets its password with the process, and the picker can outlive it.
        if (password != null && password.isEmpty()) throw BackupException(BackupProblem.PASSWORD_LOST)
        // "wt" truncates: the picker can return an existing file, and the default mode leaves the end of a longer old one.
        val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
        val summary = BufferedOutputStream(stream).use { backup.create(it, password) }
        val size = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
        val what = describe(summary)
        val saved = if (password == null) R.string.backup_saved else R.string.backup_saved_encrypted
        val savedWithSize = if (password == null) R.string.backup_saved_size else R.string.backup_saved_encrypted_size
        if (size == null) uiText(saved, what) else uiText(savedWithSize, what, Formatter.formatShortFileSize(context, size))
    } catch (e: Throwable) {
        // Not every provider can delete: then at least nothing that looks like a backup stays.
        if (!runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)) runCatching { resolver.openOutputStream(uri, "wt")?.close() }
        throw e
    }
}

/**
 * Reads the whole backup, or none of it: a backup that cannot be restored changes nothing. An encrypted one needs
 * its [password] (a [PasswordRequiredException] asks for it).
 */
private suspend fun restoreBackup(context: Context, backup: LedgerBackup, uri: Uri, password: String?): UiText = withContext(Dispatchers.IO + NonCancellable) {
    val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")
    uiText(R.string.backup_restored, describe(BufferedInputStream(stream).use { backup.restore(it, password) }))
}

private fun describe(summary: BackupSummary): UiText {
    val expenses = uiPlural(R.plurals.count_expenses, summary.expenses)
    val photos = uiPlural(R.plurals.count_photos, summary.photos)
    return if (summary.missingPhotos == 0) uiText(R.string.backup_summary, expenses, photos) else uiText(R.string.backup_summary_missing, expenses, photos, summary.missingPhotos)
}
