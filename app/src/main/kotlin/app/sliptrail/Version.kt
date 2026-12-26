package app.sliptrail

/** A version as the release is titled: the version name and the version code, such as 1.4.0.41. */
fun fullVersion(name: String?, code: Long) = "${name.orEmpty()}.$code"
