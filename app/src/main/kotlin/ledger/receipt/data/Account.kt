package ledger.receipt.data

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
)
