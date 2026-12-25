package app.sliptrail.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.sliptrail.R

/** The arrow that leaves a screen: a 24 dp icon in Material's 48 dp touch target. */
@Composable
fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = Color.Unspecified) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled, colors = backButtonColors(tint)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
    }
}

@Composable
internal fun backButtonColors(tint: Color): IconButtonColors = IconButtonDefaults.iconButtonColors(contentColor = tint)
