package com.nmd.assistantkit.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantTone
import org.json.JSONArray
import org.json.JSONObject

/**
 * One line of a stored conversation.
 *
 * @property isUser `true` for what the user said, `false` for the assistant's answer.
 * @property text The line itself.
 * @property tone How the line was shown. Without it an expired entry came back from the history in
 * plain text, though it had been red when it was given.
 */
data class AssistantHistoryLine(
    val isUser: Boolean,
    val text: UiText,
    val tone: AssistantTone = AssistantTone.NEUTRAL
)

/**
 * One conversation that has ended.
 *
 * @property id When it was stored, in milliseconds - at the same time its stable key.
 * @property title The first thing the user said. Nothing else names a conversation as well: it is
 * what they came for, and it is the line they will look for when they want it back.
 * @property lines The conversation, in order.
 * @property icon The symbol of what it was about - the row shows the subject, not a speech bubble.
 * @property topicId The capability the conversation was about when it ended. Opened again, a
 * follow-up ("Und letzte Woche?") refers to it, as it did before the conversation was put away.
 * @property topicQuery The request that capability last ran with - the dates a follow-up changes.
 */
data class AssistantConversation(
    val id: Long,
    val title: UiText,
    val lines: List<AssistantHistoryLine>,
    val icon: AssistantIcon? = null,
    val topicId: String? = null,
    val topicQuery: String = ""
) {

    /** The question as typed, for asking it again - `null` when the title is no typed sentence. */
    val question: String?
        get() = (title as? UiText.DynamicString)?.value?.takeIf { it.isNotBlank() }

    /** How many lines - shown beside the title so a one-line exchange is recognisable as one. */
    val size: Int
        get() = lines.size

    /**
     * The assistant's first answer.
     *
     * It stands under the question in the list, because that is what a stored conversation is
     * looked up for: not "what did I ask" - that is the title - but "and what came back?".
     */
    val answer: UiText?
        get() = lines.firstOrNull { !it.isUser }?.text

    /**
     * Whether [query] appears in the question or in any line.
     *
     * Compared the way the matcher compares - "ueberstunden" finds "Überstunden", "vyplatni"
     * finds "výplatní": the history is searched on a telephone keyboard like everything else.
     */
    fun matches(query: String, resolve: (UiText) -> String): Boolean {
        val needle = AssistantEngine.normalize(query)
        return needle.isBlank() ||
                AssistantEngine.normalize(resolve(title)).contains(needle) ||
                lines.any { AssistantEngine.normalize(resolve(it.text)).contains(needle) }
    }
}

/**
 * The day block a stored conversation falls into.
 *
 * The history is looked up with "what did I ask yesterday?", and a flat run of twenty entries makes
 * the reader do the date arithmetic themselves.
 */
enum class AssistantDayBucket {
    TODAY,
    YESTERDAY,
    LAST_WEEK,
    OLDER
}

/**
 * Which block a point in time belongs to.
 *
 * **Counted in whole days, not in hours.** A conversation from 23:50 yesterday is "yesterday" at
 * 00:10 today - not "twenty minutes ago". Anything else would put two entries from the same evening
 * into two different blocks.
 *
 * @param at The point in time, in milliseconds.
 * @param now The day to count from; a parameter so a test does not have to wait for tomorrow.
 * @param zone The zone the days are counted in - the host's ([Assistant.clock]), so "today" here
 * is the same day as everywhere else in the assistant.
 */
fun assistantDayBucket(
    at: Long,
    now: Long = System.currentTimeMillis(),
    zone: java.util.TimeZone = java.util.TimeZone.getTimeZone(Assistant.clock().zone)
): AssistantDayBucket {
    val today = java.util.Calendar.getInstance(zone).apply { timeInMillis = now }
    val then = java.util.Calendar.getInstance(zone).apply { timeInMillis = at }

    fun day(calendar: java.util.Calendar) =
        calendar.get(java.util.Calendar.YEAR) to calendar.get(java.util.Calendar.DAY_OF_YEAR)

    val that = day(then)
    if (day(today) == that) return AssistantDayBucket.TODAY

    today.add(java.util.Calendar.DAY_OF_YEAR, -1)
    if (day(today) == that) return AssistantDayBucket.YESTERDAY

    // Six more days back - together with the two above that is the running week.
    today.add(java.util.Calendar.DAY_OF_YEAR, -6)
    return if (then.timeInMillis >= today.timeInMillis) {
        AssistantDayBucket.LAST_WEEK
    } else {
        AssistantDayBucket.OLDER
    }
}

