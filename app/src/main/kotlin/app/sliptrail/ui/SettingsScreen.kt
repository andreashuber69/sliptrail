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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.sliptrail.R
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.Tracking
import app.sliptrail.ocr.ocrHelperUninstallIntent
import app.sliptrail.ocr.ocrHelperVersion
import app.sliptrail.privacy.AppLock
import app.sliptrail.privacy.ScreenshotBlock
import app.sliptrail.privacy.authenticate
import app.sliptrail.scan.MultiShot
import kotlinx.coroutines.launch

/** Everything that is set or run once rather than per receipt, and what the app is made of. */
@Composable
fun SettingsScreen(
    accounts: AccountRepository,
    people: PersonRepository,
    multiShot: MultiShot,
    screenshots: ScreenshotBlock,
    lock: AppLock,
    onCategories: () -> Unit,
    onTags: () -> Unit,
    onPeople: () -> Unit,
    onBackup: () -> Unit,
    onSelfTest: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val helperVersion = rememberHelperVersion()
    // Nothing about reimbursements shows while no account tracks them, and the list of people only once there is one.
    val accountList by accounts.accounts.collectAsState(emptyList())
    val others by people.others.collectAsState(emptyList())
    val showPeople = others.isNotEmpty() && accountList.any { it.tracking != Tracking.OFF }
    var language by rememberSaveable { mutableStateOf(context.appLanguage()) }
    var count by rememberSaveable { mutableStateOf(multiShot.count) }
    var removingHelper by rememberSaveable { mutableStateOf(false) }
    val blocked by screenshots.blocked.collectAsState()
    val lockState by lock.state.collectAsState()
    val canLock by lock.available.collectAsState()
    val scope = rememberCoroutineScope()
    val lockPrompt = stringResource(R.string.settings_lock_switch_on)

    Scaffold(topBar = { LedgerTopAppBar(title = { Text(stringResource(R.string.settings_title)) }, navigationIcon = { BackButton(onBack) }) }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DropdownField(stringResource(R.string.settings_language), language, listOf(null) + Language.entries, { it?.let { stringResource(it.label) } ?: stringResource(R.string.settings_language_system) }, {
                    language = it
                    context.setAppLanguage(it)
                })
                Text(stringResource(R.string.settings_scan_explanation))
                DropdownField(stringResource(R.string.settings_photos_per_scan), count, MultiShot.COUNTS.toList(), { it.toString() }, { count = it; multiShot.count = it })
            }
            ListItem(onClick = onCategories, supportingContent = { Text(stringResource(R.string.settings_categories_hint)) }) {
                Text(stringResource(R.string.settings_categories))
            }
            ListItem(onClick = onTags, supportingContent = { Text(stringResource(R.string.settings_tags_hint)) }) {
                Text(stringResource(R.string.settings_tags))
            }
            if (showPeople) {
                ListItem(onClick = onPeople, supportingContent = { Text(stringResource(R.string.settings_people_hint)) }) {
                    Text(stringResource(R.string.settings_people))
                }
            }
            ListItem(
                blocked,
                screenshots::block,
                trailingContent = { Switch(blocked, onCheckedChange = null) },
                supportingContent = { Text(stringResource(R.string.settings_screenshots_hint)) },
            ) { Text(stringResource(R.string.settings_screenshots)) }
            ListItem(
                lockState.enabled,
                { on -> if (!on) lock.enable(false) else scope.launch { if (authenticate(context, lockPrompt)) lock.enable(true) } },
                enabled = canLock,
                trailingContent = { Switch(lockState.enabled, onCheckedChange = null, enabled = canLock) },
                supportingContent = { Text(stringResource(if (canLock) R.string.settings_lock_hint else R.string.settings_lock_unavailable)) },
            ) { Text(stringResource(R.string.settings_lock)) }
            ListItem(onClick = onBackup, supportingContent = { Text(stringResource(R.string.settings_backup_hint)) }) {
                Text(stringResource(R.string.settings_backup))
            }
            if (helperVersion != null) {
                ListItem(onClick = { removingHelper = true }, supportingContent = { Text(stringResource(R.string.settings_remove_helper_hint)) }) {
                    Text(stringResource(R.string.settings_remove_helper))
                }
            }
            ListItem(onClick = onSelfTest, supportingContent = { Text(stringResource(R.string.settings_self_test_hint)) }) {
                Text(stringResource(R.string.settings_self_test))
            }
            HorizontalDivider()
            About(appVersion(context), helperVersion)
        }
    }

    if (removingHelper) {
        AlertDialog(
            onDismissRequest = { removingHelper = false },
            title = { Text(stringResource(R.string.settings_remove_helper_title)) },
            text = { DialogBody { Text(stringResource(R.string.settings_remove_helper_body)) } },
            confirmButton = {
                TextButton(onClick = { removingHelper = false; context.startActivity(ocrHelperUninstallIntent()) }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = { TextButton(onClick = { removingHelper = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun About(appVersion: String, helperVersion: String?) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.about_app, appVersion))
        Text(if (helperVersion != null) stringResource(R.string.about_helper, helperVersion) else stringResource(R.string.about_helper_missing))
        Text(APP_LICENSE)
        Text(stringResource(R.string.about_libraries), style = MaterialTheme.typography.titleSmall)
        for (library in LIBRARIES) {
            Column {
                Text(library.name)
                Text(library.license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
