package com.nmd.assistantkit.core

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The trace of one reading.
 *
 * It decides nothing, so what is tested is only that it says what it promises: every step of the
 * chain, in one place, for a sentence somebody is puzzled by.
 */
class AssistantDiagnosticsTest {

    private val today = LocalDate.of(2026, 9, 18)

    @Test
    fun `the trace names every step of the reading`() {
        val trace = AssistantDiagnostics.trace(
            "Trag mir morgen Urlaub ein",
            AssistantFixture.index,
            today
        )

        listOf("input", "normalized", "tokens", "scores", "result").forEach { step ->
            assertTrue(trace, trace.contains("$step:"))
        }

        assertTrue(trace, trace.contains(AssistantSemanticCategory.DATE.name))
        assertTrue(trace, trace.contains(today.plusDays(1).toString()))
        assertTrue(trace, trace.contains(AssistantFixture.request.id))
    }

    /** A sentence that reaches nothing still traces - that is the case worth looking at. */
    @Test
    fun `a sentence that reaches nothing still traces`() {
        val trace = AssistantDiagnostics.trace("blablabla", AssistantFixture.index, today)

        assertTrue(trace, trace.contains(AssistantUnderstanding.Unclear::class.simpleName.orEmpty()))
    }
}