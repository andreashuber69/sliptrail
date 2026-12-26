package app.sliptrail.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.CategoryRepository
import app.sliptrail.text.UiText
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
        DeleteDialog(category.id, repository::expenseCount, { deleteCategoryPrompt(category.name, it) }, onDismiss = { deleting = null }) {
            scope.launch { repository.delete(category.id) }
        }
    }
}

/** The title and the body of the confirmation: expenses, which are kept without a category, are named only when there are some. */
internal fun deleteCategoryPrompt(name: String, expenses: Int): Pair<UiText, UiText?> =
    uiText(R.string.delete_title, name) to if (expenses == 0) null else uiPlural(R.plurals.categories_delete_body, expenses)

/** A row of a list of categories or tags, with the menu to rename and delete it. */
@Composable
internal fun LabelRow(name: String, onRename: () -> Unit, onDelete: () -> Unit) {
    ListItem(
        trailingContent = { RowMenu(name, onRename, onDelete) },
    ) { Text(name) }
}
