package app.sliptrail.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.CategoryRepository
import app.sliptrail.text.UiText
import app.sliptrail.text.asString
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
import kotlinx.coroutines.launch

/** The categories that expenses can have: add, rename and delete them. They are the same for every account. */
@Composable
fun CategoriesScreen(repository: CategoryRepository, onBack: () -> Unit) {
    val categories by repository.categories.collectAsState(null)
    val scope = rememberCoroutineScope()
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = categories.orEmpty()

    Scaffold(
        topBar = { LedgerTopAppBar(title = { Text(stringResource(R.string.categories_title)) }, navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }) { Text(stringResource(R.string.categories_new)) } },
    ) { padding ->
        if (categories?.isEmpty() == true) {
            Text(stringResource(R.string.categories_empty), Modifier.padding(padding).padding(16.dp))
        }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            items(list, key = { it.id }) { category ->
                LabelRow(category.name, onRename = { renaming = category.id }, onDelete = { deleting = category.id })
            }
        }
    }

    if (creating) LabelDialog(stringResource(R.string.categories_new), stringResource(R.string.categories_name_taken), null, onDismiss = { creating = false }) { repository.create(it) != null }
    list.firstOrNull { it.id == renaming }?.let { category ->
        LabelDialog(stringResource(R.string.categories_rename), stringResource(R.string.categories_name_taken), category.name, onDismiss = { renaming = null }) { repository.rename(category.id, it) }
    }
    list.firstOrNull { it.id == deleting }?.let { category ->
        val count by produceState<Int?>(null, category.id) { value = repository.expenseCount(category.id) }
        val (title, body) = deleteCategoryPrompt(category.name, count ?: 0)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(title.asString()) },
            text = body?.let { { Text(it.asString()) } },
            confirmButton = {
                TextButton(enabled = count != null, onClick = { deleting = null; scope.launch { repository.delete(category.id) } }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** The title and the body of the confirmation: expenses, which are kept without a category, are named only when there are some. */
internal fun deleteCategoryPrompt(name: String, expenses: Int): Pair<UiText, UiText?> =
    uiText(R.string.delete_title, name) to if (expenses == 0) null else uiPlural(R.plurals.categories_delete_body, expenses)

/** A row of a list of categories or tags, with the menu to rename and delete it. */
@Composable
internal fun LabelRow(name: String, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        trailingContent = {
            Box {
                OverflowButton(stringResource(R.string.field_options_for, name)) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
                }
            }
        },
    ) { Text(name) }
}
