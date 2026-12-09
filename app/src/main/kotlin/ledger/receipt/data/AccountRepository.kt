package ledger.receipt.data

class AccountRepository(private val dao: AccountDao) {
    val accounts = dao.observeAll()

    suspend fun get(id: Long) = dao.get(id)

    suspend fun create(name: String, currency: String): Long =
        dao.insert(Account(name = requireName(name), currency = requireCurrency(currency)))

    /** The currency stays: the converted amounts of the account's expenses depend on it. */
    suspend fun rename(id: Long, name: String) = dao.rename(id, requireName(name))

    /** Returns false, and deletes nothing, while the account still has expenses. */
    suspend fun delete(id: Long): Boolean = dao.deleteIfEmpty(id) > 0

    private fun requireName(name: String) = name.trim().also { require(it.isNotEmpty()) { "Name is blank" } }
}
