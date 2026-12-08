package ledger.receipt.selftest

/**
 * Summarizes a native crash record in the format of Android's tombstone.proto: the signal, the
 * abort message, the crashing thread's top frames and the process's last warnings and errors.
 */
internal fun summarizeTombstone(bytes: ByteArray): String {
    val tombstone = Proto(bytes)
    val signal = tombstone.messages(10).firstOrNull()
    val thread = tombstone.messages(16).firstOrNull { it.varint(1) == tombstone.varint(6) }?.messages(2)?.firstOrNull()
    val frames = thread?.messages(4).orEmpty().take(12).map { frame ->
        val function = frame.string(4).orEmpty().ifEmpty { "pc %x".format(frame.varint(1) ?: 0) }
        "  $function (${frame.string(6).orEmpty().substringAfterLast('/')})"
    }
    val logs = tombstone.messages(18).flatMap { it.messages(2) }
        .filter { (it.varint(4) ?: 0) >= WARN }
        .sortedBy { it.string(1) }
        .takeLast(12)
        .map { "  ${it.string(5)}: ${it.string(6)?.trim()}" }
    return buildList {
        add("signal ${signal?.string(2)} (${signal?.string(4)})")
        tombstone.string(14)?.let { add("abort: $it") }
        tombstone.messages(15).mapNotNullTo(this) { cause -> cause.string(1)?.let { "cause: $it" } }
        if (frames.isNotEmpty()) add("backtrace of ${thread?.string(2)}:\n${frames.joinToString("\n")}")
        if (logs.isNotEmpty()) add("log:\n${logs.joinToString("\n")}")
    }.joinToString("\n")
}

private const val WARN = 5

/** Just enough of the protobuf wire format to read a tombstone. */
private class Proto(bytes: ByteArray) {
    private val fields: List<Pair<Int, Any>> = buildList {
        var i = 0
        fun varint(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val b = bytes[i++].toInt()
                value = value or ((b and 0x7f).toLong() shl shift)
                if (b >= 0) return value
                shift += 7
            }
        }
        while (i < bytes.size) {
            val key = varint().toInt()
            when (key and 7) {
                0 -> add((key ushr 3) to varint())
                1 -> i += 8
                2 -> {
                    val length = varint().toInt()
                    add((key ushr 3) to bytes.copyOfRange(i, i + length))
                    i += length
                }
                5 -> i += 4
                else -> error("Unsupported wire type in field ${key ushr 3}")
            }
        }
    }

    fun varint(number: Int) = fields.firstOrNull { it.first == number }?.second as? Long

    fun string(number: Int) = (fields.firstOrNull { it.first == number }?.second as? ByteArray)?.decodeToString()

    fun messages(number: Int) = fields.filter { it.first == number }.mapNotNull { (it.second as? ByteArray)?.let(::Proto) }
}
