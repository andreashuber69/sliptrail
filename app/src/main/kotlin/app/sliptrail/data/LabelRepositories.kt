package app.sliptrail.data

/** The categories that expenses can have, one list for the whole app. */
class CategoryRepository(private val dao: CategoryDao) {
    val categories = dao.observeAll()

    /** Returns the new category's id, or null when another category already has the name. */
    suspend fun create(name: String): Long? = dao.insert(Category(name = requireName(name))).takeIf { it > 0 }

    /** Returns false, and renames nothing, when another category already has the name. */
    suspend fun rename(id: Long, name: String): Boolean = dao.rename(id, requireName(name)) > 0

    suspend fun expenseCount(id: Long) = dao.expenseCount(id)

    /** Deletes the category and leaves its expenses without one. */
    suspend fun delete(id: Long) = dao.delete(id)
}

/** The tags that expenses can have, one list for the whole app. */
class TagRepository(private val dao: TagDao) {
    val tags = dao.observeAll()

    /** Returns the new tag's id, or null when another tag already has the name. */
    suspend fun create(name: String): Long? = dao.insert(Tag(name = requireName(name))).takeIf { it > 0 }

    /**
     * The id of the tag named [name], which is created when there is none. Case is ignored here, not by the database,
     * whose NOCASE folds only the letters A to Z.
     */
    suspend fun idOf(name: String): Long = requireName(name).let { n ->
        dao.all().firstOrNull { it.name.equals(n, ignoreCase = true) }?.id ?: create(n) ?: checkNotNull(dao.idOf(n))
    }

    /** Returns false, and renames nothing, when another tag already has the name. */
    suspend fun rename(id: Long, name: String): Boolean = dao.rename(id, requireName(name)) > 0

    suspend fun expenseCount(id: Long) = dao.expenseCount(id)

    /** Deletes the tag and takes it from every expense that has it. */
    suspend fun delete(id: Long) = dao.delete(id)
}
