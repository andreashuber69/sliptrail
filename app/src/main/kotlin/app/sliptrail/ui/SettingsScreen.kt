package app.sliptrail.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.sliptrail.ocr.ocrHelperUninstallIntent
import app.sliptrail.ocr.ocrHelperVersion
import app.sliptrail.privacy.AppLock
import app.sliptrail.privacy.ScreenshotBlock
import app.sliptrail.privacy.authenticate
import app.sliptrail.scan.MultiShot
import kotlinx.coroutines.launch

/** Everything that is set or run once rather than per receipt, and what the app is made of. */
@Composable
fun SettingsScreen(multiShot: MultiShot, screenshots: ScreenshotBlock, lock: AppLock, onCategories: () -> Unit, onTags: () -> Unit, onBackup: () -> Unit, onSelfTest: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val helperVersion = rememberHelperVersion()
    var count by rememberSaveable { mutableStateOf(multiShot.count) }
    var removingHelper by rememberSaveable { mutableStateOf(false) }
    val blocked by screenshots.blocked.collectAsState()
    val lockState by lock.state.collectAsState()
    val canLock by lock.available.collectAsState()
    val scope = rememberCoroutineScope()

    Scaffold(topBar = { LedgerTopAppBar(title = { Text("Settings") }, navigationIcon = { BackButton(onBack) }) }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Scanning takes this many photos, reads each one and keeps the one that reads best. " +
                        "1 takes a single photo. The camera app and the photo picker give one photo for each page.",
                )
                DropdownField("Photos per scan", count, MultiShot.COUNTS.toList(), { it.toString() }, { count = it; multiShot.count = it })
            }
            ListItem(onClick = onCategories, supportingContent = { Text("Add, rename or delete the categories of your expenses") }) {
                Text("Categories")
            }
            ListItem(onClick = onTags, supportingContent = { Text("Add, rename or delete the tags of your expenses") }) {
                Text("Tags")
            }
            ListItem(
                blocked,
                screenshots::block,
                trailingContent = { Switch(blocked, onCheckedChange = null) },
                supportingContent = { Text("Hides the app in screenshots, screen recordings and the list of recent apps") },
            ) { Text("Block screenshots") }
            ListItem(
                lockState.enabled,
                { on -> if (!on) lock.enable(false) else scope.launch { if (authenticate(context, "Switch the app lock on")) lock.enable(true) } },
                enabled = canLock,
                trailingContent = { Switch(lockState.enabled, onCheckedChange = null, enabled = canLock) },
                supportingContent = {
                    Text(
                        if (canLock) {
                            "Asks for your fingerprint, face or screen lock when the app opens and after more than a minute away, and shows no picture of the app in the recent-apps view. " +
                                "It only hides the screens: your expenses and photos are not encrypted by it, and the backups, reports and CSV files that you save or share are not locked."
                        } else {
                            "Set a screen lock (PIN, pattern or password) in Android's settings first."
                        },
                    )
                },
            ) { Text("App lock") }
            ListItem(onClick = onBackup, supportingContent = { Text("Save everything to a file, or bring it back from one") }) {
                Text("Backup and restore")
            }
            if (helperVersion != null) {
                ListItem(onClick = { removingHelper = true }, supportingContent = { Text("Uninstall the app that reads the text on receipts") }) {
                    Text("Remove OCR helper")
                }
            }
            ListItem(onClick = onSelfTest, supportingContent = { Text("Check that the OCR helper reads text and cannot reach the network") }) {
                Text("OCR self-test")
            }
            HorizontalDivider()
            About(appVersion(context), helperVersion)
        }
    }

    if (removingHelper) {
        AlertDialog(
            onDismissRequest = { removingHelper = false },
            title = { Text("Remove the OCR helper?") },
            text = {
                Text(
                    "The OCR helper app reads the text on your receipts. Without it, scanning stops working until you " +
                        "install it again. Your saved expenses and photos are not affected. Uninstalling SlipTrail " +
                        "leaves the helper behind, so remove it here first. Android asks you to confirm.",
                )
            },
            confirmButton = {
                TextButton(onClick = { removingHelper = false; context.startActivity(ocrHelperUninstallIntent()) }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removingHelper = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun About(appVersion: String, helperVersion: String?) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("About", style = MaterialTheme.typography.titleMedium)
        Text("SlipTrail $appVersion")
        Text("OCR helper ${helperVersion ?: "not installed"}")
        Text(APP_LICENCE)
        Text("Open-source libraries", style = MaterialTheme.typography.titleSmall)
        for (library in LIBRARIES) {
            Column {
                Text(library.name)
                Text(library.licence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(ML_KIT)
    }
}

/** The OCR helper's version, or null while it is not installed. It is looked up again whenever the app comes back to the front, as the helper can be removed in Android's settings too. */
@Composable
private fun rememberHelperVersion(): String? {
    val context = LocalContext.current
    val owner = LocalActivity.current as LifecycleOwner
    var version by remember { mutableStateOf(ocrHelperVersion(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) version = ocrHelperVersion(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return version
}
