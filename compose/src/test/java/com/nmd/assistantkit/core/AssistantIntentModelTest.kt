package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantIntentModelTest {

    private val request = AssistantFixture.request
    private val balance = AssistantFixture.balance
    private val entries = listOf(
        AssistantSkillEntry(
            request, "Urlaub beantragen", "A display-only description.", listOf("urlaubsantrag"),
            trainingPhrases = listOf("freie tage erholung", "auszeit zur erholung")
        ),
        AssistantSkillEntry(
            balance, "Resturlaub", "A display-only description.", listOf("resturlaub"),
            trainingPhrases = listOf("verbleibende tage guthaben", "mein freies guthaben")
        ),
        AssistantSkillEntry(
            AssistantFixture.toggle, "Arbeitszeit", "A display-only description.", listOf("einstempeln"),
            trainingPhrases = listOf("schicht beginnt jetzt", "dienst beginnt jetzt")
        )
    )
    private val index = AssistantFixture.index.copy(skills = entries)

    @Test
    fun `held out wording combines learned content words`() {
        val result = index.intentModel.predict("erholung bitte freie tage")
        assertEquals(request, result.first().skill)
        assertTrue(result.first().support.isFinite())
    }

    @Test
    fun `subwords tolerate a spelling absent from training`() {
        assertEquals(request, index.intentModel.predict("erholugn freie tage").first().skill)
    }

    @Test
    fun `unknown subject and isolated shared word abstain`() {
        listOf("", "tage", "starte bitte", "quantenphysik sternenstaub", "tage sternenstaub").forEach {
            assertTrue(it, index.intentModel.predict(it).isEmpty())
        }
    }

    @Test
    fun `known words cannot hide a mostly unknown topic`() {
        assertTrue(index.intentModel.predict("freie tage planeten wetter fussball galaxien").isEmpty())
    }

    /**
     * And they cannot hide a single one either.
     *
     * "Wie viel kostet ein Kaffee" is two words of the catalogue - a quantity and a verb - beside
     * one it has never seen, and the one it has never seen is what the sentence is about. Two out
     * of three is enough coverage, so without the familiarity bar the majority won and the app was
     * offered a leave forecast for a cup of coffee.
     */
    @Test
    fun `an unknown subject beside learned words abstains`() {
        assertTrue(index.intentModel.predict("freie tage quantenphysik").isEmpty())
    }

    @Test
    fun `display descriptions do not teach the model`() {
        assertTrue(index.intentModel.predict("display only description").isEmpty())
    }

    @Test
    fun `repeated input does not manufacture evidence`() {
        assertEquals(
            index.intentModel.predict("freie tage"),
            index.intentModel.predict("freie freie freie tage tage")
        )
        assertEquals(index.intentModel.predict("erholung"), index.intentModel.predict("erholung erholung erholung"))
        assertTrue(index.intentModel.predict("erholung erholungen").isEmpty())
    }

    @Test
    fun `duplicate training phrases do not change the distribution`() {
        val repeated = index.copy(skills = entries.map {
            it.copy(trainingPhrases = it.trainingPhrases + it.trainingPhrases)
        })
        assertEquals(index.intentModel.predict("freie tage"), repeated.intentModel.predict("freie tage"))
    }

    @Test
    fun `empty and oversized input abstain`() {
        assertTrue(AssistantIndex().intentModel.predict("freie tage").isEmpty())
        assertTrue(index.intentModel.predict("freie tage ".repeat(300)).isEmpty())
    }

    @Test
    fun `index copies rebuild the model`() {
        val changed = index.copy(skills = entries.drop(1))
        assertNotSame(index.intentModel, changed.intentModel)
        assertFalse(changed.intentModel.predict("freie tage erholung").any { it.skill == request })
    }

    /** In other words than the app's own: those are taken as they stand (see [AssistantWrittenTest]). */
    @Test
    fun `learned matches ask and never act`() = assertEquals(request, askedAbout("erholung freie tage"))

    @Test
    fun `questions and dates retain the learned subject`() {
        listOf("erholung freie tage?", "freie tage erholung morgen").forEach { assertEquals(it, request, askedAbout(it)) }
    }

    /** The skill [query] is asked back about first: "Do you mean ..." with a few of them, or whether to do the one. */
    private fun askedAbout(query: String): AssistantSkill = when (val result = AssistantEngine.understand(query, index)) {
        is AssistantUnderstanding.NeedsClarification -> result.candidates.first()
        is AssistantUnderstanding.Act -> result.skill.also { assertTrue("$query: ${result.confidence}", AssistantPolicy.confirms(it, result.confidence)) }
        else -> throw AssertionError("$query -> $result")
    }

    @Test
    fun `negated learned requests never offer writes`() {
        val result = AssistantEngine.understand("keine freie tage erholung", index)
        assertFalse(result is AssistantUnderstanding.Act)
        if (result is AssistantUnderstanding.NeedsClarification) {
            assertTrue(result.candidates.none { it.writes })
        }
        if (result is AssistantUnderstanding.Unclear) {
            assertTrue(result.suggestions.none { it.writes })
        }
    }

    @Test
    fun `unavailable learned skills are never offered`() {
        val result = AssistantEngine.understand("freie tage erholung", index) { it.id != request.id }
        if (result is AssistantUnderstanding.NeedsClarification) {
            assertTrue(result.candidates.none { it.id == request.id })
        }
        if (result is AssistantUnderstanding.Unclear) {
            assertTrue(result.suggestions.none { it.id == request.id })
        }
        assertFalse(result is AssistantUnderstanding.Act)
    }

    @Test
    fun `rule matches retain priority`() {
        val before = AssistantEngine.understand("resturlaub", AssistantFixture.index)
        val after = AssistantEngine.understand("resturlaub", index)
        assertEquals(
            (before as AssistantUnderstanding.Act).skill,
            (after as AssistantUnderstanding.Act).skill
        )
    }

    @Test
    fun `same evidence in different classes remains a choice`() {
        val ambiguous = index.copy(skills = entries.take(2).map {
            it.copy(trainingPhrases = listOf("freie tage erholung"))
        })
        val result = AssistantEngine.understand("freie tage erholung", ambiguous)
        // The same words for both speak for neither: the person chooses.
        assertEquals(entries.take(2).map { it.skill }, (result as AssistantUnderstanding.NeedsClarification).candidates)
    }

    @Test
    fun `the classifier learns localized examples without german specific rules`() {
        listOf("remaining annual allowance", "pozostałe wolne dni", "zbývající volné dny").forEach { phrase ->
            val localized = index.copy(skills = listOf(
                entries[0].copy(trainingPhrases = listOf("request holiday absence")),
                entries[1].copy(trainingPhrases = listOf(phrase))
            ))
            val reversed = phrase.split(" ").reversed().joinToString(" ")
            assertEquals(balance, localized.intentModel.predict(reversed).first().skill)
        }
    }
}