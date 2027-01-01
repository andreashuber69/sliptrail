package app.sliptrail.data

/** The people who can pay an expense, besides the user and the account itself. */
class PersonRepository(private val dao: PersonDao) {
    /** Everyone but the user, by name. */
    val others = dao.observeOthers()

    /** Returns the new person's id, or null when another one already has the name. */
    suspend fun create(name: String): Long? = dao.createUnique(requireName(name))

    /** Returns false, and renames nothing, when another person already has the name. The user has no name to change. */
    suspend fun rename(id: Long, name: String): Boolean {
        require(id != USER_ID) { "The user has no name" }
        return dao.renameUnique(id, requireName(name))
    }

    /** Whether an expense or a payback names the person, so that [delete] would leave them. */
    suspend fun isNamed(id: Long): Boolean = dao.isNamed(id)

    /**
     * Returns false, and deletes nobody, when an expense or a payback names the person: without them, what they paid would
     * count as paid by the account.
     */
    suspend fun delete(id: Long): Boolean = dao.deleteUnused(id) > 0
}
