package app.sliptrail.data

import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import app.sliptrail.core.Share
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("accountId", "date")],
)
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    /** Receipt date and time as printed, without a time zone. */
    val date: LocalDate,
    val time: LocalTime? = null,
    /** Receipt total in the minor units of [currency]. */
    val amountMinor: Long,
    /** ISO 4217 code of the receipt's currency. */
    val currency: String,
    /** The part of the receipt that counts in reports and totals; [amountMinor] stays the whole receipt. */
    val share: Share = Share.ALL,
    /**
     * Units of the account's currency per unit of [currency]. Null while the rate is pending, and when
     * [currency] is the account's currency.
     */
    val rate: BigDecimal? = null,
    /** True when the user typed [rate]: an edit of [date] keeps it, and fetched rates skip it. */
    val rateManual: Boolean = false,
    val comment: String = "",
    /** Relative to the app's files directory, so that a restored backup finds it on any device. */
    val photoPath: String? = null,
    /** The recognized lines with their boxes and angles, in `OcrLine.format` form, for the misread export. */
    val ocrText: String? = null,
    /** How the receipt was scanned; null for an expense typed in by hand. Its columns are all null or all set. */
    @Embedded(prefix = "scan_") val scan: ScanRecord? = null,
) {
    /** True while a conversion is needed but no rate is known; the same test as [ExpenseDao.pendingRate]. */
    fun isRatePending(accountCurrency: String) = rate == null && currency != accountCurrency
}
