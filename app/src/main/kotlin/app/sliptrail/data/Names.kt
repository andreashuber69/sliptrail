package app.sliptrail.data

/** A name of an account, a category or a tag, without the spaces around it, which must not be blank. */
internal fun requireName(name: String) = name.trim().also { require(it.isNotEmpty()) { "Name is blank" } }
