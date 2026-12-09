package ledger.receipt.data

import java.math.BigDecimal
import java.time.LocalDate

class ExpenseRepository(private val dao: ExpenseDao) {
    fun observeByAccount(accountId: Long) = dao.observeByAccount(accountId)

    fun observe(id: Long) = dao.observe(id)

    suspend fun get(id: Long) = dao.get(id)

    suspend fun pendingRate() = dao.pendingRate()

    suspend fun add(expense: Expense): Long = dao.insert(expense.copy(currency = requireCurrency(expense.currency)))

    suspend fun update(edit: ExpenseEdit) = dao.update(edit.copy(currency = requireCurrency(edit.currency)))

    suspend fun delete(id: Long) = dao.delete(id)

    /** Returns false when the expense changed, or got a typed rate, since the lookup for it started. */
    suspend fun setFetchedRate(id: Long, date: LocalDate, currency: String, rate: BigDecimal): Boolean =
        dao.setFetchedRate(id, date, currency, rate) > 0

    suspend fun setManualRate(id: Long, rate: BigDecimal) = dao.setManualRate(id, rate)

    suspend fun clearRate(id: Long) = dao.clearRate(id)
}
