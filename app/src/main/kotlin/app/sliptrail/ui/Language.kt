package app.sliptrail.ui

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.annotation.StringRes
import app.sliptrail.R
import app.sliptrail.core.report.ReportTexts
import app.sliptrail.core.report.reportLocale
import app.sliptrail.core.report.reportTexts
import java.util.Locale

/**
 * A language that the app has texts in: a `values-xx` folder, an entry in `locales_config.xml` and one in `reportTexts` of
 * `:core`. English is the source of the texts. A language is named in itself, so that it can be found whatever the app is set to.
 */
enum class Language(val tag: String, @StringRes val label: Int) {
    ENGLISH("en", R.string.language_english),
    GERMAN("de", R.string.language_german),
}

/** The language chosen for the app alone, in Settings or on Android's own language page; null while the system's language applies. */
fun Context.appLanguage(): Language? {
    val chosen = getSystemService(LocaleManager::class.java).applicationLocales
    return if (chosen.isEmpty) null else Language.entries.firstOrNull { it.tag == chosen[0].language }
}

/** Switches the whole app to [language], or back to the system's if null. Android restarts the activity, as for a turn of the phone. */
fun Context.setAppLanguage(language: Language?) {
    getSystemService(LocaleManager::class.java).applicationLocales =
        if (language == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
}

/** How a report writes its numbers and months ([locale]) and what its headings and notes say ([texts]). */
class ReportWords(val locale: Locale, val texts: ReportTexts)

/** The words of a report in [language], or in the app's own language, whose locale is [app], if [language] is null. */
fun reportWords(language: Language?, app: Locale) =
    if (language == null) ReportWords(app, reportTexts(app.language)) else ReportWords(reportLocale(language.tag, app), reportTexts(language.tag))
