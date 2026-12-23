package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantTimes
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowStart
import com.nmd.assistantkit.flow.AssistantOption
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a line says to an open question - as its answer, or as a correction of an earlier one. */
class AssistantLineTest {

    @Test
    fun anAnswerIsTheValueOfTheOpenQuestion() {
        assertEquals(AssistantLine.Answer.Value("09:00"), read("um neun", TIME))
        assertNull(read("keine Ahnung", TIME))
    }

    @Test
    fun aChoiceIsAlsoNamedByItsPlace() {
        assertEquals(AssistantLine.Answer.Value("red"), read("red", COLOUR, "time" to "09:00"))
        assertEquals(AssistantLine.Answer.Value("blue"), read("die zweite", COLOUR, "time" to "09:00"))
    }

    @Test
    fun anEarlierAnswerIsCorrected() {
        val corrected = AssistantLine.Answer.Correction(TIME, "10:00")
        assertEquals(corrected, read("nein, um zehn", COLOUR, "time" to "09:00"))
        // Said without a "no": nothing the open question can use, but the one before can.
        assertEquals(corrected, read("um zehn", COLOUR, "time" to "09:00"))
    }

    /** With the summary on screen only an explicit correction changes anything. */
    @Test
    fun theSummaryIsChangedByACorrectionAlone() {
        val all = arrayOf("time" to "09:00", "colour" to "red")
        assertEquals(AssistantLine.Answer.Correction(TIME, "10:00"), read("nein, um zehn", null, *all))
        assertNull(read("um zehn", null, *all))
        assertNull(read("ja", null, *all))
    }

    @Test
    fun withoutAnOperationThereIsNoAnswer() {
        val line = AssistantLine.read("nein", last = null, selection = null, operation = null, index = AssistantIndex())
        assertTrue(line.cancels)
        assertNull(line.answer)
        assertNull(line.reply)
    }

    private fun read(text: String, step: AssistantStep?, vararg values: Pair<String, String>) = AssistantLine.read(
        text = text,
        last = null,
        selection = null,
        operation = AssistantLine.Operation(Operation, step, values.toMap(), values.map { it.first }),
        index = AssistantIndex()
    ).answer

    /** A time first, then a colour. */
    private object Operation : AssistantFlow {
        override val job = "paint"
        override suspend fun prepare() = AssistantFlowStart.Ready(UiText.DynamicString(""), TIME)
        override fun next(values: Map<String, String>) = listOf(TIME, COLOUR).firstOrNull { it.slot !in values }
        override fun summary(values: Map<String, String>) = emptyList<com.nmd.assistantkit.flow.AssistantSummaryRow>()
        override suspend fun submit(values: Map<String, String>) = AssistantJobResult(true, UiText.DynamicString(""))
        override fun parse(step: AssistantStep, input: String): String? =
            if (step == TIME) AssistantTimes.time(input) else input.takeIf { said -> COLOUR.options.any { it.value == said } }
    }

    private companion object {
        val TIME = AssistantStep("time", UiText.DynamicString("When?"), AssistantSlotKind.TIME)
        val COLOUR = AssistantStep(
            "colour", UiText.DynamicString("Which?"), AssistantSlotKind.CHOICE,
            options = listOf("red", "blue").map { AssistantOption(it, UiText.DynamicString(it)) }
        )
    }
}
