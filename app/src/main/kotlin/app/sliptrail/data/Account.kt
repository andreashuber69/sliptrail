package app.sliptrail.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** Expenses are booked to an account, which has one ISO 4217 [currency]. */
@Entity(indices = [Index("name", unique = true)])
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val currency: String,
    @ColumnInfo(defaultValue = "OFF") val tracking: Tracking = Tracking.OFF,
)

/** Whether an account keeps track of who has to be paid back, and who usually pays its expenses. */
enum class Tracking {
    /** Nothing about it shows, and new expenses count as paid by the account. */
    OFF,

    /** The user pays and the account pays back, as an employer does. */
    USER_PAYS,

    /** The account pays, as a household's does, and a person only now and then. */
    ACCOUNT_PAYS;

    /** Who paid a new expense unless the user says otherwise; null for the account. */
    val usualPayer: Long? get() = if (this == USER_PAYS) USER_ID else null
}
