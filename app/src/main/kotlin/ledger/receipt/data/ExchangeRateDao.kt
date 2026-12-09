package ledger.receipt.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import java.math.BigDecimal
import java.time.LocalDate

@Dao
interface ExchangeRateDao {
    @Query("SELECT rate FROM ExchangeRate WHERE date = :date AND base = :base AND quote = :quote")
    suspend fun find(date: LocalDate, base: String, quote: String): BigDecimal?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rate: ExchangeRate)
}
