package app.sliptrail.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.sliptrail.R
import app.sliptrail.data.Category
import kotlinx.coroutines.launch

/** What the category field offers: no category, one of the categories, or a new one. */
private sealed interface Choice {
    data object None : Choice

    data class Pick(val category: Category) : Choice

    data object Add : Choice
}

/** The picker of an expense's category: [selected] is its id, or null for none; [onAdd] is for "Add category…". */
@Composable
fun CategoryField(categories: List<Category>, selected: Long?, onSelect: (Long?) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val current = categories.firstOrNull { it.id == selected }?.let(Choice::Pick) ?: Choice.None
    DropdownField(
        label = stringResource(R.string.form_category),
        value = current,
        options = listOf(Choice.None) + categories.map(Choice::Pick) + Choice.Add,
        text = {
            when (it) {
                Choice.None -> stringResource(R.string.form_category_none)
                Choice.Add -> stringResource(R.string.form_category_add)
                is Choice.Pick -> it.category.name
            }
        },
        onSelect = {
            when (it) {
                Choice.None -> onSelect(null)
                Choice.Add -> onAdd()
                is Choice.Pick -> onSelect(it.category.id)
            }
        },
        modifier = modifier,
    )
}

/**
 * Asks for the name of a category or tag: the current [name], or a new one when it is null. [save] returns false when
 * another one has the name, which the dialog then says as [taken].
 */
@Composable
fun LabelDialog(title: String, taken: String, name: String?, onDismiss: () -> Unit, save: suspend (String) -> Boolean) {
    var text by rememberSaveable { mutableStateOf(name.orEmpty()) }
    var isTaken by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            DialogBody {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; isTaken = false },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                    isError = isTaken,
                    supportingText = { if (isTaken) Text(taken) },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { scope.launch { if (save(text)) onDismiss() else isTaken = true } }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
