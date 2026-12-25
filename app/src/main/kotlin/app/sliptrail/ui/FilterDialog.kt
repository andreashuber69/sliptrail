package app.sliptrail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.sliptrail.R
import app.sliptrail.core.search.ExpenseFilter
import app.sliptrail.data.ExpenseDetails
import java.time.LocalDate

/** What the filters can be set to: the names and currencies that the account's expenses use, and the dates that they span. */
class FilterChoices(val categories: List<String>, val tags: List<String>, val currencies: List<String>, val oldest: LocalDate, val newest: LocalDate)

/** The choices that the [list] of an account's expenses offers. */
internal fun filterChoices(list: List<ExpenseDetails>) = FilterChoices(
    categories = list.mapNotNull { it.category?.name }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER),
    tags = list.flatMap { details -> details.tags.map { it.name } }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER),
    currencies = list.map { it.expense.currency }.distinct().sorted(),
    oldest = list.minOfOrNull { it.expense.date } ?: LocalDate.now(),
    newest = list.maxOfOrNull { it.expense.date } ?: LocalDate.now(),
)

private enum class FilterEdge { FROM, TO }

/** The date buttons hold a whole date, which no longer fits beside the other one once the font is larger than the default. */
private const val STACK_DATES_FROM_FONT_SCALE = 1f

/**
 * The filters of the expense list: a date range, an amount range in the account's currency, a category, a tag and a
 * receipt currency. Each change is passed to [onChange] at once, so the list behind the dialog follows; a choice that
 * the account's expenses cannot match is not offered. The dialog is as wide as the screen allows (up to 560 dp), so that
 * the texts of a large font have room.
 */
@Composable
fun FilterDialog(filter: ExpenseFilter, accountCurrency: String, choices: FilterChoices, onChange: (ExpenseFilter) -> Unit, onDismiss: () -> Unit) {
    var picking by rememberSaveable { mutableStateOf<FilterEdge?>(null) }
    val locale = AppLocale.current()
    // The typed texts: a text that is no amount is no limit, and says so.
    var min by rememberSaveable { mutableStateOf(filter.minMinor?.let { amountText(it, accountCurrency) }.orEmpty()) }
    var max by rememberSaveable { mutableStateOf(filter.maxMinor?.let { amountText(it, accountCurrency) }.orEmpty()) }
    val from = filter.from
    val to = filter.to
    val minMinor = parseMinor(min, accountCurrency)
    val maxMinor = parseMinor(max, accountCurrency)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.filter_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FieldPair(
                    { modifier ->
                        OutlinedButton(onClick = { picking = FilterEdge.FROM }, modifier = modifier) {
                            Text(from?.let { stringResource(R.string.filter_from, formatDate(it, locale)) } ?: stringResource(R.string.filter_from_any))
                        }
                    },
                    { modifier ->
                        OutlinedButton(onClick = { picking = FilterEdge.TO }, modifier = modifier) {
                            Text(to?.let { stringResource(R.string.filter_to, formatDate(it, locale)) } ?: stringResource(R.string.filter_to_any))
                        }
                    },
                    stackFrom = STACK_DATES_FROM_FONT_SCALE,
                )
                if (from != null && to != null && to.isBefore(from)) Text(stringResource(R.string.filter_end_before_start), color = MaterialTheme.colorScheme.error)
                if (from != null || to != null) TextButton(onClick = { onChange(filter.copy(from = null, to = null)) }) { Text(stringResource(R.string.filter_any_date)) }
                FieldPair(
                    { modifier ->
                        AmountField(stringResource(R.string.filter_amount_from), min, minMinor != null || min.isBlank(), modifier) {
                            min = it
                            onChange(filter.copy(minMinor = parseMinor(it, accountCurrency)))
                        }
                    },
                    { modifier ->
                        AmountField(stringResource(R.string.filter_amount_to), max, maxMinor != null || max.isBlank(), modifier) {
                            max = it
                            onChange(filter.copy(maxMinor = parseMinor(it, accountCurrency)))
                        }
                    },
                )
                Text(
                    if (minMinor != null && maxMinor != null && maxMinor < minMinor) {
                        stringResource(R.string.filter_amount_inverted)
                    } else {
                        stringResource(R.string.filter_amount_hint, accountCurrency)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (choices.categories.isNotEmpty()) {
                    DropdownField(stringResource(R.string.filter_category), filter.category, listOf(null) + choices.categories, { it ?: stringResource(R.string.filter_all_categories) }, { onChange(filter.copy(category = it)) })
                }
                if (choices.tags.isNotEmpty()) {
                    DropdownField(stringResource(R.string.filter_tag), filter.tag, listOf(null) + choices.tags, { it ?: stringResource(R.string.filter_all_tags) }, { onChange(filter.copy(tag = it)) })
                }
                if (choices.currencies.size > 1) {
                    DropdownField(stringResource(R.string.filter_currency), filter.currency, listOf(null) + choices.currencies, { it ?: stringResource(R.string.filter_all_currencies) }, { onChange(filter.copy(currency = it)) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.filter_done)) } },
        dismissButton = {
            TextButton(
                enabled = filter.count > 0 || min.isNotBlank() || max.isNotBlank(),
                onClick = {
                    min = ""
                    max = ""
                    onChange(filter.withoutFilters())
                },
            ) { Text(stringResource(R.string.filter_clear)) }
        },
    )

    picking?.let { edge ->
        DatePickerDialogFor(
            (if (edge == FilterEdge.FROM) from ?: choices.oldest else to ?: choices.newest),
            onPick = {
                onChange(if (edge == FilterEdge.FROM) filter.copy(from = it) else filter.copy(to = it))
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun AmountField(label: String, value: String, valid: Boolean, modifier: Modifier, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        isError = !valid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}
