package app.sliptrail.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.sliptrail.core.isoCurrencies
import app.sliptrail.data.Account
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Currency

/** The account that an expense or a report belongs to. It is fixed here: an expense changes account with Move. */
@Composable
fun AccountLabel(account: Account) {
    Text("Account: ${account.name} (${account.currency})", style = MaterialTheme.typography.bodyLarge)
}

/** A read-only field that opens a menu of [options]; [text] says how an option reads. */
@Composable
fun <T> DropdownField(
    label: String,
    value: T,
    options: List<T>,
    text: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = text(value),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in options) {
                DropdownMenuItem(text = { Text(text(option)) }, onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

/** A currency field that lists the codes and names matching what the user types; the field shows the chosen code. */
@Composable
fun CurrencyField(value: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it; query = "" },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = if (expanded) query else value,
            onValueChange = { query = it; expanded = true },
            enabled = enabled,
            singleLine = true,
            label = { Text("Currency") },
            placeholder = { Text(value) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled).fillMaxWidth(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false; query = "" },
            modifier = Modifier.exposedDropdownSize(matchAnchorWidth = false),
        ) {
            val matches = currenciesMatching(query)
            if (matches.isEmpty()) DropdownMenuItem(text = { Text("No currency matches") }, onClick = {}, enabled = false)
            for (code in matches) {
                DropdownMenuItem(
                    text = { Text("$code  ${Currency.getInstance(code).displayName}") },
                    onClick = { onSelect(code); expanded = false; query = "" },
                )
            }
        }
    }
}

/** The ISO currencies whose code or name contains [query], those whose code starts with it first; all if it is blank. */
internal fun currenciesMatching(query: String): List<String> {
    val text = query.trim()
    if (text.isEmpty()) return isoCurrencies
    return isoCurrencies
        .filter { it.contains(text, ignoreCase = true) || Currency.getInstance(it).displayName.contains(text, ignoreCase = true) }
        .sortedBy { !it.startsWith(text, ignoreCase = true) }
}

@Composable
fun DatePickerDialogFor(date: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // The picker counts days as UTC midnights.
    val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = { onPick(Instant.ofEpochMilli(state.selectedDateMillis!!).atZone(ZoneOffset.UTC).toLocalDate()) },
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

/** Picks a time, or none: a receipt need not show one. */
@Composable
fun TimePickerDialogFor(time: LocalTime?, onPick: (LocalTime?) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = time?.hour ?: 12, initialMinute = time?.minute ?: 0)
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text("Time") },
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } },
        dismissButton = {
            Row {
                TextButton(onClick = { onPick(null) }) { Text("No time") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) { TimePicker(state) }
}
