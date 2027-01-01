package app.sliptrail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.sliptrail.R
import app.sliptrail.core.isoCurrencies
import app.sliptrail.data.Account
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Currency
import java.util.Locale

/** The account that an expense or a report belongs to. It is fixed here: an expense changes account with Move. */
@Composable
fun AccountLabel(account: Account) {
    Text(stringResource(R.string.field_account, account.name, account.currency), style = MaterialTheme.typography.bodyLarge)
}

/** From this font scale on, a label no longer fits a field of half the width without breaking inside a word (#206). */
private const val STACK_FROM_FONT_SCALE = 1.5f

/** The date buttons hold a whole date, which no longer fits beside another button once the font is larger than the default. */
const val STACK_DATES_FROM_FONT_SCALE = 1f

/**
 * Two fields side by side: [first] takes what [second] leaves, which is [secondWidth] wide, or half of the row. Above the font
 * scale [stackFrom] the two stack instead, each as wide as the row. Each field gets the modifier that places it.
 */
@Composable
fun FieldPair(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
    secondWidth: Dp? = null,
    stackFrom: Float = STACK_FROM_FONT_SCALE,
) {
    if (LocalDensity.current.fontScale > stackFrom) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.weight(1f))
            second(if (secondWidth == null) Modifier.weight(1f) else Modifier.width(secondWidth))
        }
    }
}

/**
 * Two buttons side by side, each half as wide. Where a label has no room on one line in its half, as at a large font, they
 * stack instead, each as wide as the row. Each button gets the modifier that places it.
 */
@Composable
fun ButtonPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    Layout(content = { first(Modifier); second(Modifier) }) { buttons, constraints ->
        val gap = 8.dp.roundToPx()
        val half = (constraints.maxWidth - gap) / 2
        val stacked = buttons.any { it.maxIntrinsicWidth(constraints.maxHeight) > half }
        val placed = buttons.map { it.measure(Constraints.fixedWidth(if (stacked) constraints.maxWidth else half)) }
        layout(constraints.maxWidth, if (stacked) placed.sumOf { it.height } + gap else placed.maxOf { it.height }) {
            var at = IntOffset.Zero
            for (button in placed) {
                button.placeRelative(at)
                at += if (stacked) IntOffset(0, button.height + gap) else IntOffset(button.width + gap, 0)
            }
        }
    }
}

/**
 * An [AlertDialog] as wide as the screen allows, up to 560 dp with a margin of 16 dp, instead of the platform's narrower dialog
 * width, which wraps the text into a narrow column at a large font. Every dialog of the app is one.
 */
@Composable
fun WideAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    text: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
) = AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = confirmButton,
    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp),
    dismissButton = dismissButton,
    title = title,
    text = text,
    properties = DialogProperties(usePlatformDefaultWidth = false),
)

/** What a dialog shows above its buttons. It scrolls: an [AlertDialog] cuts off what a large font or a rotated phone leaves no room for. */
@Composable
fun DialogBody(spacing: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(spacing), content = content)

/** A read-only field that opens a menu of [options]; [text] says how an option reads. */
@Composable
fun <T> DropdownField(
    label: String,
    value: T,
    options: List<T>,
    text: @Composable (T) -> String,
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
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in options) {
                MenuItem(text(option), onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

/** A currency field that lists the codes and names matching what the user types; the field shows the chosen code. */
@Composable
fun CurrencyField(value: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val locale = AppLocale.current()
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
            label = { Text(stringResource(R.string.field_currency)) },
            placeholder = { Text(value) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled).fillMaxWidth(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false; query = "" },
            modifier = Modifier.exposedDropdownSize(matchAnchorWidth = false),
        ) {
            val matches = currenciesMatching(query, locale)
            if (matches.isEmpty()) MenuItem(stringResource(R.string.field_currency_none), onClick = {}, enabled = false)
            for (code in matches) {
                MenuItem(
                    "$code  ${Currency.getInstance(code).getDisplayName(locale)}",
                    onClick = { onSelect(code); expanded = false; query = "" },
                )
            }
        }
    }
}

/** The ISO currencies whose code or name in [locale] contains [query], those whose code starts with it first; all if it is blank. */
internal fun currenciesMatching(query: String, locale: Locale): List<String> {
    val text = query.trim()
    if (text.isEmpty()) return isoCurrencies
    return isoCurrencies
        .filter { it.contains(text, ignoreCase = true) || Currency.getInstance(it).getDisplayName(locale).contains(text, ignoreCase = true) }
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
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}

private const val CLOCK_MAX_FONT_SCALE = 1.3f

/** Picks a time, or none: a receipt need not show one. */
@Composable
fun TimePickerDialogFor(time: LocalTime?, onPick: (LocalTime?) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = time?.hour ?: 12, initialMinute = time?.minute ?: 0)
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.field_time_title)) },
        // All three in one slot: the dialog puts its two slots in a row that cannot wrap, which pushes OK off it at a large font.
        confirmButton = {
            FlowRow(horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onPick(null) }) { Text(stringResource(R.string.field_time_none)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text(stringResource(R.string.action_ok)) }
            }
        },
    ) {
        // The clock face has a fixed size, on which larger numbers run into each other.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, CLOCK_MAX_FONT_SCALE))) { TimePicker(state) }
    }
}
