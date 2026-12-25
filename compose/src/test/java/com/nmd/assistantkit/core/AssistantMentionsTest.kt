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

    // ------------------------------------------------------------------- "not Fritz but Franz"

    /** The wrong one goes out of the last request and the right one in, the rest stays. */
    @Test
    fun theRightOneTakesThePlaceOfTheWrongOne() {
        listOf(
            Triple("Schick Fritz den Schlüsselcode", "nicht Fritz, Franz!", "Schick Franz den Schlüsselcode"),
            Triple("Setz Mehl auf die Einkaufsliste", "nein, Zucker, nicht Mehl", "Setz Zucker auf die Einkaufsliste"),
            Triple("Add flour to the shopping list", "sorry, not flour but brown sugar", "Add brown sugar to the shopping list"),
            Triple("Napisz do Adama, że jadę", "nie do Adama, do Ewy", "Napisz do Ewy, że jadę"),
            Triple("Schick Fritz den Schlüsselcode", "nicht an Fritz, an Franz", "Schick Franz den Schlüsselcode"), Triple("Zavolej Petrovi", "ne Petrovi, Pavlovi", "Zavolej Pavlovi"), Triple("Setz Reis und Eis auf die Liste", "nicht Eis, Obst", "Setz Reis und Obst auf die Liste"),
            Triple("Erinnere mich morgen an die Mülltonne", "nicht erst morgen, heute Abend schon", "Erinnere mich heute Abend an die Mülltonne"),
            Triple("Připomeň mi zítra popelnici", "ne zítra, dnes večer", "Připomeň mi dnes večer popelnici")
        ).forEach { (before, reply, request) -> assertEquals(reply, request, AssistantMentions.replaced(reply, before)) }
        val asked = talk("Schreib Fritz, dass ich später komme > nicht Fritz, Franz!").reading.result as AssistantUnderstanding.Act
        assertTrue("it writes: ${asked.confidence}", asked.skill.id == CorpusCatalog.MESSAGE_SEND && asked.confidence < AssistantPolicy.SURE)
        listOf("nicht heute, bitte", "nicht Mehl", "das Mehl ist nicht alle").forEach { assertNull(it, AssistantMentions.replaced(it, "Setz Mehl auf die Einkaufsliste")) }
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

    @Test
    fun aDayAndATimeChangeTogether() {
        assertEquals(
            "Trag um neun Friseur ein am Samstag", changed("am Samstag aber erst um neun", "Trag am Freitag um zehn Friseur ein")
        )
        assertEquals("Trag morgen um elf Zahnarzt ein", changed("verschieb das auf elf", "Trag morgen um zehn Zahnarzt ein"))
    }

    @Test
    fun theLengthOfTimeIsTakenFromTheLastQuestion() {
        assertEquals("Wie viel habe ich ausgegeben letzten Monat", changed("und letzten?", "Wie viel habe ich diesen Monat ausgegeben"))
        assertNull(changed("und letzten?", "Zeig mir meine Notizen"))
    }

    // ------------------------------------------------------------------- less than a sentence

    @Test
    fun theOtherWayRound() {
        assertEquals("Mach hell", AssistantMentions.opposite("doch lieber wieder hell", "Mach dunkel"))
        assertEquals("Turn the sound on", AssistantMentions.opposite("and back on again", "Turn the sound off"))
        assertNull(AssistantMentions.opposite("hell", "Zeig mir meine Notizen"))
        assertNull(AssistantMentions.opposite("die helle Lampe", "Mach dunkel"))
    }

    @Test
    fun howMuchOfItIsWanted() {
        val said = "Setz Milch auf die Einkaufsliste"
        assertEquals("Setz zwei Liter Milch auf die Einkaufsliste", amount("zwei Liter", said, CorpusCatalog.SHOPPING_ADD))
        assertNull(amount("zwei Liter", "Setz 3 Liter Milch auf die Einkaufsliste", CorpusCatalog.SHOPPING_ADD))
        assertNull(amount("zwei Hunde", said, CorpusCatalog.SHOPPING_ADD))
        assertNull(amount("zwei Liter", "Wie viele Notizen habe ich", CorpusCatalog.NOTE_COUNT))
    }

    @Test
    fun anOrderAloneIsForWhatWasSaidLast() {
        assertTrue(mention("lies mal vor", "Such die Notiz über den Urlaub", CorpusCatalog.NOTE_SEARCH)!!.isVerbAlone)
        assertEquals(CorpusCatalog.TIMER_STOP, skill("Stell einen Timer auf 10 Minuten > stopp"))
    }

    @Test
    fun whatIsOnItAsksForTheList() {
        assertEquals(CorpusCatalog.SHOPPING, skill("Setz Milch auf die Einkaufsliste > was steht da jetzt alles drauf"))
    }

    @Test
    fun anHourBeforeIsBeforeWhatWasPutDown() {
        val turn = talk("Trag Freitag um zehn Zahnarzt ein > erinnere mich eine Stunde vorher")
        assertEquals(CorpusCatalog.REMINDER_CREATE, (turn.reading.result as AssistantUnderstanding.Act).skill.id)
        assertTrue(turn.request, "Zahnarzt" in turn.request && "Freitag" in turn.request)
    }

    /** What the networks take the new word for by itself has no say. */
    @Test
    fun oneMoreOfTheSameStaysWhereItWas() {
        val turn = talk("Setz Milch auf die Einkaufsliste > und Winterreifen")
        val act = turn.reading.result as AssistantUnderstanding.Act
        assertEquals(CorpusCatalog.SHOPPING_ADD, act.skill.id)
        assertTrue("written down without a question", act.confidence < AssistantPolicy.SURE)
        assertEquals("Setz Winterreifen auf die Einkaufsliste", turn.request)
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

    private fun amount(query: String, said: String, topic: String): String? {
        val index = CorpusCatalog.index("de")
        return AssistantMentions.amount(query, said, skillOf(topic, index), index, today)
    }

    private fun changed(query: String, said: String) = AssistantMentions.changed(query, said, today)

    private fun talk(turns: String) = CorpusDialogues.lastTurn(turns, CorpusCatalog.index("de"), today)

    private fun skill(turns: String) = (talk(turns).reading.result as? AssistantUnderstanding.Act)?.skill?.id

    private fun skillOf(id: String, index: AssistantIndex) = index.skills.first { it.skill.id == id }.skill

    /** "Ten minutes earlier" is a new time, though it does not say which. */
    @Test
    fun aTimeAndALengthAreMovedByAsMuchAsWasSaid() {
        fun changed(said: String, before: String) = AssistantMentions.changed(said, before, today)
        assertEquals("Stell den Wecker auf 06:45", changed("eine Viertelstunde früher", "Stell den Wecker auf sieben")?.replace("um ", ""))
        assertEquals("Stell den Timer auf 25 Minuten", changed("noch zehn Minuten dazu", "Stell den Timer auf 15 Minuten"))
        assertEquals("Set a timer for 12 minutes", changed("two minutes longer", "Set a timer for ten minutes"))
        assertNull(changed("ein Kaffee mehr", "Stell den Timer auf 15 Minuten"))
    }

    @Test
    fun aNameIsWhoWasMeantWhereverItStands() = assertEquals(
        "ruf Sabine an", resolved("ruf sie an", "Hast du die Adresse von Sabine", CorpusCatalog.CONTACT_SEARCH)
    )

    /** Which of them was asked for belongs to them: read out are the unread ones, and not all there are. */
    @Test
    fun `what is read out are the ones somebody asked for`() {
        fun said(language: String, first: String, then: String): AssistantDialogueTurn {
            val index = CorpusCatalog.index(language)
            val one = AssistantDialogue.interpret(AssistantContext(), first, index, today).reading.result as AssistantUnderstanding.Act
            return AssistantDialogue.interpret(AssistantContext().about(one.skill, first), then, index, today)
        }
        listOf(
            said("de", "Habe ich ungelesene Nachrichten", "lies sie mir mal vor") to "ungelesene",
            said("en", "Are there any new messages", "read them out") to "new",
            said("cs", "Mám nepřečtené zprávy", "přečti je") to "nepřečtené"
        ).forEach { (turn, which) ->
            assertEquals(turn.request, CorpusCatalog.MESSAGE_UNREAD, (turn.reading.result as AssistantUnderstanding.Act).skill.id)
            assertTrue(turn.request, which in turn.request)
        }
        assertEquals("lies meine Notizen vor", said("de", "Zeig meine Notizen", "lies sie vor").request)
    }
}
