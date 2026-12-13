package app.sliptrail.data

import androidx.room3.ColumnTypeConverter
import app.sliptrail.core.Share
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Text columns keep the database readable and let ISO dates sort and compare as strings. */
class Converters {
    @ColumnTypeConverter
    fun toText(date: LocalDate): String = date.toString()

    @ColumnTypeConverter
    fun toDate(text: String): LocalDate = LocalDate.parse(text)

    @ColumnTypeConverter
    fun toText(time: LocalTime): String = time.toString()

    @ColumnTypeConverter
    fun toTime(text: String): LocalTime = LocalTime.parse(text)

    /** ISO 8601 in UTC, like "2026-12-13T08:30:12Z". */
    @ColumnTypeConverter
    fun toText(instant: Instant): String = instant.toString()

    @ColumnTypeConverter
    fun toInstant(text: String): Instant = Instant.parse(text)

    @ColumnTypeConverter
    fun toText(number: BigDecimal): String = number.toPlainString()

    @ColumnTypeConverter
    fun toNumber(text: String): BigDecimal = BigDecimal(text)

    /** "1/3": numerator and denominator, never a float. */
    @ColumnTypeConverter
    fun toText(share: Share): String = share.toString()

    @ColumnTypeConverter
    fun toShare(text: String): Share = requireNotNull(Share.parse(text)) { "Not a share: $text" }
}
