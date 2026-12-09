package ledger.receipt.ui

import android.content.Context
import android.content.pm.PackageManager.PackageInfoFlags
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** The app's version name and code, for the misread report. */
internal fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, PackageInfoFlags.of(0)).let { "${it.versionName} (${it.longVersionCode})" }

/** Shows the misread [report] as it will be copied, so that the user can see what leaves the app. */
@Composable
internal fun MisreadReportDialog(report: String, onCopy: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Misread report") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Copy it into a new \"Misread receipt\" issue. Names and long numbers are masked; check that nothing else identifies you.")
                Text(
                    report,
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onCopy) { Text("Copy") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
