package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * What the assistant is allowed to do on a guess.
 *
 * **The asymmetry this is about.** A missed intent costs one more sentence; a wrong one that writes
 * costs a booking somebody has to delete by hand, and in the leave case a request their supervisor
 * has already seen. So the rules here are deliberately one-sided: when in doubt, ask.
 */
class AssistantSafetyTest {

    private val index = AssistantFixture.index

    private fun understand(query: String) = AssistantEngine.understand(query, index)

    // ------------------------------------------------------------------- risk

    @Test
    fun `every kind of skill knows what it costs`() {
        assertEquals(AssistantCommandRisk.NAVIGATION, AssistantFixture.open.risk)
        assertEquals(AssistantCommandRisk.WRITE, AssistantFixture.request.risk)
        assertEquals(AssistantCommandRisk.READ_ONLY, AssistantFixture.balance.risk)
        assertEquals(AssistantCommandRisk.WRITE, AssistantFixture.toggle.risk)
        assertEquals(
            AssistantCommandRisk.DESTRUCTIVE,
            AssistantFixture.request.copy(destroys = true).risk
        )
    }

    // ------------------------------------------------------------------- the policy

    /** An action that writes asks first, however clear the sentence was. */
    @Test
    fun `a write is confirmed even when it was understood perfectly`() {
        assertTrue(AssistantPolicy.confirms(AssistantFixture.toggle, confidence = 1f))
        assertTrue(AssistantPolicy.confirms(AssistantFixture.request.copy(destroys = true), 1f))
    }

    /** An operation collects its values and shows a summary - a question in front is one too many. */
    @Test
    fun `a clear operation starts without a second question`() {
        assertFalse(AssistantPolicy.confirms(AssistantFixture.request, confidence = 1f))
    }

    /** Barely understood is not understood: then even the operation is asked about first. */
    @Test
    fun `anything barely understood is confirmed`() {
        val barely = AssistantPolicy.SURE - 0.1f

        assertTrue(AssistantPolicy.confirms(AssistantFixture.request, barely))
        assertTrue(AssistantPolicy.confirms(AssistantFixture.balance, barely))
    }

    /** Opening is offered and never done, so it needs no question of its own. */
    @Test
    fun `opening a screen is never confirmed`() {
        assertFalse(AssistantPolicy.confirms(AssistantFixture.open, confidence = 0f))
    }

    /**
     * A host without modules: the list of a feature and the action beside it share the screen, and
     * the list is no second reading somebody has to be asked about.
     */
    @Test
    fun `the screen an action belongs to is no rival of it`() {
        fun confidence(routeOfTheList: String): Float {
            val list = AssistantFixture.open.copy(module = null, route = routeOfTheList)
            val request = AssistantFixture.request.copy(module = null, route = "vacation")
            val result = AssistantEngine.understand(
                "Urlaub im Mai",
                index.copy(
                    skills = listOf(
                        AssistantSkillEntry(request, "Urlaub beantragen", "", listOf("urlaub mai", "urlaub")),
                        AssistantSkillEntry(list, "Urlaub", "", listOf("urlaub"))
                    )
                )
            )
            return (result as AssistantUnderstanding.Act).confidence
        }

        assertTrue(confidence(routeOfTheList = "vacation") > confidence(routeOfTheList = "elsewhere"))
    }

    // ------------------------------------------------------------------- refusals

    /** A refused instruction writes nothing - the strictest rule there is. */
    @Test
    fun `a refusal never reaches something that writes`() {
        val refusals = listOf(
            "Ich will keinen Urlaub beantragen",
            "Trag mir bitte keinen Urlaub ein",
            "Nicht einstempeln bitte"
        )

        refusals.forEach { query ->
            val result = understand(query)
            val acted = (result as? AssistantUnderstanding.Act)?.skill

            assertFalse(query, acted?.writes == true)
        }
    }

    /** And it is asked about rather than silently answered with something else. */
    @Test
    fun `a refusal is asked back about`() {
        val result = understand("Ich will keinen Urlaub beantragen")

        assertTrue(result.toString(), result is AssistantUnderstanding.NeedsClarification)
        assertEquals(
            AssistantDoubt.NEGATED,
            (result as AssistantUnderstanding.NeedsClarification).doubt
        )
        assertTrue("Nichts Schreibendes darf angeboten werden", result.candidates.none { it.writes })
    }

    /**
     * A refusal reaches only its own clause.
     *
     * "Trag mir Urlaub ein, aber nicht fuer Montag" carries a "nicht" and is an instruction all the
     * same: the refusal belongs to the Monday. The scope is drawn the way NegEx has drawn it in
     * clinical text since 2001 - the trigger reaches to the end of its statement, and a word like
     * "aber" starts a new one.
     */
    @Test
    fun `a refusal reaches only its own clause`() {
        val scoped = understand("Trag mir Urlaub ein, aber nicht fuer Montag")

        assertTrue(scoped.toString(), scoped is AssistantUnderstanding.Act)
        assertEquals(AssistantFixture.request.id, (scoped as AssistantUnderstanding.Act).skill.id)
    }