/**
 * Where finished conversations are kept.
 *
 * **Why the module keeps its own store.** A host that had to implement this would have to
 * understand [UiText] well enough to serialise it, and every host would get that subtly wrong in
 * its own way. So the module brings its own file along; a host that wants none simply never opens
 * the history.
 *
 * **Why only the last few.** The history answers one question - "what did I ask it yesterday?" -
 * and twenty conversations answer it as well as two hundred while staying scrollable. Older ones
 * fall off the end.
 *
 * **Why a build stamp.** A [UiText.StringResource] is a resource id, and ids are stable inside one
 * build but not across two. A history written by an older build is therefore dropped rather than
 * shown with the wrong words - a wrong sentence in a transcript is worse than a missing one.
 *
 * **What is not stored.** No chips, no summaries, no sheets - a transcript is meant to be read, not
 * to be operated. Everything that acts belongs to the conversation that is running now.
 *
 * The texts themselves are written by [AssistantTextJson]; this class only arranges them.
 */
class AssistantHistoryStore(context: Context, private val buildStamp: Long) {

    // Opened on first use, so that a store may be made anywhere: opening it touches the disk.
    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    /**
     * The stored conversations, newest first.
     *
     * A file from another build, or one that cannot be read at all, yields an empty list: the
     * history is a convenience, and no convenience is worth a crash on opening a screen.
     */
    fun read(): List<AssistantConversation> {
        if (prefs.getLong(KEY_BUILD, -1L) != buildStamp) return emptyList()

        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()

        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let(::readConversation)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Puts a conversation at the front.
     *
     * Nothing empty is stored, and nothing that consists only of the assistant's own greeting: a
     * history full of entries the user never spoke into is a history nobody scrolls twice.
     */
    fun add(conversation: AssistantConversation) {
        if (conversation.lines.none { it.isUser }) return

        // The same question asked again replaces the older conversation instead of standing
        // beside it: asked every morning, "Wie viele Überstunden habe ich?" filled the twenty
        // places with one question, and everything else fell off the end.
        val same = writeText(conversation.title).toString()
        val kept = (listOf(conversation) + read().filterNot {
            writeText(it.title).toString() == same
        }).take(LIMIT)
        write(kept)
    }

    /** Removes one conversation. */
    fun remove(id: Long) {
        write(read().filterNot { it.id == id })
    }

    /** Removes everything. */
    fun clear() {
        prefs.edit { remove(KEY_ITEMS).remove(KEY_BUILD) }
    }

    private fun write(items: List<AssistantConversation>) {
        val array = JSONArray()
        items.forEach { array.put(writeConversation(it)) }

        prefs.edit {
            putLong(KEY_BUILD, buildStamp)
                .putString(KEY_ITEMS, array.toString())
        }
    }

    private fun writeConversation(conversation: AssistantConversation): JSONObject {
        val lines = JSONArray()
        conversation.lines.forEach { line ->
            lines.put(
                JSONObject()
                    .put(FIELD_USER, line.isUser)
                    .put(FIELD_TEXT, writeText(line.text))
                    .put(FIELD_TONE, line.tone.name)
            )
        }

        return JSONObject()
            .put(FIELD_ID, conversation.id)
            .put(FIELD_TITLE, writeText(conversation.title))
            .put(FIELD_LINES, lines)
            .put(FIELD_ICON, conversation.icon?.key)
            .put(FIELD_TOPIC, conversation.topicId)
            .put(FIELD_QUERY, conversation.topicQuery)
    }

    private fun readConversation(json: JSONObject): AssistantConversation? {
        val title = json.optJSONObject(FIELD_TITLE)?.let(::readText) ?: return null
        val array = json.optJSONArray(FIELD_LINES) ?: JSONArray()

        val lines = (0 until array.length()).mapNotNull { index ->
            val entry = array.optJSONObject(index) ?: return@mapNotNull null
            val text = entry.optJSONObject(FIELD_TEXT)?.let(::readText) ?: return@mapNotNull null
            AssistantHistoryLine(
                isUser = entry.optBoolean(FIELD_USER),
                text = text,
                tone = entry.optString(FIELD_TONE).let { name ->
                    AssistantTone.entries.firstOrNull { it.name == name }
                } ?: AssistantTone.NEUTRAL
            )
        }

        return AssistantConversation(
            id = json.optLong(FIELD_ID),
            title = title,
            lines = lines,
            icon = json.optString(FIELD_ICON).takeIf { it.isNotBlank() }?.let(Assistant::icon),
            topicId = json.optString(FIELD_TOPIC).takeIf { it.isNotBlank() },
            topicQuery = json.optString(FIELD_QUERY)
        )
    }

    private fun writeText(text: UiText): JSONObject = AssistantTextJson.write(text)

    private fun readText(json: JSONObject): UiText? = AssistantTextJson.read(json)

    private companion object {

        /** The module's own file - it never touches the host's preferences. */
        const val FILE = "assistant_history"

        const val KEY_ITEMS = "conversations"
        const val KEY_BUILD = "build"

        /** How many conversations are kept. */
        const val LIMIT = 20

        const val FIELD_ID = "id"
        const val FIELD_TITLE = "title"
        const val FIELD_LINES = "lines"
        const val FIELD_USER = "user"
        const val FIELD_TEXT = "text"
        const val FIELD_TONE = "tone"
        const val FIELD_ICON = "icon"
        const val FIELD_TOPIC = "topic"
        const val FIELD_QUERY = "query"
    }
}