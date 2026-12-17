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
import androidx.compose.ui.unit.dp
import app.sliptrail.data.CategoryRepository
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
        topBar = { LedgerTopAppBar(title = { Text("Categories") }, navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }) { Text("New category") } },
    ) { padding ->
        if (categories?.isEmpty() == true) {
            Text("No categories yet. Add some to sort your expenses.", Modifier.padding(padding).padding(16.dp))
        }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            items(list, key = { it.id }) { category ->
                LabelRow(category.name, onRename = { renaming = category.id }, onDelete = { deleting = category.id })
            }
        }
    }

    if (creating) LabelDialog("New category", "category", null, onDismiss = { creating = false }) { repository.create(it) != null }
    list.firstOrNull { it.id == renaming }?.let { category ->
        LabelDialog("Rename category", "category", category.name, onDismiss = { renaming = null }) { repository.rename(category.id, it) }
    }
    list.firstOrNull { it.id == deleting }?.let { category ->
        val count by produceState<Int?>(null, category.id) { value = repository.expenseCount(category.id) }
        val (title, body) = deleteCategoryPrompt(category.name, count ?: 0)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(title) },
            text = body?.let { { Text(it) } },
            confirmButton = {
                TextButton(enabled = count != null, onClick = { deleting = null; scope.launch { repository.delete(category.id) } }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/** The title and the body of the confirmation: expenses, which are kept without a category, are named only when there are some. */
internal fun deleteCategoryPrompt(name: String, expenses: Int): Pair<String, String?> =
    if (expenses == 0) {
        "Delete $name?" to null
    } else {
        "Delete $name?" to "${if (expenses == 1) "1 expense has" else "$expenses expenses have"} this category. " +
            "${if (expenses == 1) "It is" else "They are"} kept, without a category."
    }

/** A row of a list of categories or tags, with the menu to rename and delete it. */
@Composable
internal fun LabelRow(name: String, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        trailingContent = {
            Box {
                OverflowButton("Options for $name") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        },
    ) { Text(name) }
}
