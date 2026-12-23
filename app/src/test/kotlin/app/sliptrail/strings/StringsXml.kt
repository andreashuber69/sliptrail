package app.sliptrail.strings

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/** A string resource, or a plural one with the text of each quantity. [translatable] is false for text that every language shares. */
internal sealed class Entry(val name: String, val translatable: Boolean) {
    class Str(name: String, translatable: Boolean, val text: String) : Entry(name, translatable)

    class Plurals(name: String, translatable: Boolean, val items: Map<String, String>) : Entry(name, translatable)
}

/** The `<string>` and `<plurals>` of a strings.xml, by name, with the texts as the app shows them (Android's escapes undone). */
internal fun parseStrings(file: File): Map<String, Entry> {
    val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
    val entries = linkedMapOf<String, Entry>()
    val children = root.childNodes
    for (i in 0 until children.length) {
        val element = children.item(i) as? Element ?: continue
        val name = element.getAttribute("name")
        val translatable = element.getAttribute("translatable") != "false"
        val entry = when (element.tagName) {
            "string" -> Entry.Str(name, translatable, unescape(element.textContent))
            "plurals" -> Entry.Plurals(
                name,
                translatable,
                (0 until element.childNodes.length).mapNotNull { element.childNodes.item(it) as? Element }
                    .associate { it.getAttribute("quantity") to unescape(it.textContent) },
            )
            else -> error("${file.name}: <${element.tagName} name=\"$name\"> is not a string or plurals")
        }
        check(entries.put(name, entry) == null) { "${file.name}: $name is defined twice" }
    }
    return entries
}

/** What aapt makes of the text of a resource: white space collapsed unless quoted, quotes dropped, backslash escapes undone. */
internal fun unescape(raw: String): String {
    val out = StringBuilder()
    var quoted = false
    var i = 0
    val text = raw.trim()
    while (i < text.length) {
        val c = text[i]
        when {
            c == '"' -> quoted = !quoted
            c == '\\' && i + 1 < text.length -> {
                i++
                when (val e = text[i]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'u' -> { out.append(text.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                    else -> out.append(e)
                }
            }
            !quoted && c.isWhitespace() -> {
                if (out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
                while (i + 1 < text.length && text[i + 1].isWhitespace()) i++
            }
            else -> out.append(c)
        }
        i++
    }
    return out.toString()
}

/** A format specifier of a text: its position (null if it has none) and what it formats. */
internal data class Placeholder(val position: Int?, val conversion: Char)

private val SPECIFIER = Regex("%(?:(\\d+)\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?([a-zA-Z%])")

internal fun placeholders(text: String): List<Placeholder> =
    SPECIFIER.findAll(text).filter { it.groupValues[2] != "%" && it.groupValues[2] != "n" }
        .map { Placeholder(it.groupValues[1].toIntOrNull(), it.groupValues[2][0]) }.toList()
