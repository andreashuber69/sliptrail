package app.sliptrail.ui

import android.content.Context
import android.content.pm.PackageManager.PackageInfoFlags
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.ScanRecord
import app.sliptrail.fullVersion

/** The installed app's full version, for the settings and the misread report. */
internal fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, PackageInfoFlags.of(0)).let { fullVersion(it.versionName, it.longVersionCode) }

/**
 * The misread report's sentence on how the receipt was scanned, from its [record], which describes the page [recordPage], the first unless that one could not be read. Without
 * one, as for an expense that was saved before scans were recorded, it names the [installed] version, which need not be the
 * one that read it. For one of [pageCount] pages it names [page], whose lines the report holds, and says that what was
 * entered is the whole receipt's.
 */
internal fun scanSentence(record: ScanRecord?, installed: String, page: Int = 1, pageCount: Int = 1, recordPage: Int = 1): String {
    val scan = when {
        record == null -> "Scan not recorded, app $installed installed now."
        page == recordPage -> "Scanned ${record.time} by app ${fullVersion(record.versionName, record.versionCode)}, kept photo ${record.kept} of ${record.shots}."
        // stays English: the report is pasted into an issue, where the maintainers read it
        else -> "${if (recordPage == 1) "The first page" else "Page $recordPage"} was scanned ${record.time} by app ${fullVersion(record.versionName, record.versionCode)}."
    }
    // stays English, like the rest of the report
    return if (pageCount > 1) "Page $page of $pageCount of one receipt; the entered values are those of the whole receipt. $scan" else scan
}

/** Shows the misread [report] as it will be copied, so that the user can see what leaves the app. The dialog is wide, so that fewer lines break. */
@Composable
internal fun MisreadReportDialog(report: String, onCopy: () -> Unit, onDismiss: () -> Unit) {
    WideAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.misread_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.misread_hint))
                Text(
                    report,
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onCopy) { Text(stringResource(R.string.misread_copy)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
