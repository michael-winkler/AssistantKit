package com.nmd.assistantkit.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * What one input cost the assistant.
 *
 * **What a "token" is here, and what it is not.** This assistant asks no language model on a server, so
 * nothing in it is billed and nothing is sent anywhere. What it does have is the same first step every
 * such model has: the input is cut into tokens and compared against something. Those are the numbers
 * below, and every one of them is **counted while it happens** - none is an estimate, a conversion
 * or a price. Whoever reads them is looking at the real work of one turn: how much was said, how
 * much of it the assistant understood as meaning rather than as letters, how much of the catalogue
 * it had to look at, and how long that took.
 *
 * **No text is stored.** Not the input, not the answer - only counts, what kind of answer came out
 * and which capability it was. A usage log is a maintenance tool, not a transcript, and a transcript
 * of everything anybody ever said to the assistant is exactly the thing not to keep lying around on
 * a phone (see the concept, section 45).
 *
 * @property at when the turn happened, in milliseconds.
 * @property conversation the conversation it belongs to - its first turn's timestamp.
 * @property inputTokens the words of the input after normalisation. The tokeniser's own count.
 * @property semanticTokens what those words meant: actions, subjects, dates, negations (see
 * [AssistantSemantics]). Fewer than [inputTokens] means the sentence carried filler; more means it
 * carried values made of several words.
 * @property comparedPhrases how many catalogue wordings were scored against the input. It is the
 * size of the search space - the number that would grow if the catalogue grew.
 * @property comparedTexts how many help answers were scored.
 * @property microseconds how long the matching itself took.
 * @property outcome what kind of answer came out - see [AssistantUsageOutcome].
 * @property skill which capability it landed on, where it landed on one.
 * @property confidence how sure the answer was.
 */
data class AssistantTurnUsage(
    val at: Long,
    val conversation: Long,
    val inputTokens: Int,
    val semanticTokens: Int,
    val comparedPhrases: Int,
    val comparedTexts: Int,
    val microseconds: Long,
    val outcome: AssistantUsageOutcome,
    val skill: String? = null,
    val confidence: Float = 0f
)

/** What kind of answer a turn produced - the four the engine has. */
enum class AssistantUsageOutcome {
    ACT,
    EXPLAIN,
    CLARIFY,
    UNKNOWN;

    companion object {

        /** The kind of one answer. */
        fun of(result: AssistantUnderstanding): AssistantUsageOutcome = when (result) {
            is AssistantUnderstanding.Act -> ACT
            is AssistantUnderstanding.Explain -> EXPLAIN
            is AssistantUnderstanding.NeedsClarification -> CLARIFY
            is AssistantUnderstanding.Unclear -> UNKNOWN
        }
    }
}

/**
 * Several turns added up.
 *
 * Deliberately a type of its own rather than a handful of loose sums: the same six numbers are
 * wanted per conversation, per day and for everything together, and three places adding them up by
 * hand is three places to get one of them wrong.
 */
data class AssistantUsageTotals(
    val turns: Int = 0,
    val inputTokens: Int = 0,
    val semanticTokens: Int = 0,
    val comparedPhrases: Int = 0,
    val comparedTexts: Int = 0,
    val microseconds: Long = 0,
    val conversations: Int = 0
) {

    /** The average length of an input, in tokens - `0` without a turn to average. */
    val averageInputTokens: Int
        get() = if (turns == 0) 0 else inputTokens / turns

    /** The average time one input took, in microseconds. */
    val averageMicroseconds: Long
        get() = if (turns == 0) 0 else microseconds / turns

    companion object {

        /** The sum of these turns. */
        fun of(turns: List<AssistantTurnUsage>): AssistantUsageTotals = AssistantUsageTotals(
            turns = turns.size,
            inputTokens = turns.sumOf { it.inputTokens },
            semanticTokens = turns.sumOf { it.semanticTokens },
            comparedPhrases = turns.sumOf { it.comparedPhrases },
            comparedTexts = turns.sumOf { it.comparedTexts },
            microseconds = turns.sumOf { it.microseconds },
            conversations = turns.map { it.conversation }.distinct().size
        )
    }
}

