package com.nmd.assistantkit.core

import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantMessage
import org.json.JSONArray
import org.json.JSONObject

/**
 * What stands under the text of a message, written down for the history: the points, the value, the
 * rows that were found, the summary of what was sent.
 *
 * **Why.** "Diese Notizen sind heute fällig:" without the notes is a transcript nobody looks up
 * twice. A conversation that is opened again shows what it showed.
 *
 * Every text is written as it was read. Buttons and routes are left out - see [AssistantHistoryStore].
 */
internal object AssistantMessageJson {

    /** Empty for a message that is nothing but its text. */
    fun write(message: AssistantMessage, read: (UiText) -> String): String {
        val json = JSONObject()
            .put(ICON, message.icon?.key)
            .put(DIVIDER, message.divider?.let(read))
            .put(HIGHLIGHT, message.highlight?.let { highlight(it, read) })
            .put(DETAIL, message.preview?.let { detail(it, read) })
            .put(ANNOUNCES, message.announces?.let(read))
            .put(ANSWERED, true.takeIf { message.isSettled })
        points(message, read).takeIf { it.isNotEmpty() }?.let { json.put(BULLETS, JSONArray(it)) }
        if (message.summary.isNotEmpty()) {
            json.put(SUMMARY, JSONArray(message.summary.map { row(it.label, it.value, read) }))
                .put(TITLE, message.summaryTitle?.let(read))
                .put(SUMMARY_ICON, message.summaryIcon?.key)
        }
        if (json.length() == 0) return ""
        // SQLite hands out no row of more than two megabytes.
        if (json.toString().length > MOST_LETTERS) json.remove(DETAIL)
        return json.toString()
    }

    /** [message] with what was written of it. What cannot be read leaves the text as it is. */
    fun read(written: String, message: AssistantMessage): AssistantMessage {
        if (written.isEmpty()) return message
        return runCatching {
            val json = JSONObject(written)
            message.copy(
                icon = json.icon(ICON),
                divider = json.text(DIVIDER),
                highlight = json.optJSONObject(HIGHLIGHT)?.let(::highlight),
                preview = json.optJSONObject(DETAIL)?.let(::detail),
                bullets = json.optJSONArray(BULLETS)?.let { all ->
                    (0 until all.length()).map { UiText.DynamicString(all.getString(it)) }
                }.orEmpty(),
                summary = json.all(SUMMARY) { AssistantSummaryRow(it.words(LABEL), it.words(VALUE)) },
                summaryTitle = json.text(TITLE),
                summaryIcon = json.icon(SUMMARY_ICON),
                announces = json.text(ANNOUNCES),
                // A record: nothing in it is asked or sent any more.
                isSettled = json.has(SUMMARY) || json.optBoolean(ANSWERED)
            )
        }.getOrDefault(message)
    }

    /** Every word of [message], for the search. */
    fun words(message: AssistantMessage, read: (UiText) -> String): String {
        val found = message.preview
        val value = message.highlight
        return (
            listOf(message.divider, message.text) + points(message, read).map(UiText::DynamicString) +
                listOf(value?.caption, value?.lead, value?.title, value?.subtitle, found?.title, found?.subtitle) +
                found?.let(::kept)?.flatMap { group ->
                    listOf(group.heading) + group.rows.flatMap { listOf(it.label, it.value, it.note) }
                }.orEmpty() +
                message.summaryTitle + message.summary.flatMap { listOf(it.label, it.value) }
            ).filterNotNull().joinToString(" ", transform = read)
    }

    /** The points of [message], and what could be chosen from in it: there is nothing to choose in a record. */
    private fun points(message: AssistantMessage, read: (UiText) -> String): List<String> = message.bullets.map(read) +
        message.chips.mapNotNull { chip -> chip.description?.let { listOf(chip.label, it).map(read).filter(String::isNotBlank).joinToString(": ") } }

    private fun detail(detail: AssistantDetail, read: (UiText) -> String) = JSONObject()
        .put(TITLE, read(detail.title))
        .put(SUBTITLE, detail.subtitle?.let(read))
        .put(ICON, detail.icon?.key)
        .put(HIGHLIGHT, detail.highlight?.let { highlight(it, read) })
        .put(
            GROUPS,
            JSONArray(
                kept(detail).map { group ->
                    JSONObject().put(TITLE, group.heading?.let(read)).put(
                        ROWS,
                        JSONArray(
                            group.rows.map { row(it.label, it.value, read).put(NOTE, it.note?.let(read)).put(LINK, it.link) }
                        )
                    )
                }
            )
        )

    private fun detail(json: JSONObject) = AssistantDetail(
        title = json.words(TITLE),
        subtitle = json.text(SUBTITLE),
        icon = json.icon(ICON),
        highlight = json.optJSONObject(HIGHLIGHT)?.let(::highlight),
        groups = json.all(GROUPS) { group ->
            AssistantDetailGroup(
                heading = group.text(TITLE),
                rows = group.all(ROWS) {
                    AssistantDetailRow(it.words(LABEL), it.words(VALUE), it.text(NOTE), link = it.text(LINK)?.value)
                }
            )
        }
    )

    /** The first [MOST_ROWS] rows of [detail]. */
    private fun kept(detail: AssistantDetail): List<AssistantDetailGroup> {
        var left = MOST_ROWS
        return detail.groups.mapNotNull { group ->
            group.copy(rows = group.rows.take(left)).takeIf { it.rows.isNotEmpty() }?.also { left -= it.rows.size }
        }
    }

    private fun highlight(value: AssistantHighlight, read: (UiText) -> String) = JSONObject()
        .put(VALUE, read(value.lead)).put(TITLE, read(value.title))
        .put(LABEL, value.caption?.let(read)).put(SUBTITLE, value.subtitle?.let(read))
        .put(COMPLETE, true.takeIf { value.isComplete })

    private fun highlight(json: JSONObject) =
        AssistantHighlight(json.words(VALUE), json.words(TITLE), json.text(LABEL), json.text(SUBTITLE), json.optBoolean(COMPLETE))

    private fun row(label: UiText, value: UiText, read: (UiText) -> String) =
        JSONObject().put(LABEL, read(label)).put(VALUE, read(value))

    private fun JSONObject.words(key: String) = UiText.DynamicString(getString(key))
    private fun JSONObject.text(key: String) = if (has(key)) words(key) else null
    private fun JSONObject.icon(key: String) = if (has(key)) Assistant.icon(getString(key)) else null
    private fun <T> JSONObject.all(key: String, read: (JSONObject) -> T): List<T> =
        optJSONArray(key)?.let { all -> (0 until all.length()).map { read(all.getJSONObject(it)) } }.orEmpty()

    private const val MOST_ROWS = 200
    private const val MOST_LETTERS = 100_000

    private const val ICON = "icon"
    private const val DIVIDER = "divider"
    private const val BULLETS = "bullets"
    private const val HIGHLIGHT = "highlight"
    private const val COMPLETE = "complete"
    private const val ANNOUNCES = "announces"
    private const val ANSWERED = "answered"
    private const val DETAIL = "detail"
    private const val SUMMARY = "summary"
    private const val SUMMARY_ICON = "summaryIcon"
    private const val TITLE = "title"
    private const val SUBTITLE = "subtitle"
    private const val GROUPS = "groups"
    private const val ROWS = "rows"
    private const val LABEL = "label"
    private const val VALUE = "value"
    private const val NOTE = "note"
    private const val LINK = "link"
}
