package ledger.receipt.data

class AccountRepository(private val dao: AccountDao) {
    val accounts = dao.observeAll()

    suspend fun get(id: Long) = dao.get(id)

    /** Returns the new account's id, or null when another account already has the name. */
    suspend fun create(name: String, currency: String): Long? =
        dao.insert(Account(name = requireName(name), currency = requireCurrency(currency))).takeIf { it > 0 }

    /**
     * Returns false, and renames nothing, when another account already has the name. The currency stays: the
     * converted amounts of the account's expenses depend on it.
     */
    suspend fun rename(id: Long, name: String): Boolean = dao.rename(id, requireName(name)) > 0

    /** Returns false, and deletes nothing, while the account still has expenses. */
    suspend fun delete(id: Long): Boolean = dao.deleteIfEmpty(id) > 0

    private fun requireName(name: String) = name.trim().also { require(it.isNotEmpty()) { "Name is blank" } }
}
