package app.sliptrail.data

import androidx.room3.ColumnInfo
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
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = Person::class,
            parentColumns = ["id"],
            childColumns = ["paidById"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SubmittedReport::class,
            parentColumns = ["id"],
            childColumns = ["reportId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("accountId", "date"), Index("categoryId"), Index("paidById"), Index("reportId")],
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
    /** The shop or business the receipt is from, as read or typed; empty when unknown. */
    val merchant: String = "",
    /** Null for none; deleting the category leaves the expense without one. */
    val categoryId: Long? = null,
    /**
     * How the receipt was scanned; null for an expense typed in by hand. Its columns are all null or all set. Its photo
     * counts describe the first page.
     */
    @Embedded(prefix = "scan_") val scan: ScanRecord? = null,
    /** The person who paid with their own money; null when the account paid, which leaves nothing to pay back. */
    val paidById: Long? = null,
    /** The report it was last submitted in; null when it never was. */
    val reportId: Long? = null,
    /** True when the account refused to pay it back: it is no longer owed and goes into no further report. */
    @ColumnInfo(defaultValue = "0") val notReimbursed: Boolean = false,
    /** True when the user hid it after it was paid back. Its photos are deleted then ([ExpensePhoto.removed]). */
    @ColumnInfo(defaultValue = "0") val hidden: Boolean = false,
) {
    /** True while a conversion is needed but no rate is known; the same test as [ExpenseDao.pendingRate]. */
    fun isRatePending(accountCurrency: String) = rate == null && currency != accountCurrency
}
