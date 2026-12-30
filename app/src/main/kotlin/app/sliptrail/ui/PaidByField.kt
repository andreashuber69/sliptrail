package app.sliptrail.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.sliptrail.R
import app.sliptrail.data.Account
import app.sliptrail.data.Person
import app.sliptrail.data.USER_ID

/** What the field offers: the account, the user, another person, or a new one. */
private sealed interface Payer {
    data class Known(val id: Long?) : Payer

    data object Add : Payer
}

/**
 * The picker of who paid an expense of [account]: [selected] is null for the account, else a person's id. [others] are the
 * people besides the user; [onAdd] is for "Add person…".
 */
@Composable
internal fun PaidByField(account: Account, others: List<Person>, selected: Long?, onSelect: (Long?) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val names = others.associate { it.id to it.name }
    DropdownField<Payer>(
        label = stringResource(R.string.form_paid_by),
        value = Payer.Known(selected),
        options = (listOf(null, USER_ID) + others.map { it.id }).map { Payer.Known(it) } + Payer.Add,
        text = {
            when (it) {
                Payer.Add -> stringResource(R.string.form_paid_by_add)
                is Payer.Known -> when (it.id) {
                    null -> stringResource(R.string.form_paid_by_account, account.name)
                    USER_ID -> stringResource(R.string.form_paid_by_me)
                    // Empty only until the people are read.
                    else -> names[it.id].orEmpty()
                }
            }
        },
        onSelect = {
            when (it) {
                Payer.Add -> onAdd()
                is Payer.Known -> onSelect(it.id)
            }
        },
        modifier = modifier,
        enabled = enabled,
    )
}
