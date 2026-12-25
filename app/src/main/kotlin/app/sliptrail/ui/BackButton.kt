package app.sliptrail.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.res.stringResource
import app.sliptrail.R

/** The arrow that leaves a screen: a 24 dp icon in Material's 48 dp touch target. */
@Composable
fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = Color.Unspecified) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled, colors = backButtonColors(tint)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
    }
}

/**
 * An unspecified [tint] is the content colour of the bar the arrow is in. It has to be looked up here: Material takes an unspecified colour
 * from the default colours that it keeps in the ColorScheme, which here lives as long as the process and which the first icon button to ask
 * filled with its own content colour, so after the camera's arrow outside any bar (black), every arrow in a green bar was black.
 */
@Composable
internal fun backButtonColors(tint: Color): IconButtonColors = IconButtonDefaults.iconButtonColors(contentColor = tint.takeOrElse { LocalContentColor.current })
