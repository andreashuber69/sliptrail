package app.sliptrail.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.CategoryRepository
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.TagRepository
import app.sliptrail.text.UiText
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
import kotlinx.coroutines.launch

/** A category, a tag or a person, as its screen lists it. */
private data class Label(val id: Long, val name: String)

/** The dialog that deletes [label], or says why it cannot be; it calls [onDismiss] when it is done. */
private typealias DeleteLabel = @Composable (label: Label, onDismiss: () -> Unit) -> Unit

/** The categories that expenses can have: add, rename and delete them. They are the same for every account. */
@Composable
fun CategoriesScreen(repository: CategoryRepository, onBack: () -> Unit) {
    val categories by repository.categories.collectAsState(null)
    val scope = rememberCoroutineScope()
    LabelScreen(
        title = stringResource(R.string.categories_title),
        newTitle = stringResource(R.string.categories_new),
        renameTitle = stringResource(R.string.categories_rename),
        empty = stringResource(R.string.categories_empty),
        taken = stringResource(R.string.categories_name_taken),
        labels = categories?.map { Label(it.id, it.name) },
        create = { repository.create(it) != null },
        rename = repository::rename,
        delete = { label, onDismiss ->
            DeleteDialog(label.id, repository::expenseCount, { deleteCategoryPrompt(label.name, it) }, onDismiss) { scope.launch { repository.delete(label.id) } }
        },
        onBack = onBack,
    )
}

/** The tags that expenses can have: add, rename and delete them. They are the same for every account. */
@Composable
fun TagsScreen(repository: TagRepository, onBack: () -> Unit) {
    val tags by repository.tags.collectAsState(null)
    val scope = rememberCoroutineScope()
    LabelScreen(
        title = stringResource(R.string.tags_title),
        newTitle = stringResource(R.string.tags_new),
        renameTitle = stringResource(R.string.tags_rename),
        empty = stringResource(R.string.tags_empty),
        taken = stringResource(R.string.tags_name_taken),
        labels = tags?.map { Label(it.id, it.name) },
        create = { repository.create(it) != null },
        rename = repository::rename,
        delete = { label, onDismiss ->
            DeleteDialog(label.id, repository::expenseCount, { deleteTagPrompt(label.name, it) }, onDismiss) { scope.launch { repository.delete(label.id) } }
        },
        onBack = onBack,
    )
}

/**
 * The people besides the user who pay expenses with their own money: add, rename and delete them. One that an expense or a
 * payback names cannot be deleted, as what they paid would then count as paid by the account.
 */
@Composable
fun PeopleScreen(repository: PersonRepository, onBack: () -> Unit) {
    val people by repository.others.collectAsState(null)
    val scope = rememberCoroutineScope()
    LabelScreen(
        title = stringResource(R.string.people_title),
        newTitle = stringResource(R.string.people_new),
        renameTitle = stringResource(R.string.people_rename),
        empty = stringResource(R.string.people_empty),
        taken = stringResource(R.string.people_name_taken),
        labels = people?.map { Label(it.id, it.name) },
        create = { repository.create(it) != null },
        rename = repository::rename,
        delete = { label, onDismiss ->
            val named by produceState<Boolean?>(null, label.id) { value = repository.isNamed(label.id) }
            when (named) {
                true -> AlertDialog(
                    onDismissRequest = onDismiss,
                    title = { Text(stringResource(R.string.people_kept_title, label.name)) },
                    text = { DialogBody { Text(stringResource(R.string.people_kept_body)) } },
                    confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } },
                )
                false -> DeleteDialog(label.id, { 0 }, { uiText(R.string.delete_title, label.name) to null }, onDismiss) {
                    scope.launch { repository.delete(label.id) }
                }
                null -> Unit
            }
        },
        onBack = onBack,
    )
}

/** The title and the body of the confirmation: expenses, which are kept without a category, are named only when there are some. */
internal fun deleteCategoryPrompt(name: String, expenses: Int): Pair<UiText, UiText?> =
    uiText(R.string.delete_title, name) to if (expenses == 0) null else uiPlural(R.plurals.categories_delete_body, expenses)

/** The title and the body of the confirmation: expenses, which are kept without the tag, are named only when there are some. */
internal fun deleteTagPrompt(name: String, expenses: Int): Pair<UiText, UiText?> =
    uiText(R.string.delete_title, name) to if (expenses == 0) null else uiPlural(R.plurals.tags_delete_body, expenses)

/** The categories, the tags or the people with their dialogs. [labels] is null until they are read, and [taken] says that a name is. */
@Composable
private fun LabelScreen(
    title: String,
    newTitle: String,
    renameTitle: String,
    empty: String,
    taken: String,
    labels: List<Label>?,
    create: suspend (String) -> Boolean,
    rename: suspend (Long, String) -> Boolean,
    delete: DeleteLabel,
    onBack: () -> Unit,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = labels.orEmpty()

    Scaffold(
        topBar = { LedgerTopAppBar(title = { Text(title) }, navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }) { Text(newTitle) } },
    ) { padding ->
        if (labels?.isEmpty() == true) {
            Text(empty, Modifier.padding(padding).padding(16.dp))
        }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            items(list, key = { it.id }) { label ->
                ListItem(
                    trailingContent = { RowMenu(label.name, onRename = { renaming = label.id }, onDelete = { deleting = label.id }) },
                ) { Text(label.name) }
            }
        }
    }

    if (creating) LabelDialog(newTitle, taken, null, onDismiss = { creating = false }, save = create)
    list.firstOrNull { it.id == renaming }?.let { label ->
        LabelDialog(renameTitle, taken, label.name, onDismiss = { renaming = null }) { rename(label.id, it) }
    }
    list.firstOrNull { it.id == deleting }?.let { label -> delete(label) { deleting = null } }
}