    /** And it has to have something to refuse: a "nicht" with nothing in its clause refuses none. */
    @Test
    fun `a refusal with nothing in its scope refuses nothing`() {
        val meaning = AssistantSemantics.read(
            "Trag mir Urlaub ein, aber nicht fuer Montag",
            index,
            java.time.LocalDate.of(2026, 9, 18)
        )

        assertTrue(meaning.isNegated)
        assertFalse(meaning.refuses)
    }

    /** "Nicht nur" is not a refusal at all - NegEx calls it a pseudo-negation. */
    @Test
    fun `a pseudo negation does not refuse`() {
        val meaning = AssistantSemantics.read(
            "Nicht nur Urlaub sondern auch die Arbeitszeit",
            index,
            java.time.LocalDate.of(2026, 9, 18)
        )

        assertFalse(meaning.refuses)
    }

    /** Two opposite instructions in one sentence are neither of the two. */
    @Test
    fun `a contradiction is asked back about`() {
        val result = understand("Urlaub beantragen und wieder stornieren")

        assertTrue(result.toString(), result is AssistantUnderstanding.NeedsClarification)
        assertEquals(
            AssistantDoubt.CONTRADICTION,
            (result as AssistantUnderstanding.NeedsClarification).doubt
        )
    }

    // ------------------------------------------------------------------- confidence

    /** A sentence that names one thing outright is more certain than one that names two. */
    @Test
    fun `confidence follows the evidence`() {
        val clear = AssistantEngine.confidenceOf(points = 12, runnerUp = 0)
        val contested = AssistantEngine.confidenceOf(points = 12, runnerUp = 11)
        val weak = AssistantEngine.confidenceOf(points = 4, runnerUp = 3)

        assertTrue(clear > contested)
        assertTrue(contested > weak)
        assertEquals(1f, clear, TOLERANCE)
        assertEquals(0f, AssistantEngine.confidenceOf(points = 0, runnerUp = 0), TOLERANCE)
    }

    /** A single keyword with nothing against it is enough to act on. */
    @Test
    fun `one clear keyword is over the line`() {
        assertTrue(AssistantEngine.confidenceOf(points = 4, runnerUp = 0) >= AssistantPolicy.SURE)
    }

    /** What the assistant answers with carries the number it decided by. */
    @Test
    fun `an answer carries its own confidence and ranking`() {
        val result = understand("Urlaub beantragen") as AssistantUnderstanding.Act

        assertEquals(AssistantFixture.request.id, result.skill.id)
        assertTrue(result.confidence > 0f)
        assertTrue(result.scores.isNotEmpty())
        assertEquals(result.skill.id, result.scores.first().skill.id)
    }

    private companion object {

        const val TOLERANCE = 0.001f
    }

    /**
     * An app need not say that a timer that is stopped is gone: what starts or stops something is held back
     * by a "no" and by a question, and runs at once where it is ordered.
     */
    @Test
    fun `what stops something is not stopped by a refusal or a question`() {
        fun runs(language: String, query: String): Boolean {
            val act = AssistantEngine.understand(query, CorpusCatalog.index(language), LocalDate.of(2026, 3, 11)) as? AssistantUnderstanding.Act
            return act?.skill?.id == CorpusCatalog.TIMER_STOP && !AssistantPolicy.confirms(act.skill, act.confidence)
        }
        listOf(
            "de" to "Den Timer nicht stoppen", "de" to "Stopp mir bloß den Timer nicht", "de" to "Ich brauche den Timer noch, nicht ausschalten",
            "de" to "Vergiss den Timer nicht", "de" to "Halt den Timer bitte nicht an", "pl" to "Ten minutnik jest mi potrzebny, nie wyłączaj go", "de" to "Soll ich den Timer ausmachen?", "en" to "Please don't stop the timer", "en" to "I need that timer, don't stop it",
            "en" to "Shall I stop the timer?", "pl" to "Nie zatrzymuj tego minutnika", "cs" to "Nezastavuj tu minutku"
        ).forEach { (language, query) -> assertFalse(query, runs(language, query)) }
        listOf("de" to "Mach den Timer aus", "en" to "Stop the timer", "pl" to "Wyłącz minutnik", "cs" to "Vypni minutku")
            .forEach { (language, query) -> assertTrue(query, runs(language, query)) }
    }

    /** "Vergiss ... nicht" sounds like calling something off, and wants to be reminded of it. */
    @Test
    fun `what is not to be forgotten is a reminder and never taken away`() {
        listOf("Vergiss den Timer nicht", "Vergiss den Wecker nicht", "Vergiss den Friseur am Dienstag nicht", "Vergiss den Termin mit Sandra nicht").forEach { query ->
            val act = AssistantEngine.understand(query, CorpusCatalog.index("de"), LocalDate.of(2026, 3, 11)) as? AssistantUnderstanding.Act
            assertEquals(query, CorpusCatalog.REMINDER_CREATE, act?.skill?.id)
        }
    }
}
