package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Where a sentence may ask for a second thing, and what each request then says. */
class AssistantRequestsTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun aSentenceIsCutAtTheWordsOfItsOwnLanguage() {
        assertEquals(listOf("Zeig den Kalender", "die Aufgaben"), pieces("Zeig den Kalender und die Aufgaben", "de"))
        assertEquals(listOf("Plan a meeting"), pieces("Plan a meeting", "en"))
        assertEquals(listOf("Do I have meetings"), pieces("Do I have meetings", "en"))
        assertEquals(listOf("Otevři kontakty", "nastavení"), pieces("Otevři kontakty a nastavení", "cs"))
        assertEquals(listOf("Otwórz kontakty", "ustawienia"), pieces("Otwórz kontakty i ustawienia", "pl"))
    }

    @Test
    fun theWordOfTheOrderSaysNothing() {
        assertEquals(listOf("Ruf Anna an", "zeig die Termine"), pieces("Ruf Anna an und dann zeig die Termine", "de"))
        assertEquals(listOf("Call Anna", "open the calendar"), pieces("Call Anna, then open the calendar", "en"))
    }

    @Test
    fun aSubordinateClauseStaysWithWhatItHangsOn() {
        assertEquals(1, pieces("Schreib Oma, dass das Training ausfällt", "de").size)
        assertEquals(1, pieces("When I get home, remind me about the laundry", "en").size)
        assertEquals(1, pieces("Bylo by fajn, kdybys mi zítra připomněl", "cs").size)
        assertEquals(1, pieces("Byłoby miło, gdyby aplikacja była ciemna", "pl").size)
        assertEquals(2, pieces("Open the calendar and when is my next meeting", "en").size)
    }

    @Test
    fun aFullStopEndsARequestAndADateDoesNot() {
        assertEquals(2, pieces("Zeig den Kalender. Lösch die Notiz.", "de").size)
        assertEquals(1, pieces("Termin am 12. Dezember", "de").size)
        assertEquals(1, pieces("Hin- und Rückfahrt buchen", "de").size)
    }

    @Test
    fun joinedAgainNothingIsLost() {
        val said = "Notier Mehl, Zucker und auch Eier"
        assertEquals(said, AssistantRequests.pieces(said, "de").reduce { all, next -> all + next }.text)
    }

    @Test
    fun eachRequestKeepsItsOwnWords() {
        val act = act("Trag morgen um zehn einen Termin ein und erinnere mich am Freitag an die Wäsche")
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, act.skill.id)
        assertEquals(CorpusCatalog.REMINDER_CREATE, act.also?.id)
        assertEquals(
            listOf("Trag morgen um zehn einen Termin ein", "erinnere mich am Freitag an die Wäsche"), act.requests
        )
    }

    @Test
    fun oneVerbServesTwoNouns() {
        val act = act("Lösch die Erinnerungen und die Einkaufsliste")
        assertEquals(listOf("reminder_clear", "shopping_clear"), listOf(act.skill.id, act.also?.id))
        assertEquals("Lösch die Einkaufsliste", act.requests.last())
    }

    @Test
    fun whatIsWrittenDownIsNoSecondRequest() {
        listOf(
            "Erinnere mich an Milch und Brot",
            "Erinnere mich daran, Milch zu holen und Anna anzurufen",
            "Schick Jonas eine Nachricht, dass das Training ausfällt",
            "Ich muss morgen zur Post, sag mir Bescheid",
            "Ich muss um fünf raus, stell einen Wecker",
            "Ich möchte wissen, wie viele Notizen ich habe",
            "In zwanzig Minuten, erinnere mich an die Nudeln"
        ).forEach { assertEquals(it, null, act(it).also) }
    }

    /** "Montags und mittwochs" is one answer to how often - and "montags ..., freitags ..." are two reminders. */
    @Test
    fun howOftenIsNotCutInTwo() {
        listOf("Trag montags und mittwochs um acht Hanteln ein", "Erinnere mich am 1. und 15. jedes Monats an die Miete", "Erinnere mich jeden Montag und jeden Freitag an die Bücherei")
            .forEach { assertEquals(it, null, act(it).also) }
        assertEquals(CorpusCatalog.REMINDER_CREATE, act("Erinnere mich montags an den Müll und erinnere mich freitags an die Wäsche").also?.id)
    }

    @Test
    fun twoNotesAreTwo() {
        val act = act("Erinnere mich morgen an die Milch und erinnere mich am Freitag an die Wäsche")
        assertEquals(listOf(CorpusCatalog.REMINDER_CREATE, CorpusCatalog.REMINDER_CREATE), listOf(act.skill.id, act.also?.id))
    }

    private fun act(sentence: String): AssistantUnderstanding.Act {
        val result = AssistantEngine.understand(sentence, CorpusCatalog.index("de"), today)
        return result as? AssistantUnderstanding.Act ?: throw AssertionError("$sentence -> $result")
    }

    private fun pieces(sentence: String, language: String) = AssistantRequests.pieces(sentence, language).map { it.text }

    /** "An hour and a half", a relative clause and a reason ask for nothing of their own. */
    @Test
    fun whatBelongsToTheRequestStaysWithIt() {
        assertEquals(1, pieces("Set a timer for two and a half hours", "en").size)
        assertEquals(1, pieces("Nastav minutku na hodinu a půl", "cs").size)
        assertEquals(1, pieces("Zeig die Notiz, die ich gestern geschrieben habe", "de").size)
        assertEquals(emptyList<String>(), act("Zeig mir den Kalender, ich hab gleich Pause").requests)
        assertEquals(emptyList<String>(), act("Pack Nudeln, Reis und Senf auf die Einkaufsliste").requests)
    }

    @Test
    fun theOrderStandsBehindItsReason() {
        fun order(said: String, language: String = "de", isWhole: Boolean = false) =
            AssistantRequests.orderBehindReason(said, CorpusCatalog.index(language), today, isWhole)
        assertEquals("mach das Handy leise", order("Ich sitze im Konzert, mach das Handy leise"))
        assertEquals("tell Mark", order("I'm on the train, tell Mark", "en"))
        // What it is about stands in the reason.
        assertNull(order("Ich hab am Freitag Friseur, trag das ein", isWhole = true))
        listOf("Bitte, mach das Licht aus", "Ich will Kaffee, Tee", "Kalender", ",").forEach { assertNull(it, order(it)) }
    }

    @Test
    fun theOrderBehindAReasonNeedsNoComma() {
        fun order(said: String, language: String = "de") = AssistantRequests.orderBehindReason(said, CorpusCatalog.index(language), today)
        assertEquals("mach das Handy leise", order("Ich sitze im Konzert mach das Handy leise"))
        assertEquals("tell Mark", order("I'm on the train tell Mark", "en"))
        // Somebody does it there, and nobody is told to.
        listOf("Ich hoffe dass ich mach was du sagst", "Mach das Licht aus").forEach { assertNull(it, order(it)) }
        assertNull(order("I want to call Mark", "en"))
    }

    /** A smiley or three dots behind the sentence ask for nothing, and are no reason to fall over. */
    @Test
    fun whatHasNoWordsAsksForNothing() {
        assertEquals(1, pieces("Zeig mir den Kalender! \uD83D\uDE00", "de").size)
        listOf("Zeig mir den Kalender! \uD83D\uDE00", "Zeig mir den Kalender. :)", "Notier, dass Paul später kommt und :-)", "Erinnere mich an Reis, Nudeln, ...")
            .forEach { assertEquals(it, null, act(it).also) }
    }

    /** "After that" comes before what is to be done next - and before a noun it only says when. */
    @Test
    fun afterThatIsNotAfterThatThing() {
        assertEquals(2, pieces("Ring Emma and after that show my notes", "en").size)
        assertEquals(1, pieces("Write down that we eat first and after that meeting go home", "en").filter { it.startsWith("meeting") }.size + 1)
        assertEquals(null, act("Erinnere mich daran, die Wäsche aufzuhängen und nach dem Essen den Timer zu stoppen").also)
    }

    /** The second half says what the first one means. */
    @Test
    fun whatIsNotNeededIsTakenAwayOnce() {
        val act = act("Ich brauche die Notiz nicht mehr, lösch sie")
        assertEquals(CorpusCatalog.NOTE_DELETE, act.skill.id)
        assertEquals(null, act.also)
    }

    /** A pasted letter is one note. It is read in one go, not once more for each of its sentences. */
    @Test(timeout = 20_000)
    fun aLongTextIsOneNote() {
        val letter = "Liebe Nachbarn, wie jedes Jahr wird im Mai der Hof gestrichen. Bitte räumt die Fahrräder weg, was stehen bleibt, kommt in den Keller. ".repeat(40)
        val act = act("Neue Notiz: $letter")
        assertEquals(CorpusCatalog.NOTE_CREATE, act.skill.id)
        assertEquals(null, act.also)
    }
}
