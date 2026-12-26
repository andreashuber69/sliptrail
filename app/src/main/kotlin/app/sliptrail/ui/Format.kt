package app.sliptrail.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

fun formatDate(date: LocalDate, locale: Locale): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)

/** The time in 12 or 24-hour form as the system setting says (Settings, System, Date and time), laid out as the locale does. */
@Composable
fun formatTime(time: LocalTime, locale: Locale): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm")
    return DateTimeFormatter.ofPattern(pattern, locale).format(time)
}

fun formatMonth(month: YearMonth, locale: Locale): String = DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(month)
