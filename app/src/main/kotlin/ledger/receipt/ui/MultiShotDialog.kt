package ledger.receipt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import ledger.receipt.scan.MultiShot

/** The settings of the multi-shot experiment (see [MultiShot]); a choice takes effect at once. */
@Composable
fun MultiShotDialog(multiShot: MultiShot, onDismiss: () -> Unit) {
    var count by rememberSaveable { mutableStateOf(multiShot.count) }
    var interval by rememberSaveable { mutableStateOf(multiShot.intervalMillis) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Photos per scan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Scan a receipt takes this many photos, reads each one and keeps the one that reads best. " +
                        "1 takes a single photo. The camera app and the photo picker always give one.",
                )
                DropdownField("Photos", count, MultiShot.COUNTS.toList(), { it.toString() }, { count = it; multiShot.count = it })
                DropdownField("At least this long between photos", interval, MultiShot.INTERVALS, { "$it ms" }, { interval = it; multiShot.intervalMillis = it })
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
