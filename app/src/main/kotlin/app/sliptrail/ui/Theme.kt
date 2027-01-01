package app.sliptrail.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/** The icon's green (also `ic_launcher_background`), the same in light and dark. */
val BrandGreen = Color(0xFF14573D)

/** The icon's amber, the color of its scan corners. The scan outline uses it: it shows over any camera image, in light and dark. */
val BrandAmber = Color(0xFFF5B52E)

// Tonal palettes of Material 3's tones, made once from #14573D (primary, neutrals) and #F5B52E (secondary, tertiary); the
// primary is the green itself in light and the lighter green in dark, for small text and outlines, and the primary container,
// which standard controls such as a floating button or a time picker's selected hour use, is the green with white text in
// both. Contrast is checked in ThemeContrastTest.
internal val LightColors = lightColorScheme(
    primary = BrandGreen, onPrimary = Color(0xFFFFFFFF), primaryContainer = BrandGreen, onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF8ED5B1),
    secondary = Color(0xFF78591A), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFFFDEA8), onSecondaryContainer = Color(0xFF271900),
    tertiary = Color(0xFF7C5800), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFFFDEA8), onTertiaryContainer = Color(0xFF271900),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7FAF5), onBackground = Color(0xFF181D1A), surface = Color(0xFFF7FAF5), onSurface = Color(0xFF181D1A),
    surfaceVariant = Color(0xFFDCE5DD), onSurfaceVariant = Color(0xFF404943), outline = Color(0xFF707973), outlineVariant = Color(0xFFC0C9C1),
    inverseSurface = Color(0xFF2D312E), inverseOnSurface = Color(0xFFEEF2ED),
    surfaceDim = Color(0xFFD7DBD6), surfaceBright = Color(0xFFF7FAF5), surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5EF), surfaceContainer = Color(0xFFEBEFEA), surfaceContainerHigh = Color(0xFFE5E9E4),
    surfaceContainerHighest = Color(0xFFE0E3DE),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF8ED5B1), onPrimary = Color(0xFF003825), primaryContainer = BrandGreen, onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF226A4D),
    secondary = Color(0xFFEAC077), onSecondary = Color(0xFF422D00), secondaryContainer = Color(0xFF5E4202), onSecondaryContainer = Color(0xFFFFDEA8),
    tertiary = Color(0xFFFFBA23), onTertiary = Color(0xFF422D00), tertiaryContainer = Color(0xFF5E4200), onTertiaryContainer = Color(0xFFFFDEA8),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF101412), onBackground = Color(0xFFE0E3DE), surface = Color(0xFF101412), onSurface = Color(0xFFE0E3DE),
    surfaceVariant = Color(0xFF404943), onSurfaceVariant = Color(0xFFC0C9C1), outline = Color(0xFF8A938C), outlineVariant = Color(0xFF404943),
    inverseSurface = Color(0xFFE0E3DE), inverseOnSurface = Color(0xFF2D312E),
    surfaceDim = Color(0xFF101412), surfaceBright = Color(0xFF363A37), surfaceContainerLowest = Color(0xFF0B0F0D),
    surfaceContainerLow = Color(0xFF181D1A), surfaceContainer = Color(0xFF1C211E), surfaceContainerHigh = Color(0xFF262B28),
    surfaceContainerHighest = Color(0xFF313633),
)

/**
 * The icon's green and amber, light or dark as the system selects. `labelLarge`, the style of every button's label, is
 * centered, as a large font wraps a label that has no room for one line.
 */
@Composable
fun LedgerTheme(content: @Composable () -> Unit) {
    val type = Typography()
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = type.copy(
            labelLarge = type.labelLarge.copy(textAlign = TextAlign.Center),
            headlineSmall = type.headlineSmall.copy(hyphens = Hyphens.Auto),
        ),
        content = content,
    )
}

private val MIN_TITLE_SIZE = 12.sp

/** The top bar in the primary container, the icon's green with white title and icons in light and dark. A title too long for its line gets smaller, and one that still does not fit then takes two lines, so that no large font breaks it inside a word. */
@Composable
fun LedgerTopAppBar(
    title: String,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    TopAppBar(
        title = {
            var wraps by remember(title) { mutableStateOf(false) }
            if (wraps) {
                Text(title, fontSize = MIN_TITLE_SIZE, lineHeight = MIN_TITLE_SIZE * 1.2f, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else {
                Text(
                    title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = MIN_TITLE_SIZE, maxFontSize = LocalTextStyle.current.fontSize),
                    onTextLayout = { wraps = it.isLineEllipsized(0) },
                )
            }
        },
        navigationIcon = navigationIcon,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            navigationIconContentColor = content,
            titleContentColor = content,
            actionIconContentColor = content,
        ),
    )
}

/** A text button in a top bar: it takes the bar's content color, where a plain TextButton would be the primary color, dark green in light mode. */
@Composable
fun BarTextButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val color = LocalContentColor.current
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = color, disabledContentColor = color.copy(alpha = 0.38f)),
        content = content,
    )
}

/** A filled button in the primary container, the icon's green with white text in light and dark; a plain Button would be the light green in dark mode. */
@Composable
fun BrandButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        content = content,
    )
}

/** A choice chip that is the primary container, the icon's green with white text, when selected; its outline is the theme's primary, which in dark mode is the light green that shows against the page. */
@Composable
fun BrandFilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected, selectedBorderColor = MaterialTheme.colorScheme.primary),
    )
}

/** For a sentence with an amount in it: lines of about the same length tend to keep the amount with its currency. */
fun TextStyle.balanced() = copy(lineBreak = LineBreak.Heading)