/**
 * One conversation's usage, for a list.
 *
 * @property id the conversation, by its first turn's timestamp - the same key the history uses.
 * @property at when it started.
 * @property totals its turns added up.
 * @property outcomes how the turns ended, by kind.
 */
data class AssistantConversationUsage(
    val id: Long,
    val at: Long,
    val totals: AssistantUsageTotals,
    val outcomes: Map<AssistantUsageOutcome, Int>
)

/**
 * One turn as JSON, and back.
 *
 * **Why this is not inside the store.** A store needs a `Context` and can therefore only be tested
 * on a device, while the thing that actually goes wrong in a store is the mapping - a field renamed
 * on one side and not the other, a number read as the wrong type. Kept apart, the mapping is a
 * plain unit test and the store is left with nothing but reading and writing a string.
 */
internal object AssistantUsageJson {

    fun write(turn: AssistantTurnUsage): JSONObject = JSONObject()
        .put(FIELD_AT, turn.at)
        .put(FIELD_CONVERSATION, turn.conversation)
        .put(FIELD_INPUT, turn.inputTokens)
        .put(FIELD_SEMANTIC, turn.semanticTokens)
        .put(FIELD_PHRASES, turn.comparedPhrases)
        .put(FIELD_TEXTS, turn.comparedTexts)
        .put(FIELD_MICROS, turn.microseconds)
        .put(FIELD_OUTCOME, turn.outcome.name)
        .put(FIELD_SKILL, turn.skill.orEmpty())
        .put(FIELD_CONFIDENCE, turn.confidence.toDouble())

    /**
     * One turn back out of its JSON - or `null` when it is not one.
     *
     * An entry without a readable outcome is dropped rather than guessed at: a log is a
     * convenience, and a convenience is not worth a wrong figure.
     */
    fun read(json: JSONObject): AssistantTurnUsage? {
        val outcome = AssistantUsageOutcome.entries
            .firstOrNull { it.name == json.optString(FIELD_OUTCOME) }
            ?: return null

        return AssistantTurnUsage(
            at = json.optLong(FIELD_AT),
            conversation = json.optLong(FIELD_CONVERSATION),
            inputTokens = json.optInt(FIELD_INPUT),
            semanticTokens = json.optInt(FIELD_SEMANTIC),
            comparedPhrases = json.optInt(FIELD_PHRASES),
            comparedTexts = json.optInt(FIELD_TEXTS),
            microseconds = json.optLong(FIELD_MICROS),
            outcome = outcome,
            skill = json.optString(FIELD_SKILL).takeIf { it.isNotBlank() },
            confidence = json.optDouble(FIELD_CONFIDENCE).toFloat()
        )
    }

    /** Several turns as one array. */
    fun write(turns: List<AssistantTurnUsage>): JSONArray {
        val array = JSONArray()
        turns.forEach { array.put(write(it)) }
        return array
    }

    /** The turns of one array; anything unreadable is left out. */
    fun read(raw: String): List<AssistantTurnUsage> = runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::read) }
    }.getOrDefault(emptyList())

    private const val FIELD_AT = "at"
    private const val FIELD_CONVERSATION = "conversation"
    private const val FIELD_INPUT = "input"
    private const val FIELD_SEMANTIC = "semantic"
    private const val FIELD_PHRASES = "phrases"
    private const val FIELD_TEXTS = "texts"
    private const val FIELD_MICROS = "micros"
    private const val FIELD_OUTCOME = "outcome"
    private const val FIELD_SKILL = "skill"
    private const val FIELD_CONFIDENCE = "confidence"
}

