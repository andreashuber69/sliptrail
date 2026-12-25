package app.sliptrail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.Tag

/** The chips of an expense's tags: [selected] holds the ids of the chosen ones; [onAdd] is for "Add tag…". */
@Composable
fun TagField(tags: List<Tag>, selected: Set<Long>, onToggle: (Long) -> Unit, onAdd: () -> Unit) {
    Text(stringResource(R.string.form_tags), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (tag in tags) BrandFilterChip(selected = tag.id in selected, onClick = { onToggle(tag.id) }, label = { Text(tag.name) })
        AssistChip(onClick = onAdd, label = { Text(stringResource(R.string.form_tag_add)) })
    }
}

/** [ids] without the tags that are not in [tags], which is null until the list is loaded: a tag may be deleted while a form is open. */
internal fun existingTagIds(ids: Set<Long>, tags: List<Tag>?): Set<Long> {
    val known = tags?.mapTo(HashSet()) { it.id } ?: return ids
    return ids.filterTo(LinkedHashSet()) { it in known }
}
