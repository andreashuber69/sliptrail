package ledger.receipt.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable

/** The ⋮ button that opens an overflow menu: a 24 dp icon in Material's 48 dp touch target. */
@Composable
fun OverflowButton(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Default.MoreVert, contentDescription = description) }
}
