package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantReferences
import com.nmd.assistantkit.core.AssistantReplyResolver
import com.nmd.assistantkit.core.AssistantSemanticCategory
import com.nmd.assistantkit.core.AssistantSemantics
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowCorrection
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.ui.models.AssistantMessage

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
    val answer: Answer?
) {

    sealed interface Answer {

        /** The value of the open question. */
        data class Value(val value: String) : Answer

        /** Another value for a question that was answered before. */
        data class Correction(val step: AssistantStep, val value: String) : Answer
    }

    /** The operation that is running, as it stood when the line was typed. */
    class Operation(
        val flow: AssistantFlow,
        /** The open question - `null` while the summary waits for its confirmation. */
        val step: AssistantStep?,
        val values: Map<String, String>,
        val answered: List<String>
    )

    companion object {

        fun read(
            text: String,
            last: AssistantMessage?,
            selection: AssistantReplyResolver.Reply.Row?,
            operation: Operation?,
            index: AssistantIndex
        ) = AssistantLine(
            cancels = AssistantReferences.cancels(text),
            goesBack = AssistantReferences.goesBack(text),
            repeats = AssistantReferences.repeats(text),
            confirms = AssistantReferences.confirms(text),
            reply = last?.let { AssistantReplyResolver.resolve(text, it, selection) },
            answer = operation?.let { answer(text, it, index) }
        )

        private fun answer(text: String, operation: Operation, index: AssistantIndex): Answer? {
            val correction = AssistantReferences.correction(text)
            // Only an explicit correction may change anything while the summary is on screen.
            val step = operation.step ?: return correction?.let { corrected(it, operation, index) }
            // Explicit corrections must not silently become the answer to the next question.
            if (correction != null) return corrected(correction, operation, index)

            operation.flow.parse(step, text)?.let { return Answer.Value(it) }
            if (step.kind == AssistantSlotKind.CHOICE) {
                AssistantReferences.position(text, step.options.size)
                    ?.let { return Answer.Value(step.options[it].value) }
            }
            return corrected(text, operation, index)
        }

        /**
         * A value for a question answered before, the newest first. The draft is only probed, not
         * changed, and what is negated stays unresolved.
         */
        private fun corrected(text: String, operation: Operation, index: AssistantIndex): Answer? {
            val isNegated = AssistantSemanticCategory.NEGATION in AssistantSemantics.read(text, index).categories
            if (isNegated) return null
            return AssistantFlowCorrection
                .find(operation.flow, operation.values, operation.answered, operation.step, text)
                ?.let { (step, value) -> Answer.Correction(step, value) }
        }
    }
}
