package com.nmd.assistantkit.core

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantTone

/**
 * One conversation of the history.
 *
 * @property id When it began, in milliseconds - at the same time its stable key.
 * @property title The first thing the user said. Nothing else names a conversation as well: it is
 * what they came for, and it is the line they will look for when they want it back.
 * @property lines The conversation, in order: what was said and what an answer showed, without the
 * buttons under it.
 * @property icon The symbol of what it was about - the row shows the subject, not a speech bubble.
 * @property topicId The capability the conversation was about when it ended. Opened again, a
 * follow-up ("Und letzte Woche?") refers to it, as it did before the conversation was put away.
 * @property topicQuery The request that capability last ran with - the dates a follow-up changes.
 * @property changedAt When something was last said in it. One that is carried on moves to the top.
 * @property isTyped Whether [title] was typed or spoken - a tapped suggestion is no sentence.
 */
data class AssistantConversation(
    val id: Long,
    val title: UiText,
    val lines: List<AssistantMessage>,
    val icon: AssistantIcon? = null,
    val topicId: String? = null,
    val topicQuery: String = "",
    val changedAt: Long = id,
    val isTyped: Boolean = title is UiText.DynamicString
) {

    /** The question as typed, for asking it again - `null` when the title is no typed sentence. */
    val question: String?
        get() = (title as? UiText.DynamicString)?.value?.takeIf { isTyped && it.isNotBlank() }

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
        get() = lines.firstOrNull { it.role == AssistantRole.BOT }?.text
}

/**
 * The day block a stored conversation falls into.
 *
 * The history is looked up with "what did I ask yesterday?", and a flat run of entries makes the
 * reader do the date arithmetic themselves.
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
 * Every conversation, kept for good.
 *
 * **Why the module keeps its own store.** A host that had to implement this would have to
 * understand [UiText] and [AssistantMessage] well enough to write them down, and every host would
 * get that subtly wrong in its own way. So the module brings its own database along; a host that
 * wants none simply never opens the history.
 *
 * **Why the words and not the resources.** A [UiText.StringResource] is a number that means another
 * sentence in the next build, and a history that holds numbers is gone with every update. What was
 * said is written down as it was read, in the language it was said in.
 *
 * **What is not stored.** No buttons - what was decided then is not carried out today - and no
 * routes, which only the host understands.
 */
class AssistantHistoryStore(context: Context) {

    private val app = context.applicationContext

    // The language of the screen, which an app may set for its screens alone. Taken now: the screen
    // itself is not to be held on to.
    private val language = Configuration(context.resources.configuration)

    // Opened on first use, so that a store may be made anywhere: opening it touches the disk.
    private val texts by lazy { app.createConfigurationContext(language) }
    private val table by lazy {
        // The file of the versions before, which every update of the app made unreadable.
        app.deleteSharedPreferences(FORMER_FILE)
        AssistantDatabase.of(app).conversations()
    }

    /** Keeps [conversation], or what is new in it. One in which nobody said anything is none. */
    fun keep(conversation: AssistantConversation) {
        if (conversation.lines.none { it.role == AssistantRole.USER }) return
        val row = ConversationRow(
            id = conversation.id,
            changedAt = conversation.changedAt,
            title = read(conversation.title).take(MOST_LETTERS),
            isTyped = conversation.isTyped,
            icon = conversation.icon?.key,
            topicId = conversation.topicId,
            topicQuery = conversation.topicQuery.take(MOST_LETTERS)
        )
        val lines = conversation.lines.mapIndexed { at, message ->
            LineRow(
                conversation = conversation.id,
                position = at,
                isUser = message.role == AssistantRole.USER,
                text = read(message.text).take(MOST_LETTERS),
                tone = message.tone.name,
                shown = AssistantMessageJson.write(message, ::read),
                searched = AssistantEngine.normalize(AssistantMessageJson.words(message, ::read)).take(MOST_LETTERS)
            )
        }
        ifKept(Unit) { table.keep(row, lines) }
    }

    /**
     * The newest [most] conversations, the newest first.
     *
     * Compared the way the matcher compares - "ueberstunden" finds "Überstunden", "vyplatni" finds
     * "výplatní": the history is searched on a telephone keyboard like everything else.
     *
     * @param query What has to have been said in them, or stood in an answer; blank for any.
     * @param except The one on screen. It is kept as well, but it has not ended.
     */
    fun newest(most: Int, except: Long = NONE, query: String = ""): List<AssistantConversation> =
        ifKept(emptyList()) { table.newest(AssistantEngine.normalize(query).trim(), except, most).map(::conversation) }

    /** What was asked since [since], as it was typed or spoken: each conversation without its lines. */
    internal fun begun(since: Long): List<AssistantConversation> =
        ifKept(emptyList()) { table.begun(since, MOST_BEGUN).map { conversation(KeptConversation(it, emptyList())) } }

    /** How many there are. */
    fun count(except: Long = NONE): Int = ifKept(0) { table.count(except) }

    /** Removes one conversation. */
    fun remove(id: Long) = ifKept(Unit) { table.remove(id) }

    /** Removes everything but the one on screen. */
    fun clear(except: Long = NONE) = ifKept(Unit) { table.clear(except) }

    private fun conversation(kept: KeptConversation) = AssistantConversation(
        id = kept.conversation.id,
        title = UiText.DynamicString(kept.conversation.title),
        lines = kept.lines.sortedBy { it.position }.map { line ->
            AssistantMessageJson.read(
                line.shown,
                AssistantMessage(
                    id = line.position.toLong(),
                    role = if (line.isUser) AssistantRole.USER else AssistantRole.BOT,
                    text = UiText.DynamicString(line.text),
                    tone = AssistantTone.entries.firstOrNull { it.name == line.tone } ?: AssistantTone.NEUTRAL
                )
            )
        },
        icon = kept.conversation.icon?.let(Assistant::icon),
        topicId = kept.conversation.topicId,
        topicQuery = kept.conversation.topicQuery,
        changedAt = kept.conversation.changedAt,
        isTyped = kept.conversation.isTyped
    )

    /** A text that is not there costs its line and not the conversation: nobody would hear of it here. */
    private fun read(text: UiText): String = try {
        text.asString(texts)
    } catch (_: Resources.NotFoundException) {
        ""
    }

    private companion object {
        const val FORMER_FILE = "assistant_history"

        /** No conversation has this id. */
        const val NONE = 0L

        /** As many questions in a few weeks say well enough what is usual. */
        const val MOST_BEGUN = 500

        /** SQLite hands out no row of more than two megabytes - and with it, none of the others. */
        const val MOST_LETTERS = 100_000
    }
}
