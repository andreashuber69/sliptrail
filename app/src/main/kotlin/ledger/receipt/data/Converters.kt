package ledger.receipt.data

import androidx.room3.ColumnTypeConverter
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import ledger.receipt.core.Share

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
