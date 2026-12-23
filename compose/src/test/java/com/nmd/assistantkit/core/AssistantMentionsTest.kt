package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import com.nmd.assistantkit.corpus.CorpusDialogues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What a sentence leaves out because it was said a moment ago. */
class AssistantMentionsTest {

    private val today = LocalDate.of(2026, 3, 11)

    // ------------------------------------------------------------------- "it", "her"

    @Test
    fun theThingGoesWhereTheShortWordStood() {
        assertEquals("lösch die Notiz über den Urlaub", resolved("lösch sie", "Such die Notiz über den Urlaub", CorpusCatalog.NOTE_SEARCH))
        assertEquals("delete my note about the garden", resolved("delete it", "Find my note about the garden", CorpusCatalog.NOTE_SEARCH, "en"))
        assertEquals("usuń notatkę o ogrodzie", resolved("usuń ją", "Znajdź notatkę o ogrodzie", CorpusCatalog.NOTE_SEARCH, "pl"))
        assertEquals("smaž poznámku o zahradě", resolved("smaž ji", "Najdi poznámku o zahradě", CorpusCatalog.NOTE_SEARCH, "cs"))
    }

    @Test
    fun thePersonGoesWhereTheShortWordStood() {
        assertEquals("schick Anna eine Nachricht", resolved("schick ihr eine Nachricht", "Ruf Anna an", CorpusCatalog.CONTACT_CALL))
        assertEquals("text Peter", resolved("text him", "Call Peter", CorpusCatalog.CONTACT_CALL, "en"))
    }

    @Test
    fun aGermanVerbMayStandAroundIt() {
        assertEquals(
            "wirf die Notiz zum Umzug weg", resolved("wirf die weg", "Such die Notiz zum Umzug", CorpusCatalog.NOTE_SEARCH)
        )
    }

    /** An "it" that stands for nothing, a polite "Sie", an article and a clause point at nothing. */
    @Test
    fun whatPointsAtNothingStaysAsItWasSaid() {
        listOf(
            "wie spät ist es", "gibt es Neues", "Können Sie mir helfen", "mach das Licht aus",
            "erinnere mich daran, dass Peter kommt"
        ).forEach { assertNull(it, resolved(it, "Such die Notiz über den Urlaub", CorpusCatalog.NOTE_SEARCH)) }
        assertNull(resolved("what time is it", "Find my note about the garden", CorpusCatalog.NOTE_SEARCH, "en"))
    }

    @Test
    fun onlyASentenceWithoutAThingOfItsOwnIsBare() {
        assertTrue(mention("öffne sie", "Such die Notiz über den Urlaub", CorpusCatalog.NOTE_SEARCH)!!.isBare)
        assertTrue(mention("lösch sie alle", "Such die Notiz über den Urlaub", CorpusCatalog.NOTE_SEARCH)!!.isBare)
        assertFalse(mention("mach es dunkel", "Such die Notiz über den Urlaub", CorpusCatalog.NOTE_SEARCH)!!.isBare)
    }

    // ------------------------------------------------------------------- "and butter"

    @Test
    fun oneMoreOfTheSameTakesThePlaceOfTheLast() {
        assertEquals("Setz Butter auf die Einkaufsliste", more("und Butter", "Setz Milch auf die Einkaufsliste", CorpusCatalog.SHOPPING_ADD))
        assertEquals("Setz Hefe auf die Einkaufsliste", more("ach und Hefe bitte", "Setz Milch auf die Einkaufsliste", CorpusCatalog.SHOPPING_ADD))
        assertEquals("Wann hat Peter Geburtstag", more("und Peter?", "Wann hat Anna Geburtstag", CorpusCatalog.BIRTHDAY_NEXT))
        assertEquals("Put cheese on the shopping list", more("and cheese", "Put bread on the shopping list", CorpusCatalog.SHOPPING_ADD, "en"))
    }

    @Test
    fun anotherPersonGetsTheSameMessage() {
        assertEquals(
            "Schreib Lisa dass ich später komme",
            more("und Lisa auch", "Schreib Peter dass ich später komme", CorpusCatalog.MESSAGE_SEND)
        )
    }

    @Test
    fun aCorrectedNameTakesThePlaceOfTheWrongOne() {
        assertEquals("Ruf Lisa an", more("nein, Lisa", "Ruf Peter an", CorpusCatalog.CONTACT_CALL))
        assertEquals("Ruf Lisa an", more("nee, die Lisa", "Ruf Peter an", CorpusCatalog.CONTACT_CALL))
        assertEquals("Call Lisa", more("no, Lisa", "Call Peter", CorpusCatalog.CONTACT_CALL, "en"))
    }

