package com.nmd.assistantkit.text

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.util.IllegalFormatException

/**
 * User text that arises **without** a [Context] and is resolved only in the interface.
 *
 * Reason: ViewModels and the API layer must hold no
 * [Context] and create no finished strings. They deliver a [UiText]; the composable level makes the
 * text to be displayed out of it over [asString]. That keeps the language switch at runtime correct
 * and ViewModels testable.
 *
 * Three forms:
 *  - [StringResource] - an entry from `res/values/strings.xml`, optionally with format arguments.
 *  - [PluralResource] - an entry that reads differently depending on a count.
 *  - [DynamicString] - a text that arose at runtime, typically an error message that the backend
 *    already delivers in German.
 */
sealed interface UiText {

    /**
     * Text that is already present as a string - such as the message from the error body of an API
     * answer. Is passed through unchanged.
     */
    data class DynamicString(val value: String) : UiText

    /**
     * Reference to a string entry from the resources.
     *
     * [formatArgs] are passed on to `Context.getString`. An argument may itself be a [UiText]; it is
     * resolved before being inserted.
     *
     * Deliberately a `class` with self-written [equals]/[hashCode]: a `data class` would compare the
     * `vararg` array by identity, whereby two messages with the same content would count as
     * different - in a `StateFlow` the same error would then be triggered twice.
     */
    class StringResource(
        @param:StringRes val resId: Int,
        vararg val formatArgs: Any
    ) : UiText {

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as StringResource

            if (resId != other.resId) return false
            if (!formatArgs.contentDeepEquals(other.formatArgs)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = resId
            result = 31 * result + formatArgs.contentDeepHashCode()
            return result
        }
    }

    /**
     * Reference to a plural entry.
     *
     * **Why this exists.** "1 Minuten" is the kind of mistake that makes a careful app look
     * careless, and no amount of formatting fixes it: German needs two forms, Polish and Czech need
     * four. Only `getQuantityString` knows which one applies, and only the platform knows the rules
     * per language.
     *
     * [quantity] decides the form; it is passed **again** in [formatArgs] when the number is also
     * meant to appear in the text. Android keeps those two apart on purpose - "in einer Stunde"
     * picks its form from a 1 that it never prints.
     */
    class PluralResource(
        @param:PluralsRes val resId: Int,
        val quantity: Int,
        vararg val formatArgs: Any
    ) : UiText {

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as PluralResource

            if (resId != other.resId) return false
            if (quantity != other.quantity) return false
            if (!formatArgs.contentDeepEquals(other.formatArgs)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = resId
            result = 31 * result + quantity
            result = 31 * result + formatArgs.contentDeepHashCode()
            return result
        }
    }

    /**
     * Resolves the text with a [Context] - for places outside the composition (snackbar host,
     * notifications, `Activity` code).
     *
     * **Why the formatting is caught.** A text with `%1$d` and no argument does not come back
     * shortened, it throws - and a text is resolved while a screen is being drawn, so the throw
     * takes the screen with it. That happened once, from the history: a stored line came back
     * without its arguments and opening the list crashed the app. A text that cannot be formatted
     * is now shown without its arguments, which reads oddly but stays a screen.
     */
    fun asString(context: Context): String = when (this) {
        is DynamicString -> value
        is StringResource -> resolve(
            format = { context.getString(resId, *resolveArgs(context, formatArgs)) },
            bare = { context.getString(resId) }
        )

        is PluralResource -> resolve(
            format = {
                context.resources.getQuantityString(
                    resId,
                    quantity,
                    *resolveArgs(context, formatArgs)
                )
            },
            bare = { context.resources.getQuantityString(resId, quantity) }
        )
    }

    /**
     * Resolves the text inside a composition. Reads the [Context] from [LocalContext], so that the
     * caller does not have to pass one through.
     */
    @Composable
    fun asString(): String = asString(LocalContext.current)

}

/** The arguments, with any nested [UiText] resolved first. */
private fun resolveArgs(context: Context, formatArgs: Array<out Any>): Array<Any> =
    formatArgs.map { arg -> if (arg is UiText) arg.asString(context) else arg }.toTypedArray()

/**
 * [format], or - when the arguments do not fit the resource - [bare].
 *
 * Only a formatting fault is caught: a missing or mistyped argument still leaves a text that can be
 * shown. A missing resource is not caught; that is a broken build and has to say so.
 */
private inline fun resolve(format: () -> String, bare: () -> String): String =
    try {
        format()
    } catch (_: IllegalFormatException) {
        bare()
    }