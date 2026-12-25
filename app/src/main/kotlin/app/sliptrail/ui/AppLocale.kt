package app.sliptrail.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/**
 * The one source of the locale that the app's numbers, dates, currency names and reports follow: the first language of
 * the activity's configuration, which carries the language chosen for the app alone and changes with it.
 * `Locale.getDefault()` is no source, since the process's default can differ from the configuration (in flow 33 it went
 * back to English while an expense was typed in), so nothing in `:app` calls it but this object.
 */
object AppLocale {
    fun of(configuration: Configuration): Locale = configuration.locales[0] ?: Locale.getDefault()

    /** The locale of the activity that composes, read again when its configuration changes. */
    @Composable
    @ReadOnlyComposable
    fun current(): Locale = of(LocalConfiguration.current)
}
