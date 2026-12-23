package com.nmd.assistantkit.core

import java.time.LocalDate

/** One turn after resolving the dialogue, with the effective request passed to the host. */
data class AssistantDialogueTurn(val reading: AssistantReading, val request: String)

/** Keeps conversational precedence, clarification recovery and parameter inheritance in one tested path. */
object AssistantDialogue {

    /**
     * Reads [query] against what the conversation is waiting for.
     *
     * In this order: a correction ("nein, ich meinte ...") is read from its replacement; a value an
     * action asked for goes back to that action; an explicit answer to a pending choice (yes, no, a
     * position) never guesses; free text that reaches nothing keeps the pending question; a short
     * follow-up is carried on from the topic. Whatever [isOffered] refuses falls away.
     *
     * @param context what the last answer left open (see [AssistantContext]).
     * @param conversation which conversation the turn belongs to, for the usage log (its first
     * turn's timestamp); `0` for a caller that keeps none.
     * @param lessons what this person's own choices taught (see [AssistantLessons]).
     * @return the reading with its usage, and the request the host is to work with - the earlier
     * sentence joined with this one where the turn completes it.
     */
    fun interpret(
        context: AssistantContext,
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today(),
        conversation: Long = 0L,
        lessons: AssistantLessons = AssistantLessons.NONE,
        isOffered: (AssistantSkill) -> Boolean = { true }
    ): AssistantDialogueTurn {
        val started = System.nanoTime()
        // A correction belongs to the previous turn. Read its replacement as the request, while
        // leaving any negation inside that replacement intact for the normal safety policy.
        var requestText = if (context.topic != null || context.isWaiting || context.isRepairing) {
            AssistantReferences.correction(query) ?: query
        } else query
        var reading = AssistantEngine.interpret(requestText, index, today, isOffered, conversation, lessons)
        // A value-only first turn has no safe subject to inherit. Once the answer names a skill,
        // check the combined sentence again and keep it only if it still names that same skill.
        val namedTopic = (reading.result as? AssistantUnderstanding.Act)?.skill
        if (context.isRepairing && namedTopic != null) {
            val combined = AssistantContextResolver.completeTopic(
                context, requestText, namedTopic, index, today, isOffered
            )
            if (combined != null) {
                requestText = combined
                reading = AssistantEngine.interpret(combined, index, today, isOffered, conversation, lessons)
            }
        }
        // The value an action just asked for goes back to it - before the stricter reading of an
        // ordinary follow-up, and passed on the same way (see AssistantContextResolver.supplied).
        val inherited = (AssistantContextResolver.supplied(context, requestText, index, today)
            ?: AssistantContextResolver.followUp(context, requestText, index, today))
            ?.takeIf { isOffered(it.skill) }
        val answer = AssistantContextResolver.answer(context, requestText, index, today)
        val explicit = context.isWaiting && (
                AssistantReferences.confirms(requestText) || AssistantReferences.cancels(requestText) ||
                        AssistantReferences.position(requestText, context.pending.size) != null)
        val matched = inherited ?: reading.result
        val resolved = when {
            // A direct selection never guesses. If it is outside the displayed range, the same
            // choices stay on screen and the wording tells the person how to answer them.
            explicit -> answer ?: AssistantUnderstanding.NeedsClarification(
                context.pending, AssistantDoubt.REPHRASE
            )

            // Free text can be a new request, and a clear one takes over the conversation. When
            // it reaches nothing, however, it is an answer to the question we just asked, not a
            // reason to throw that question away. Keep its original request and candidates so the
            // next answer can still be a number, a title or an ordinary phrase about a candidate.
            matched is AssistantUnderstanding.Unclear -> answer ?: if (context.isWaiting) {
                AssistantUnderstanding.NeedsClarification(
                    context.pending, AssistantDoubt.REPHRASE
                )
            } else {
                matched
            }

            matched is AssistantUnderstanding.NeedsClarification && context.isWaiting -> answer
                ?: matched

            else -> matched
        }
        val base = when (resolved) {
            is AssistantUnderstanding.Act -> resolved.takeIf { isOffered(it.skill) }
                ?: AssistantUnderstanding.Unclear(emptyList())

            is AssistantUnderstanding.NeedsClarification -> resolved.candidates.filter(isOffered)
                .let {
                    if (it.isEmpty()) AssistantUnderstanding.Unclear(emptyList()) else resolved.copy(
                        candidates = it
                    )
                }

            is AssistantUnderstanding.Unclear -> resolved.copy(
                suggestions = resolved.suggestions.filter(
                    isOffered
                )
            )

            is AssistantUnderstanding.Explain -> resolved
        }
        // A short follow-up the matcher read on its own: the next one, the same question about
        // another subject, the same subject with another verb (see AssistantContextResolver.carried).
        val carried = if (inherited == null && !explicit) {
            AssistantContextResolver.carried(context, requestText, base, index, today, isOffered)
                ?.takeIf { isOffered(it.first.skill) }
        } else null
        val result = carried?.first ?: base
        val request = when {
            carried != null -> carried.second

            context.isWaiting && result is AssistantUnderstanding.NeedsClarification &&
                    result.doubt == AssistantDoubt.REPHRASE -> context.query

            inherited != null && result === inherited -> AssistantContextResolver.followUpQuery(
                context,
                requestText,
                today
            )

            result is AssistantUnderstanding.Act && context.pending.any { it.id == result.skill.id } -> {
                val merged = AssistantContextResolver.followUpQuery(context, requestText, today)
                if (merged == requestText) (context.query + " " + requestText).trim() else merged
            }

            // Of two requests in one sentence, each keeps the words it was made with.
            result is AssistantUnderstanding.Act && result.requests.isNotEmpty() -> result.requests.first()

            else -> requestText
        }
        val usage = reading.usage.copy(
            microseconds = (System.nanoTime() - started) / 1_000L,
            outcome = AssistantUsageOutcome.of(result),
            skill = when (result) {
                is AssistantUnderstanding.Act -> result.skill.id
                is AssistantUnderstanding.Explain -> result.skill?.id
                is AssistantUnderstanding.NeedsClarification -> result.candidates.firstOrNull()?.id
                is AssistantUnderstanding.Unclear -> null
            },
            confidence = when (result) {
                is AssistantUnderstanding.Act -> result.confidence
                is AssistantUnderstanding.NeedsClarification -> result.confidence
                else -> 0f
            }
        )
        return AssistantDialogueTurn(reading.copy(result = result, usage = usage), request)
    }
}