    /** A question, a verb, a refusal or something from outside is no further thing for the list. */
    @Test
    fun anotherSentenceIsNotOneMoreOfTheSame() {
        listOf("und wie wird das Wetter", "und das Wetter?", "und lösch die Notiz", "Butter", "ach nein, vergiss es", "und das").forEach {
            assertNull(it, more(it, "Setz Milch auf die Einkaufsliste", CorpusCatalog.SHOPPING_ADD))
        }
    }

    // ------------------------------------------------------------------- "make it eight"

    @Test
    fun aNewValueLeavesTheRestAsItWas() {
        assertEquals("Erinnere mich um acht an den Müll", changed("nein, um acht", "Erinnere mich um sieben an den Müll"))
        assertEquals("Stell einen Wecker auf halb acht", changed("lieber halb acht", "Stell einen Wecker auf sieben"))
        assertEquals("Timer auf 15 Minuten", changed("mach 15 draus", "Timer auf 10 Minuten"))
        assertEquals("Set an alarm for eight", changed("make it eight", "Set an alarm for seven"))
        assertEquals("Erinnere mich um vier an den Anruf", changed("sagen wir vier", "Erinnere mich um drei an den Anruf"))
    }

    @Test
    fun aTimeThatWasMissingIsAdded() {
        assertEquals("Remind me to water the plants at six", changed("actually at six", "Remind me to water the plants"))
    }

    @Test
    fun aDayIsChangedWithItsPartOfTheDay() {
        assertEquals("Erinnere mich an die Tabletten morgen Abend", changed("und morgen Abend auch", "Erinnere mich heute Abend an die Tabletten"))
        assertEquals("Erinnere mich an die Tabletten morgen", changed("mach morgen draus", "Erinnere mich heute an die Tabletten"))
    }

    @Test
    fun aSentenceWithMoreInItIsNoCorrection() {
        listOf("Weck mich um acht", "zeig mir die 3 letzten Notizen", "lieber Tee", "und morgen").forEach {
            assertNull(it, changed(it, "Stell einen Wecker auf sieben"))
        }
    }

    // ------------------------------------------------------------------- what comes of it

    @Test
    fun whatTakesAwayIsAlwaysAskedAbout() {
        val turn = talk("Such die Notiz über den Urlaub > lösch sie")
        val act = turn.reading.result as AssistantUnderstanding.Act
        assertEquals(CorpusCatalog.NOTE_DELETE, act.skill.id)
        assertEquals("lösch die Notiz über den Urlaub", turn.request)
        assertTrue(act.skill.writes)
    }

    /** Never something else, only because the verb is known from there. */
    @Test
    fun whatCannotBeDeletedDeletesNothingElse() {
        listOf("Zeig mir den Kontakt von Herrn Weber > lösch ihn", "Wie viele Aufgaben hab ich noch > lösch sie alle").forEach {
            assertFalse(it, talk(it).reading.result is AssistantUnderstanding.Act)
        }
    }

    @Test
    fun aSentenceThatIsClearByItselfStaysWhatItIs() {
        assertEquals(CorpusCatalog.DARK_MODE, skill("Zeig mir meine Notizen > mach es dunkel"))
        assertNotEquals(CorpusCatalog.SHOPPING_CLEAR, skill("Zeig mir die Einkaufsliste > mach es heller"))
        assertEquals(CorpusCatalog.TIMER_STOP, skill("Starte einen Timer für 5 Minuten > stopp ihn"))
    }

    // ------------------------------------------------------------------- helpers

    private fun mention(query: String, said: String, topic: String, language: String = "de"): AssistantMentions.Resolved? {
        val index = CorpusCatalog.index(language)
        return AssistantMentions.resolved(query, said, skillOf(topic, index), index, today)
    }

    private fun resolved(query: String, said: String, topic: String, language: String = "de") =
        mention(query, said, topic, language)?.requests?.first()

    private fun more(query: String, said: String, topic: String, language: String = "de"): String? {
        val index = CorpusCatalog.index(language)
        return AssistantMentions.more(query, said, skillOf(topic, index), index, today)
    }

    private fun changed(query: String, said: String) = AssistantMentions.changed(query, said, today)

    private fun talk(turns: String) = CorpusDialogues.lastTurn(turns, CorpusCatalog.index("de"), today)

    private fun skill(turns: String) = (talk(turns).reading.result as? AssistantUnderstanding.Act)?.skill?.id

    private fun skillOf(id: String, index: AssistantIndex) = index.skills.first { it.skill.id == id }.skill
}
