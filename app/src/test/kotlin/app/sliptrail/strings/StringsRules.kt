package app.sliptrail.strings

/** The plural forms that CLDR gives each language, by its code without a region; a language that is added needs its row here. */
internal val PLURAL_FORMS = mapOf(
    "en" to setOf("one", "other"),
    "de" to setOf("one", "other"),
)

/** The language tag of a `values-xx` or `values-xx-rYY` folder: "de" or "de-CH". */
internal fun folderTag(folder: String) = folder.removePrefix("values-").replace("-r", "-")

/**
 * What is wrong with the strings of [language], a tag such as "de" or "de-CH", next to the [english] ones, one sentence each; empty if
 * nothing. A language with a region only adds what differs from the language without it and so may leave out any text: Android falls
 * back to the language's own.
 */
internal fun problems(language: String, english: Map<String, Entry>, translated: Map<String, Entry>): List<String> = buildList {
    val forms = PLURAL_FORMS[language.substringBefore('-')]
    if (forms == null) add("$language: the plural forms of the language are not in PLURAL_FORMS")
    val needed = english.filterValues { it.translatable }
    if ('-' !in language) for (name in needed.keys - translated.keys) add("$language: $name is missing")
    for (name in translated.keys - english.keys) add("$language: $name is not in the English file")
    for ((name, source) in needed) {
        val entry = translated[name] ?: continue
        when {
            source is Entry.Str && entry is Entry.Str -> if (placeholders(source.text).shape() != placeholders(entry.text).shape()) {
                add("$language: $name takes ${placeholders(entry.text)}, the English text ${placeholders(source.text)}")
            }
            source is Entry.Plurals && entry is Entry.Plurals -> {
                if (forms != null && entry.items.keys != forms) add("$language: $name has the forms ${entry.items.keys}, the language needs $forms")
                val full = placeholders(source.items.getValue("other")).shape()
                for ((quantity, text) in entry.items) {
                    val used = placeholders(text).shape()
                    val allowed = if (quantity == "other") used == full else full.containsAll(used)
                    if (!allowed) add("$language: $name ($quantity) takes ${placeholders(text)}, the English text ${placeholders(source.items.getValue("other"))}")
                }
            }
            else -> add("$language: $name is a different kind of resource than in English")
        }
    }
}

private fun Entry.texts() = when (this) {
    is Entry.Str -> listOf(text)
    is Entry.Plurals -> items.toSortedMap().values.toList()
}

/** What German writes and Swiss German does not: ß, the quotation marks „…“ and the comma of a number such as 1,0710. */
private val NOT_SWISS = Regex("""[ß„“]|\d,\d""")

/** [text], in German, as Swiss German writes it: ss for ß, «…» for „…“ and a decimal point in a number such as 1,0710. */
private fun swissSpelling(text: String) = text.replace("ß", "ss").replace('„', '«').replace('“', '»').replace(Regex("""(\d),(\d)"""), "$1.$2")

/**
 * What is wrong with the Swiss German texts [swiss] next to the German ones: a German text with ß, „…“ or a decimal comma needs
 * a Swiss one, and a Swiss one is the German text in the Swiss spelling, so that a German text cannot change without it.
 */
internal fun swissProblems(german: Map<String, Entry>, swiss: Map<String, Entry>): List<String> = buildList {
    for ((name, entry) in german) {
        if (name !in swiss && entry.texts().any(NOT_SWISS::containsMatchIn)) add("de-CH: $name has ß, „…“ or a decimal comma in German and needs a text of its own")
    }
    for ((name, entry) in swiss) {
        if (entry.texts().any(NOT_SWISS::containsMatchIn)) add("de-CH: $name still has ß, „…“ or a decimal comma")
        val source = german[name] ?: continue
        if (source.texts().map(::swissSpelling) != entry.texts()) add("de-CH: $name is not the German text with ss, «…» and decimal points")
    }
}

/** The placeholders of a text as a sorted list: the order may differ between languages, if they have positions. */
private fun List<Placeholder>.shape() = map { it.position to it.conversion }.sortedBy { (position, conversion) -> "${position ?: 0}$conversion" }

/** What is wrong with the English file itself: two or more placeholders must have positions, so that a translation may reorder them. */
internal fun problems(english: Map<String, Entry>): List<String> = buildList {
    for (entry in english.values) {
        val texts = when (entry) {
            is Entry.Str -> listOf(entry.text)
            is Entry.Plurals -> {
                if (entry.items["other"] == null) add("${entry.name} has no \"other\" form")
                entry.items.values.toList()
            }
        }
        for (text in texts) {
            val found = placeholders(text)
            if (found.size > 1 && found.any { it.position == null }) add("${entry.name}: more than one placeholder needs positions (%1\$s, %2\$d)")
        }
    }
}
