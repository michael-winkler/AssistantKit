package com.nmd.assistantkit.core

import android.content.Context
import java.time.LocalDate
import org.json.JSONArray

/**
 * What a sentence meant to the person who said it.
 *
 * @property sentence The sentence as typed or spoken.
 * @property skillId The capability it was for.
 * @property isSure Whether it counts yet. An answer to "Meintest du ...?" or a "Ja" to a guess does
 * at once; a reading that was corrected might have been a slip of the tongue, and counts the second
 * time.
 * @property words Its words without the day and the numbers it named - what is recognised again.
 */
data class AssistantLesson(
    val sentence: String,
    val skillId: String,
    val isSure: Boolean,
    val words: List<String>
) {

    /** Worked out once for the lesson, not again for all of them with every new one. */
    internal val meaning: FloatArray by lazy { AssistantVectors.of(sentence) }
}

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

    /** The capability these very words were for. */
    internal fun same(query: String, today: LocalDate): String? =
        if (sure.isEmpty()) null else wordsOf(query, today).takeIf { it.isNotEmpty() }?.let(byWords::get)

    /** The capability of the sentence nearest in meaning, near enough and with the same verbs. */
    internal fun like(query: String, index: AssistantIndex, today: LocalDate): String? {
        if (sure.isEmpty()) return null
        val meaning = AssistantVectors.of(query)
        val near = sure.indices.map { it to AssistantVectors.similarity(meaning, sure[it].meaning) }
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
        if (!isWorthKeeping(words, index)) return this
        val before = all.firstOrNull { it.words == words }
        val learnt = AssistantLesson(sentence, skillId, isSure || before?.skillId == skillId, words)
        return AssistantLessons((listOf(learnt) + all.filterNot { it.words == words }).take(LIMIT))
    }

    /** These lessons without [lesson]: its words are read again as if nobody had said what they mean. */
    fun without(lesson: AssistantLesson): AssistantLessons = AssistantLessons(all.filterNot { it.words == lesson.words })

    /** The lessons, newest first. */
    fun toList(): List<AssistantLesson> = all

    /** What a sentence does, asks or refuses, without what it is about. */
    private fun doing(sentence: String, index: AssistantIndex, today: LocalDate): Set<AssistantSemanticCategory> =
        AssistantSemantics.read(sentence, index, today).categories.filterTo(mutableSetOf()) { it !in THINGS }

    companion object {

        /** Nothing learnt yet. */
        val NONE = AssistantLessons()

        /** Whether what [sentence] was for can be learnt - see [with]. */
        internal fun isWorthKeeping(sentence: String, index: AssistantIndex, today: LocalDate = Assistant.today()): Boolean =
            isWorthKeeping(wordsOf(sentence, today), index)

        /** "Morgen um acht" was for something this time and will be for something else the next. */
        private fun isWorthKeeping(words: List<String>, index: AssistantIndex): Boolean =
            words.size <= LONG && words.any { it.length >= WORD && it !in index.stopWords && !AssistantTimes.isHour(it) }

        /** The words of a sentence without its day and its numbers: "morgen um 8" is what changes. */
        private fun wordsOf(sentence: String, today: LocalDate): List<String> {
            val dates = AssistantPeriods.words(sentence, today)
            return AssistantEngine.tokenize(sentence).filterNot { it in dates || it.any(Char::isDigit) }
        }

        /** How near in meaning a sentence has to be to follow another one's lesson. */
        private const val ALIKE = 0.75f

        /** How many are looked at; the oldest go first. Years of them, and still read in no time. */
        internal const val LIMIT = 2_000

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
 * Where the lessons are kept: in the module's own database on this device, like the history - and
 * gone with it, when the person clears it.
 */
class AssistantLessonStore(context: Context) {

    private val app = context.applicationContext

    // Opened on first use, so that a store may be made anywhere: opening it touches the disk.
    private val table by lazy { AssistantDatabase.of(app).lessons().also(::takeOver) }

    fun read(): AssistantLessons = ifKept(AssistantLessons.NONE) {
        AssistantLessons(
            table.newest(AssistantLessons.LIMIT).map {
                // The words are kept, not read again: "morgen" is a day whenever it was said,
                // "am 12.3." only while the calendar agrees.
                AssistantLesson(it.sentence, it.skill, it.isSure, it.words.split(' '))
            }
        )
    }

    /** Keeps [lesson], in place of what the same words meant before. */
    fun keep(lesson: AssistantLesson) = ifKept(Unit) { table.put(row(lesson, System.currentTimeMillis())) }

    /** Forgets [lesson]. */
    fun remove(lesson: AssistantLesson) = ifKept(Unit) { table.remove(lesson.words.joinToString(" ")) }

    /** Forgets everything. */
    fun clear() = ifKept(Unit) { table.clear() }

    private fun row(lesson: AssistantLesson, at: Long) =
        LessonRow(lesson.words.joinToString(" "), lesson.sentence, lesson.skillId, lesson.isSure, at)

    /** Brings along what was learnt while the lessons were a preferences file. */
    private fun takeOver(table: LessonDao) {
        val former = app.getSharedPreferences(FORMER_FILE, Context.MODE_PRIVATE).getString(FORMER_KEY, null) ?: return
        val lessons = runCatching {
            val array = JSONArray(former)
            (0 until array.length()).map { at ->
                val it = array.getJSONObject(at)
                AssistantLesson(
                    it.getString("sentence"), it.getString("skill"), it.optBoolean("sure"), it.getString("words").split(' ')
                )
            }
        }.getOrDefault(emptyList())
        // The newest came first.
        lessons.asReversed().forEachIndexed { at, lesson -> table.put(row(lesson, at.toLong())) }
        app.deleteSharedPreferences(FORMER_FILE)
    }

    private companion object {
        const val FORMER_FILE = "assistant_lessons"
        const val FORMER_KEY = "lessons"
    }
}
