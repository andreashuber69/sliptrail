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
        label = "Category",
        value = current,
        options = listOf(Choice.None) + categories.map(Choice::Pick) + Choice.Add,
        text = {
            when (it) {
                Choice.None -> "None"
                Choice.Add -> "Add category…"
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
 * Asks for the name of [category], or of a new category when it is null. [save] returns false when another category
 * has the name, which the dialog then says.
 */
@Composable
fun CategoryDialog(title: String, category: Category?, onDismiss: () -> Unit, save: suspend (String) -> Boolean) {
    var name by rememberSaveable { mutableStateOf(category?.name.orEmpty()) }
    var taken by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; taken = false },
                label = { Text("Name") },
                singleLine = true,
                isError = taken,
                supportingText = { if (taken) Text("Another category has this name") },
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { scope.launch { if (save(name)) onDismiss() else taken = true } }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