/**
 * Where the usage of past turns is kept.
 *
 * **Why the module keeps it and not the host.** The numbers are produced here, by the matcher, and
 * a host that wanted them would have to be handed six counters through every layer between. It
 * writes its own small file, exactly as the history does, and a host that never asks for it never
 * pays for it beyond a few kilobytes.
 *
 * **Why the last two hundred.** The log answers "what is this thing actually doing on my phone" -
 * two hundred turns answer it as well as twenty thousand while staying one screen of arithmetic.
 * Older ones fall off the end.
 */
class AssistantUsageStore(context: Context) {

    // Opened on first use, so that a store may be made anywhere: opening it touches the disk.
    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    /** The turns that were recorded, newest first. */
    fun read(): List<AssistantTurnUsage> = prefs.getString(KEY_ITEMS, null)
        ?.let(AssistantUsageJson::read)
        .orEmpty()

    /** Puts one turn at the front. */
    fun add(turn: AssistantTurnUsage) {
        write((listOf(turn) + read()).take(LIMIT))
    }

    /**
     * Counts the words the assistant did not know.
     *
     * **Words, never sentences.** A tally of unrecognised **words** is what a keyword list is grown
     * from - it is the only feedback this assistant has ever had - and it carries none of what makes
     * a transcript sensitive: no sentence, no order, no context, nothing anybody said about
     * themselves. "Doktor: 7" says the catalogue is missing a word. "Ich muss zum Doktor weil..."
     * says something else entirely, and it is not written down.
     */
    fun addUnknown(words: List<String>) {
        if (words.isEmpty()) return

        val counted = unknownWords().toMutableMap()

        words.map { it.lowercase() }
            .filter { it.length >= MIN_WORD }
            .distinct()
            .forEach { word -> counted[word] = (counted[word] ?: 0) + 1 }

        val kept = counted.entries
            .sortedByDescending { it.value }
            .take(UNKNOWN_LIMIT)
            .associate { it.key to it.value }

        prefs.edit {
            putString(KEY_UNKNOWN, JSONObject(kept.mapValues { it.value as Any }).toString())
        }
    }

    /** The words that were not understood, with how often - most frequent first. */
    fun unknownWords(): Map<String, Int> {
        val raw = prefs.getString(KEY_UNKNOWN, null) ?: return emptyMap()

        return runCatching {
            val json = JSONObject(raw)

            json.keys().asSequence()
                .associateWith { json.optInt(it) }
                .filterValues { it > 0 }
                .toList()
                .sortedByDescending { it.second }
                .toMap()
        }.getOrDefault(emptyMap())
    }

    /** Removes everything. */
    fun clear() = prefs.edit { remove(KEY_ITEMS).remove(KEY_UNKNOWN) }

    /** The recorded turns, grouped into the conversations they belong to, newest first. */
    fun conversations(): List<AssistantConversationUsage> = read()
        .groupBy { it.conversation }
        .map { (id, turns) ->
            AssistantConversationUsage(
                id = id,
                at = turns.minOf { it.at },
                totals = AssistantUsageTotals.of(turns),
                outcomes = turns.groupingBy { it.outcome }.eachCount()
            )
        }
        .sortedByDescending { it.at }

    private fun write(turns: List<AssistantTurnUsage>) {
        prefs.edit { putString(KEY_ITEMS, AssistantUsageJson.write(turns).toString()) }
    }

    private companion object {

        /** The module's own file - it never touches the host's preferences. */
        const val FILE = "assistant_usage"

        const val KEY_ITEMS = "turns"
        const val KEY_UNKNOWN = "unknown"

        /** How many turns are kept. */
        const val LIMIT = 200

        /** How many unrecognised words are kept - beyond that the tail says nothing. */
        const val UNKNOWN_LIMIT = 100

        /**
         * How long a word has to be to be worth writing down.
         *
         * Under four letters it is a filler the stop word list has not caught yet, and a tally of
         * those would bury the one word that actually matters.
         */
        const val MIN_WORD = 4
    }
}