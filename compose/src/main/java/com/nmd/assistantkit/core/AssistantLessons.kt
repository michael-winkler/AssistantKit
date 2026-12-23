package com.nmd.assistantkit.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a sentence meant to the person who said it.
 *
 * @property sentence The sentence as typed or spoken.
 * @property skillId The capability it was for.
 * @property isSure Whether it counts yet. An answer to "Meintest du ...?" does at once; a reading
 * that was corrected might have been a slip of the tongue, and counts the second time.
 * @property words Its words without the day and the numbers it named - what is recognised again.
 */
data class AssistantLesson(
    val sentence: String,
    val skillId: String,
    val isSure: Boolean,
    val words: List<String>
)

/**
 * What the assistant learnt from the person's own choices.
 *
 * **Why.** A sentence that was asked back once was asked back every time: "Meintest du ...?", the
 * same tap, day after day. The choice is the one certain thing anybody ever tells the assistant
 * about its reading - more certain than any training sentence - and it was thrown away.
 *
 * **How far one reaches.** The same words again, whatever day they name, mean the same again. A
 * sentence that only resembles them - near in meaning ([AssistantVectors]) and doing the same -
 * follows the lesson only where it would not have been understood by itself. Measured on training
 * sentences read by an index that never saw them, 514 unclear ones taught: all of them were read
 * right the next time, 169 others with them, and not one wrong.
 *
 * **What it never does.** It teaches no network and changes no weight, so one odd tap spoils
 * nothing but its own sentence. And what writes is confirmed as always (see [AssistantPolicy]).
 */
class AssistantLessons(private val all: List<AssistantLesson> = emptyList()) {

    private val sure = all.filter { it.isSure }
    private val byWords: Map<List<String>, String> by lazy { sure.associate { it.words to it.skillId } }
    private val meanings: List<FloatArray> by lazy { sure.map { AssistantVectors.of(it.sentence) } }

    /** The capability these very words were for. */
    internal fun same(query: String, today: LocalDate): String? =
        if (sure.isEmpty()) null else wordsOf(query, today).takeIf { it.isNotEmpty() }?.let(byWords::get)

    /** The capability of the sentence nearest in meaning, near enough and with the same verbs. */
    internal fun like(query: String, index: AssistantIndex, today: LocalDate): String? {
        if (sure.isEmpty()) return null
        val meaning = AssistantVectors.of(query)
        val near = sure.indices.map { it to AssistantVectors.similarity(meaning, meanings[it]) }
            .filter { it.second >= ALIKE }.sortedByDescending { it.second }
        if (near.isEmpty()) return null
        val does = doing(query, index, today)
        return near.firstOrNull { (at, _) -> doing(sure[at].sentence, index, today) == does }
            ?.let { sure[it.first].skillId }
    }

    /**
     * These lessons and what [sentence] was for: the newest first, and only one for the same words.
     *
     * @param isSure see [AssistantLesson.isSure]. The same correction a second time was no slip.
     */
    fun with(
        sentence: String,
        skillId: String,
        isSure: Boolean,
        index: AssistantIndex,
        today: LocalDate = Assistant.today()
    ): AssistantLessons {
        val words = wordsOf(sentence, today)
        // "Morgen um acht" was for something this time and will be for something else the next.
        val saysNothing = words.all { it.length < WORD || it in index.stopWords || AssistantTimes.isHour(it) }
        if (saysNothing || words.size > LONG) return this
        val before = all.firstOrNull { it.words == words }
        val learnt = AssistantLesson(sentence, skillId, isSure || before?.skillId == skillId, words)
        return AssistantLessons((listOf(learnt) + all.filterNot { it.words == words }).take(LIMIT))
    }

    /** The lessons, newest first. */
    fun toList(): List<AssistantLesson> = all

    /** The words of a sentence without its day and its numbers: "morgen um 8" is what changes. */
    private fun wordsOf(sentence: String, today: LocalDate): List<String> {
        val dates = AssistantPeriods.words(sentence, today)
        return AssistantEngine.tokenize(sentence).filterNot { it in dates || it.any(Char::isDigit) }
    }

    /** What a sentence does, asks or refuses, without what it is about. */
    private fun doing(sentence: String, index: AssistantIndex, today: LocalDate): Set<AssistantSemanticCategory> =
        AssistantSemantics.read(sentence, index, today).categories.filterTo(mutableSetOf()) { it !in THINGS }

    companion object {

        /** Nothing learnt yet. */
        val NONE = AssistantLessons()

        /** How near in meaning a sentence has to be to follow another one's lesson. */
        private const val ALIKE = 0.75f

        /** How many are kept; the oldest go first. */
        private const val LIMIT = 100

        /** What is shorter only joins the others: "um", "at", "o". */
        private const val WORD = 3

        /** From how many words on a sentence is a story and will not be said again. */
        private const val LONG = 20

        private val THINGS = setOf(
            AssistantSemanticCategory.SUBJECT, AssistantSemanticCategory.UNKNOWN,
            AssistantSemanticCategory.DATE, AssistantSemanticCategory.TIME, AssistantSemanticCategory.NUMBER
        )
    }
}

/**
 * Where the lessons are kept: a small file of the module's own, on this device, like the history -
 * and gone with it, when the person clears it.
 */
class AssistantLessonStore(context: Context) {

    // Opened on first use, so that a store may be made anywhere: opening it touches the disk.
    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    fun read(): AssistantLessons = AssistantLessons(
        runCatching {
            val array = JSONArray(prefs.getString(KEY_ITEMS, null) ?: return AssistantLessons.NONE)
            (0 until array.length()).mapNotNull { at ->
                array.optJSONObject(at)?.let {
                    AssistantLesson(
                        sentence = it.getString(FIELD_SENTENCE),
                        skillId = it.getString(FIELD_SKILL),
                        isSure = it.optBoolean(FIELD_SURE),
                        // Kept, not read again: "morgen" is a day whenever it was said, "am 12.3."
                        // only while the calendar agrees.
                        words = it.getString(FIELD_WORDS).split(' ')
                    )
                }
            }
        }.getOrDefault(emptyList())
    )

    fun write(lessons: AssistantLessons) {
        val array = JSONArray()
        lessons.toList().forEach {
            array.put(
                JSONObject().put(FIELD_SENTENCE, it.sentence).put(FIELD_SKILL, it.skillId)
                    .put(FIELD_SURE, it.isSure).put(FIELD_WORDS, it.words.joinToString(" "))
            )
        }
        prefs.edit { putString(KEY_ITEMS, array.toString()) }
    }

    /** Forgets everything. */
    fun clear() = prefs.edit { remove(KEY_ITEMS) }

    private companion object {
        const val FILE = "assistant_lessons"
        const val KEY_ITEMS = "lessons"
        const val FIELD_SENTENCE = "sentence"
        const val FIELD_SKILL = "skill"
        const val FIELD_SURE = "sure"
        const val FIELD_WORDS = "words"
    }
}
