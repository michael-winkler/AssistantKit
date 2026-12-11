package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * What the assistant made of an input, written out.
 *
 * **Why this exists.** Nearly every wrong answer the assistant has given looked the same from the
 * outside: it said something unhelpful. From the inside they are four different faults - a word
 * nobody wrote down, two capabilities within a point of each other, a question read as an order, a
 * date read as a number - and telling them apart by rerunning the sentence in one's head does not
 * work. This prints the whole chain the concept asks for (section 45): input, normalised, semantic
 * tokens, scores, chosen reading, confidence.
 *
 * **What it does not do.** It writes nothing anywhere. Whoever wants the line in a log passes it to
 * their own logger, in their own build type - the module has no logging of its own and is not going
 * to acquire one for this. Nothing here is on the path of an answer: the assistant behaves
 * identically whether or not anybody ever calls it.
 */
object AssistantDiagnostics {

    /**
     * The whole reading of one input, as lines.
     *
     * @param query what the user said, raw.
     * @param index the lookup index the answer was found in.
     * @param today the day relative dates were counted from.
     */
    fun trace(
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today()
    ): String {
        val meaning = AssistantSemantics.read(query, index, today)
        val scores = AssistantEngine.rank(query, index)
        val result = AssistantEngine.understand(query, index, today)

        return buildString {
            line(INPUT, query)
            line(NORMALIZED, AssistantEngine.normalize(query))
            line(TOKENS, meaning.tokens.joinToString(SEPARATOR) { token ->
                token.category.name + (token.normalizedValue?.let { "($it)" }.orEmpty())
            })
            line(SCORES, scores.take(SHOWN).joinToString(SEPARATOR) { score ->
                score.skill.id + "=" + score.points
            })
            line(RESULT, describe(result))
        }.trimEnd()
    }

    /** One reading, in a line - the shape the result is, and what it landed on. */
    private fun describe(result: AssistantUnderstanding): String = when (result) {
        is AssistantUnderstanding.Act ->
            result::class.simpleName + " " + result.skill.id + " @ " + result.confidence

        is AssistantUnderstanding.Explain ->
            result::class.simpleName + " " + result.entry.id

        is AssistantUnderstanding.NeedsClarification ->
            result::class.simpleName + " " + result.doubt.name + " " +
                    result.candidates.joinToString(SEPARATOR) { it.id }

        is AssistantUnderstanding.Unclear ->
            result::class.simpleName + " " + result.suggestions.joinToString(SEPARATOR) { it.id }
    }

    private fun StringBuilder.line(label: String, value: String) {
        append(label).append(": ").append(value).append('\n')
    }

    /** How many places of the ranking are worth reading. Enough to see the loser beside the winner. */
    private const val SHOWN = 5

    private const val SEPARATOR = ", "

    private const val INPUT = "input"
    private const val NORMALIZED = "normalized"
    private const val TOKENS = "tokens"
    private const val SCORES = "scores"
    private const val RESULT = "result"
}