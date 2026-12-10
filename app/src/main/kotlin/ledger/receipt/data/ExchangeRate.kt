package ledger.receipt.data

import androidx.room3.Entity
import java.math.BigDecimal
import java.time.LocalDate

/** The fetched rate for converting [base] to [quote] on [date]; kept so that no lookup repeats. */
@Entity(primaryKeys = ["date", "base", "quote"])
data class ExchangeRate(
    val date: LocalDate,
    val base: String,
    val quote: String,
    val rate: BigDecimal,
)
