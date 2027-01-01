package app.sliptrail.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * An entry of a menu, as wide as its text as long as the screen has room. Material's DropdownMenuItem stops at 280 dp, which
 * breaks a label in two at a large font; apart from that this looks like it.
 */
@Composable
fun MenuItem(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val colors = MenuDefaults.itemColors()
    Box(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).sizeIn(minWidth = 112.dp, minHeight = 48.dp).padding(horizontal = 12.dp),
        Alignment.CenterStart,
    ) {
        Text(
            text,
            color = if (enabled) colors.textColor else colors.disabledTextColor,
            textAlign = TextAlign.Start,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
