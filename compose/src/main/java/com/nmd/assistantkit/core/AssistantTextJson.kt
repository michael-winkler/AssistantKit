package com.nmd.assistantkit.core

import com.nmd.assistantkit.text.UiText
import org.json.JSONArray
import org.json.JSONObject

/**
 * A [UiText] as JSON, and back.
 *
 * **Why this is its own thing.** It is what the history writes to disk, and it was the source of a
 * crash: an earlier version dropped **all** format arguments as soon as one of them was itself a
 * [UiText] - and a string with `%1$d` and no arguments does not fall back to anything, it throws.
 * Pulled out here it is testable without a device, which is the only way that mistake stays fixed.
 *
 * **Why arguments nest.** An argument that is a [UiText] is written the same way as the text around
 * it. "3 Buchungen für **diese Woche**" is one resource with a resource inside it, and both halves
 * have to come back.
 *
 * **What cannot be written.** An argument that is neither a plain value nor a [UiText] - there is
 * no such case in the module today, and if one ever appears it is stored as its `toString()`. That
 * keeps the argument **count** right, which is what the formatter actually insists on.
 */
internal object AssistantTextJson {

    /** A text as JSON. */
    fun write(text: UiText): JSONObject = when (text) {
        is UiText.DynamicString -> JSONObject()
            .put(FIELD_KIND, KIND_PLAIN)
            .put(FIELD_VALUE, text.value)

        is UiText.StringResource -> JSONObject()
            .put(FIELD_KIND, KIND_RESOURCE)
            .put(FIELD_VALUE, text.resId)
            .put(FIELD_ARGS, writeArgs(text.formatArgs))

        // The count travels with it: without it the stored line would come back in the wrong form -
        // "1 Urlaubstage" - which is exactly what the plural was introduced to prevent.
        is UiText.PluralResource -> JSONObject()
            .put(FIELD_KIND, KIND_PLURAL)
            .put(FIELD_VALUE, text.resId)
            .put(FIELD_QUANTITY, text.quantity)
            .put(FIELD_ARGS, writeArgs(text.formatArgs))
    }

    /** A text from JSON, or `null` when the entry is not one. */
    fun read(json: JSONObject): UiText? = when (json.optString(FIELD_KIND)) {
        KIND_PLAIN -> UiText.DynamicString(json.optString(FIELD_VALUE))

        KIND_RESOURCE -> UiText.StringResource(
            json.optInt(FIELD_VALUE),
            *readArgs(json).toTypedArray()
        )

        KIND_PLURAL -> UiText.PluralResource(
            json.optInt(FIELD_VALUE),
            json.optInt(FIELD_QUANTITY),
            *readArgs(json).toTypedArray()
        )

        else -> null
    }

    /**
     * The format arguments.
     *
     * Every argument is written, and every one keeps its place - a missing argument is not a
     * shortened sentence but a `MissingFormatArgumentException` while the line is being drawn.
     */
    private fun writeArgs(formatArgs: Array<out Any>): JSONArray {
        val args = JSONArray()

        formatArgs.forEach { arg ->
            when (arg) {
                is UiText -> args.put(write(arg))
                is String, is Int, is Long, is Double, is Boolean -> args.put(arg)
                else -> args.put(arg.toString())
            }
        }

        return args
    }

    /** The arguments back, with the nested texts rebuilt. */
    private fun readArgs(json: JSONObject): List<Any> {
        val array = json.optJSONArray(FIELD_ARGS) ?: return emptyList()

        return (0 until array.length()).map { index ->
            val value = array.get(index)
            if (value is JSONObject) read(value) ?: value.toString() else value
        }
    }

    private const val FIELD_KIND = "kind"
    private const val FIELD_VALUE = "value"
    private const val FIELD_ARGS = "args"
    private const val FIELD_QUANTITY = "quantity"

    private const val KIND_PLAIN = "plain"
    private const val KIND_RESOURCE = "res"
    private const val KIND_PLURAL = "plural"
}