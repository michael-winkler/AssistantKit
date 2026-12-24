package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What the person's own choices teach - and what they may not. */
class AssistantLessonsTest {

    private val today = LocalDate.of(2026, 3, 11)
    private val index = CorpusCatalog.index("de")

    @Test
    fun theSameWordsMeanTheSameAgain() {
        assertTrue("nothing to learn", read(ASKED) is AssistantUnderstanding.NeedsClarification)
        val lessons = taught(ASKED, CorpusCatalog.APPOINTMENT_CREATE)

        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, act(ASKED, lessons).skill.id)
        assertEquals("the day is not what was learnt", CorpusCatalog.APPOINTMENT_CREATE, act("Am Freitag Rasen mähen eintragen", lessons).skill.id)
    }

    @Test
    fun whatResemblesALessonFollowsItOnlyWhereNothingElseWasUnderstood() {
        val lessons = taught(ASKED, CorpusCatalog.APPOINTMENT_CREATE)

        listOf("Zeig mir meine Aufgaben", "Wie viele Notizen habe ich", "Stell einen Wecker auf sieben").forEach {
            assertEquals(it, act(it, AssistantLessons.NONE), act(it, lessons))
        }
    }

    @Test
    fun whatWritesIsStillConfirmed() {
        val lessons = taught("Mach mal den Tisch leer", CorpusCatalog.REMINDER_CLEAR)
        val act = act("Mach mal den Tisch leer", lessons)

        assertEquals(CorpusCatalog.REMINDER_CLEAR, act.skill.id)
        assertTrue(AssistantPolicy.confirms(act.skill, act.confidence))
    }

    /** A guess the person said yes to is none any more. */
    @Test
    fun aConfirmedGuessIsNotAskedAboutAgain() {
        val guess = act(GUESSED, AssistantLessons.NONE)
        assertTrue("no guess", AssistantPolicy.confirms(guess.skill, guess.confidence))

        val known = act(GUESSED, taught(GUESSED, guess.skill.id))
        assertEquals(guess.skill.id, known.skill.id)
        assertFalse(AssistantPolicy.confirms(known.skill, known.confidence))
        assertTrue("offered beside itself", known.alternatives.isEmpty())
    }

    @Test
    fun aCorrectionCountsFromTheSecondTime() {
        val once = AssistantLessons.NONE.with("Zeig mir die Liste", CorpusCatalog.SHOPPING, isSure = false, index, today)
        val twice = once.with("Zeig mir die Liste", CorpusCatalog.SHOPPING, isSure = false, index, today)

        assertEquals(null, once.same("Zeig mir die Liste", today))
        assertEquals(CorpusCatalog.SHOPPING, twice.same("Zeig mir die Liste", today))
    }

    @Test
    fun aCorrectionTakesBackWhatWasLearnt() {
        val lessons = taught(ASKED, CorpusCatalog.APPOINTMENT_CREATE)
            .with(ASKED, CorpusCatalog.REMINDER_CREATE, isSure = false, index, today)

        assertEquals(null, lessons.same(ASKED, today))
        assertEquals(1, lessons.toList().size)
    }

    @Test
    fun aSkillThatIsNotOfferedIsNotReached() {
        val lessons = taught(ASKED, CorpusCatalog.APPOINTMENT_CREATE)
        val reading = AssistantEngine.interpret(
            ASKED, index, today, isOffered = { it.id != CorpusCatalog.APPOINTMENT_CREATE }, lessons = lessons
        ).result

        assertNotEquals(CorpusCatalog.APPOINTMENT_CREATE, (reading as? AssistantUnderstanding.Act)?.skill?.id)
    }

    @Test
    fun aDayAloneTeachesNothing() {
        assertEquals(0, taught("morgen um 8", CorpusCatalog.APPOINTMENT_CREATE).toList().size)
        assertEquals(0, taught("am Montag um acht", CorpusCatalog.APPOINTMENT_CREATE).toList().size)
    }

    private fun taught(sentence: String, skillId: String) =
        AssistantLessons.NONE.with(sentence, skillId, isSure = true, index, today)

    private fun read(sentence: String, lessons: AssistantLessons = AssistantLessons.NONE) =
        AssistantEngine.interpret(sentence, index, today, lessons = lessons).result

    private fun act(sentence: String, lessons: AssistantLessons): AssistantUnderstanding.Act =
        read(sentence, lessons).let { it as? AssistantUnderstanding.Act ?: throw AssertionError("$sentence -> $it") }

    private companion object {
        /** A reminder, an appointment or a task - nobody can tell but the person. */
        const val ASKED = "Morgen Rasen mähen eintragen"

        /** Understood, but not surely. */
        const val GUESSED = "Lass Tom bitte wissen, dass es bei mir später wird"
    }
}
