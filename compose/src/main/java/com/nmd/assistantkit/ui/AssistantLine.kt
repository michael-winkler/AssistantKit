package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantAbility
import com.nmd.assistantkit.core.AssistantContents
import com.nmd.assistantkit.core.AssistantDurations
import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantFacts
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantItself
import com.nmd.assistantkit.core.AssistantPolicy
import com.nmd.assistantkit.core.AssistantReferences
import com.nmd.assistantkit.core.AssistantReplyResolver
import com.nmd.assistantkit.core.AssistantSkill
import com.nmd.assistantkit.core.AssistantUnderstanding
import com.nmd.assistantkit.core.AssistantWhen
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowReading
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.ui.models.AssistantMessage
import java.time.LocalDate

/**
 * What a line says to the conversation it was typed into - before anybody asks what it means on its
 * own (see [AssistantViewModel]).
 *
 * Worked out in one go and away from the main thread: the short words are quickly read, but an
 * answer to an open question is held against dates, times and everything answered before. What
 * follows from it is decided on the main thread, where the conversation lives.
 */
internal class AssistantLine(
    val cancels: Boolean,
    val goesBack: Boolean,
    val repeats: Boolean,
    val confirms: Boolean,
    /** What it refers to in the last answer, `null` when it refers to nothing there. */
    val reply: AssistantReplyResolver.Reply?,
    /** What it says to the running operation, `null` without one or when it says nothing to it. */
    val answer: Answer?,
    /** What it asks for besides the running operation: something to look at, or what comes after a yes. */
    val request: Request? = null,
    /** It asks to take back what was done last, whenever that was. */
    val undoes: Boolean = false,
    /** It takes back what was done a moment ago: "ach nee, doch nicht". */
    val regrets: Boolean = false,
    /** What it asks in the middle of an operation that no skill is needed for. */
    val aside: Aside? = null
) {

    sealed interface Answer {

        /**
         * The value of the open question, and those of later ones that were said with it, by their slot.
         *
         * @property again the question that has to be asked once more because of it.
         */
        data class Value(val value: String, val more: Map<String, String> = emptyMap(), val again: AssistantStep? = null) : Answer

        /** Other values for questions that were answered before, and those of open ones said with them. */
        data class Correction(
            val changes: List<Pair<AssistantStep, String>>, val more: Map<String, String> = emptyMap(), val again: AssistantStep? = null
        ) : Answer {
            constructor(step: AssistantStep, value: String) : this(listOf(step to value))
        }

        /** A question that was answered before is to be asked once more. */
        data class Again(val step: AssistantStep) : Answer
    }

    /** "Welcher Tag ist heute?", "Wer kann das sehen?": answered at once, and the operation goes on. */
    class Aside(val fact: AssistantFacts.Fact? = null, val itself: List<AssistantItself.Topic> = emptyList())

    /** A skill, what was said of it, and what becomes of the operation it was said in. */
    class Request(val skill: AssistantSkill, val said: String, val place: Place)

    /** Where a request that comes in the middle of an operation belongs. */
    enum class Place {

        /** "Zeig mir erst den Kalender": looked at now, and the operation goes on. */
        ASIDE,

        /** "Setz noch Milch auf die Liste", "ja, und zeig mir die Kontakte": once the operation is finished. */
        AFTER,

        /** "Vergiss es, zeig mir die Kontakte": the operation ends for it. */
        INSTEAD,

        /** "Nein, als Erinnerung": the same once more, as something else. */
        SAME
    }

    /** The operation that is running, as it stood when the line was typed. */
    class Operation(
        val flow: AssistantFlow,
        /** The open question - `null` while the summary waits for its confirmation. */
        val step: AssistantStep?,
        val values: Map<String, String>,
        val answered: List<String>,
        /** What it was begun with and what it is called - an early hour means another thing to an alarm. */
        val began: String = "",
        /** The sentence alone. */
        val sentence: String = ""
    )

    companion object {

        fun read(
            text: String,
            last: AssistantMessage?,
            selection: AssistantReplyResolver.Reply.Row?,
            operation: Operation?,
            index: AssistantIndex,
            isOffered: (AssistantSkill) -> Boolean = { true },
            today: LocalDate = Assistant.today(),
            done: AssistantSkill? = null
        ): AssistantLine {
            val confirmed = AssistantReferences.agrees(text)
            val answer = if (confirmed) null else operation?.let { answer(text, it, index, today) }
            val request = operation?.takeIf { !confirmed && !AssistantReferences.refuses(text) }
                ?.let { request(text, it, answer, index, isOffered, today) }
            val aside = operation?.takeIf { !confirmed && request == null }?.let { aside(text, it, answer, index, today) }
            val named = done?.let { namesOf(it, index) }
            return AssistantLine(
                // "Alles gut" may be the text that was asked for.
                cancels = AssistantReferences.refuses(text) || operation?.step == null && AssistantReferences.declines(text),
                goesBack = AssistantReferences.goesBack(text),
                repeats = AssistantReferences.repeats(text),
                confirms = confirmed || request?.place == Place.AFTER && AssistantReferences.behindYes(text) != null,
                reply = last?.let { AssistantReplyResolver.resolve(text, it, selection) },
                answer = answer.takeIf { request == null && aside == null },
                request = request,
                // A question for a text takes it: "Vrať to" may be what somebody wants to be reminded of.
                undoes = operation?.step?.kind != AssistantSlotKind.TEXT && AssistantReferences.undoes(text, named.orEmpty()),
                regrets = AssistantReferences.regrets(text, named?.takeIf { !done.destroys }),
                aside = aside
            )
        }

        /**
         * What [text] asks in the middle of [operation] and the telephone or the assistant can tell. "Welcher Tag ist heute?"
         * is no answer to "Für wann?", though it names a day; "3 mal 4" may well be one to "Wie viele?".
         */
        private fun aside(text: String, operation: Operation, answer: Answer?, index: AssistantIndex, today: LocalDate): Aside? {
            val said = AssistantItself.read(text, index)
            if (AssistantItself.Topic.NEED in said.topics) return Aside(itself = said.topics)
            if (operation.step?.kind == AssistantSlotKind.TEXT) return null
            AssistantFacts.of(text, index, today)?.takeIf { answer == null || it.isOfTheCalendar }?.let { return Aside(fact = it) }
            // "Halt den Mund" is no other text for the note, though any words could be one: "den Mund".
            val isAnswer = answer != null && (said.isOpen || !answer.isOnlyWords)
            return said.topics.takeIf { !isAnswer && it.isNotEmpty() && it.none(MEANT_FOR_IT::contains) }?.let { Aside(itself = it) }
        }

        /** Whether it changes nothing but a text. */
        private val Answer.isOnlyWords: Boolean
            get() = this is Answer.Correction && more.isEmpty() && changes.all { (step, _) -> step.kind == AssistantSlotKind.TEXT }

        /**
         * What is said to the operation and not to the assistant: what is wrong is asked of the values on screen, starting
         * over is not to lose them unasked, and "Passt schon" may be a yes or a no.
         */
        private val MEANT_FOR_IT = setOf(AssistantItself.Topic.WRONG, AssistantItself.Topic.NEW, AssistantItself.Topic.FINE)

        private val AssistantFacts.Fact.isOfTheCalendar: Boolean
            get() = when (this) {
                is AssistantFacts.Fact.Sum, is AssistantFacts.Fact.Measured -> false
                AssistantFacts.Fact.Coin, is AssistantFacts.Fact.Dice, is AssistantFacts.Fact.AnyNumber, is AssistantFacts.Fact.AnyOf -> false
                else -> true
            }

        /** What [skill] is called, for whoever says "lösch die Notiz wieder" of what it just made. */
        private fun namesOf(skill: AssistantSkill, index: AssistantIndex): Set<String> =
            index.skills.firstOrNull { it.skill.id == skill.id }?.let { AssistantEngine.tokenize(it.title).toSet() }.orEmpty()

        /**
         * What [text] asks for in the middle of [operation] beside answering it - or `null`. A question
         * for a text takes any words, so nothing is one there.
         */
        private fun request(
            text: String, operation: Operation, answer: Answer?, index: AssistantIndex, isOffered: (AssistantSkill) -> Boolean, today: LocalDate
        ): Request? {
            if (operation.step?.kind == AssistantSlotKind.TEXT) return null
            fun understood(said: String) = AssistantEngine.understand(said, index, today, isOffered) as? AssistantUnderstanding.Act
            fun sure(said: String) = understood(said)?.takeIf { it.confidence >= AssistantPolicy.SURE }?.skill

            // "Ja, und zeig mir die Kontakte" is a yes where what follows it is understood as well.
            if (operation.step == null) AssistantReferences.behindYes(text)?.let { rest ->
                understood(rest)?.let { return Request(it.skill, rest, Place.AFTER) }
            }
            AssistantReferences.behindRefusal(text)?.let { rest ->
                understood(rest)?.let { return Request(it.skill, rest, Place.INSTEAD) }
            }
            if (AssistantWhen.among(text, today) != null) return null
            AssistantReferences.otherKind(text)?.let { kind ->
                val skill = listOfNotNull(kind).plus(NEW[index.language].orEmpty().map { "$it $kind" }).firstNotNullOfOrNull { said ->
                    sure(said)?.takeIf { it.writes && it.ability == AssistantAbility.FLOW }
                }
                if (skill != null && skill.job != operation.flow.job) return Request(skill, operation.sentence, Place.SAME)
            }

            val isRequest = AssistantEngine.asksQuestion(text, index.language) || AssistantEngine.tokenize(text).any {
                AssistantEngine.isVerb(it, index) || AssistantContents.isVerbOfPutting(it) || AssistantContents.keeps(listOf(it))
            }
            if (!isRequest) return null
            val act = understood(text) ?: return null
            if (act.skill.isLookedAt) return if (act.confidence >= AssistantPolicy.SURE) Request(act.skill, text, Place.ASIDE) else null
            // What is to be written down has to say what: "trag das ein" is about what is on screen.
            val isWhole = AssistantContents.asked(text, today = today) != null || AssistantDurations.target(text) != null
            return Request(act.skill, text, Place.AFTER).takeIf { answer == null && isWhole }
        }

        /** The plainest way to ask for something new of a kind, whatever gender it has. */
        private val NEW = mapOf(
            "de" to listOf("Neue", "Neuer", "Neues"), "en" to listOf("New"),
            "pl" to listOf("Nowe", "Nowa", "Nowy"), "cs" to listOf("Nová", "Nový", "Nové")
        )

        /** Only shows or tells something: it can be had in the middle of an operation. */
        private val AssistantSkill.isLookedAt: Boolean get() = !writes && ability != AssistantAbility.FLOW

        private fun answer(text: String, operation: Operation, index: AssistantIndex, today: LocalDate): Answer? {
            val said = AssistantFlowReading(operation.flow, operation.step, operation.values, operation.answered, index, today, operation.began)
                .read(text) ?: return null
            val open = operation.step?.slot
            if (said.changed.isNotEmpty()) return Answer.Correction(said.changed, said.taken, said.again)
            open?.let { said.taken[it] }?.let { return Answer.Value(it, said.taken - open, said.again) }
            return said.again?.let(Answer::Again)
        }
    }
}
