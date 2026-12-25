package app.sliptrail.text

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources

/**
 * A text that code without a context makes: a string or plural resource and its arguments, turned into a string only
 * when it is shown, so that it comes out in the language that applies then. An argument may be a [UiText] itself.
 * No sentence is built from pieces; a text that is made of several is one resource that takes them as arguments.
 */
sealed interface UiText {
    fun resolve(resources: Resources): String

    data class Res(@StringRes private val id: Int, private val args: List<Any>) : UiText {
        override fun resolve(resources: Resources): String = resources.getString(id, *resolved(args, resources))
    }

    /** A text that counts something: the plural resource [id] in the form that [count] needs; [count] is its first argument. */
    data class Plural(@PluralsRes private val id: Int, private val count: Int, private val args: List<Any>) : UiText {
        override fun resolve(resources: Resources): String = resources.getQuantityString(id, count, count, *resolved(args, resources))
    }

    /** Texts that read one after the other, [separator] between them: each is a sentence of its own. */
    data class Joined(private val parts: List<UiText>, private val separator: String) : UiText {
        override fun resolve(resources: Resources): String = parts.joinToString(separator) { it.resolve(resources) }
    }
}

fun uiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Res(id, args.toList())

/** The plural resource [id] for [count], whose own arguments follow [count] as `%2$s` and on. */
fun uiPlural(@PluralsRes id: Int, count: Int, vararg args: Any): UiText = UiText.Plural(id, count, args.toList())

/** The [parts] as one text, [separator] between them, or null if there are none. */
fun joinedText(parts: List<UiText>, separator: String = " "): UiText? = if (parts.isEmpty()) null else UiText.Joined(parts, separator)

private fun resolved(args: List<Any>, resources: Resources): Array<Any> = Array(args.size) { (args[it] as? UiText)?.resolve(resources) ?: args[it] }

/** The text in the language of the activity that composes, read again when its configuration changes. */
@Composable
@ReadOnlyComposable
fun UiText.asString(): String = resolve(LocalResources.current)
