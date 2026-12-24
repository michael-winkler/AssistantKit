package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import com.nmd.assistantkit.corpus.CorpusTraining
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The rules the first round of corpus work added, each pinned to the sentence it was written for.
 *
 * The corpus (`AssistantCorpusTest`) says how much lands; these say why a given sentence does, so a
 * later change that undoes one of them fails here by name rather than as a figure that dropped.
 */
class AssistantCorpusRulesTest {

    private val today = LocalDate.of(2026, 3, 11)
    private val german = CorpusCatalog.index("de")
    private val english = CorpusCatalog.index("en")

    private fun understand(sentence: String, index: AssistantIndex = german) =
        AssistantEngine.understand(sentence, index, today)

    private fun actsOn(sentence: String, index: AssistantIndex = german): String? =
        (understand(sentence, index) as? AssistantUnderstanding.Act)?.skill?.id

    @Test
    fun aRefusalOfForgettingAsksToRemember() {
        assertFalse(AssistantSemantics.read("Vergiss nicht, mich an den Müll zu erinnern", german, today).refuses)
        assertFalse(AssistantSemantics.read("Nicht vergessen: Zahnarzt", german, today).refuses)
        assertFalse(AssistantSemantics.read("Don't forget the meeting", english, today).refuses)
        assertTrue(AssistantSemantics.read("Ich will keine Erinnerung anlegen", german, today).refuses)
        assertEquals(CorpusCatalog.REMINDER_CREATE, actsOn("Vergiss nicht, mich an den Müll zu erinnern"))
    }

    @Test
    fun aCalculationIsNotARequest() {
        listOf("Wie viel ist 17 mal 23", "5 plus 3", "Was ist 20 geteilt durch 4").forEach {
            assertFalse(it, understand(it) is AssistantUnderstanding.Act)
        }
        assertFalse(understand("What is 6 times 7", english) is AssistantUnderstanding.Act)
    }

    @Test
    fun aQuestionAboutADayGetsThatDaysData() {
        assertEquals(CorpusCatalog.APPOINTMENT_NEXT, actsOn("Was habe ich morgen für Termine"))
        assertEquals(CorpusCatalog.APPOINTMENT_NEXT, actsOn("Anything on my calendar today", english))
        // Without a day the door stays the answer: nothing names a reading.
        assertEquals(CorpusCatalog.CALENDAR, actsOn("Zeig mir den Kalender"))
    }

    @Test
    fun questionWordsCountInTheIndexLanguage() {
        assertTrue(AssistantEngine.asksQuestion("What do I still have to do", "en"))
        assertTrue(AssistantEngine.asksQuestion("Co jeszcze muszę zrobić", "pl"))
        assertTrue(AssistantEngine.asksQuestion("Co ještě musím udělat", "cs"))
        // The short Polish "co" must not reach into another language.
        assertFalse(AssistantEngine.asksQuestion("copy my note", "en"))
        assertTrue(AssistantEngine.asksQuestion("Wie viele Notizen habe ich", "en"))
    }

    @Test
    fun aRefusedDoorAsksBackInsteadOfOpening() {
        val refused = understand("Ich mag keine Notizen")
        assertTrue(refused is AssistantUnderstanding.NeedsClarification)
        assertEquals(AssistantDoubt.NEGATED, (refused as AssistantUnderstanding.NeedsClarification).doubt)
        // A question with a "keine" in it is still a question, not a refusal to ask back about.
        val asked = understand("Warum habe ich keine Notizen")
        assertFalse((asked as? AssistantUnderstanding.NeedsClarification)?.doubt == AssistantDoubt.NEGATED)
    }

    @Test
    fun aNegatedVerbDoesNotRefuseTheDoorNamedLater() {
        // Found in a host: the "nicht" belonged to the coming, so the door after it still opens.
        assertEquals(CorpusCatalog.CALENDAR, actsOn("Ich kann heute nicht kommen, zeig mir den Kalender"))
    }

    @Test
    fun anOrderAfterARefusalIsReadOnItsOwn() {
        assertEquals(CorpusCatalog.NOTES, actsOn("Ich will nicht in den Kalender, zeig mir die Notizen"))
        assertEquals(CorpusCatalog.NOTES, actsOn("I don't need the calendar, show me my notes", english))
        // No order after the comma: the refusal stands as it did.
        assertFalse(understand("Ich mag keine Notizen, wirklich") is AssistantUnderstanding.Act)
    }

    @Test
    fun whereAsksForTheThingNotForAnExplanation() {
        // Found in a host: "kde" was read as a question word and the sentence went to help.
        assertFalse(AssistantEngine.asksQuestion("Kde jsou moje poznámky", "cs"))
        assertFalse(AssistantEngine.asksQuestion("Where are my notes", "en"))
        assertEquals(CorpusCatalog.NOTES, actsOn("Kde jsou moje poznámky", CorpusCatalog.index("cs")))
    }

    @Test
    fun everydayWaysOfThrowingAwayCountAsCancel() {
        assertEquals(CorpusCatalog.REMINDER_CLEAR, actsOn("Weg mit den Erinnerungen"))
        assertEquals(CorpusCatalog.REMINDER_CLEAR, actsOn("Clear my reminders", english))
    }

    @Test
    fun aDayBesideTheBareSubjectMeansTheActionTheHostDeclared() {
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, actsOn("Am 3. März habe ich einen Termin beim Arzt"))
    }

    @Test
    fun stillAndAlreadyAreNeverSwappedIntoAKeyword() {
        // "was ist noch offen" became "was ist noch steht zu" and claimed every "steht".
        assertEquals(CorpusCatalog.APPOINTMENT_NEXT, actsOn("Was steht heute noch an"))
    }

    @Test
    fun aKeywordKeepsItsParticle() {
        // "was steht an" is "ansteht", not "steht": a list is not an appointment.
        assertFalse(actsOn("Was steht auf meiner Liste") == CorpusCatalog.APPOINTMENT_NEXT)
        assertEquals(CorpusCatalog.REMINDER_CLEAR, actsOn("Weg mit den Erinnerungen"))
    }

    @Test
    fun puttingAThingOnTheListCreatesIt() {
        assertEquals(CorpusCatalog.TASK_CREATE, actsOn("Setz das auf meine Aufgabenliste"))
        assertEquals(CorpusCatalog.TASK_CREATE, actsOn("Nimm das Einkaufen als Aufgabe auf"))
    }

    @Test
    fun theMainClauseSaysWhatToDo() {
        assertEquals(CorpusCatalog.REMINDER_CREATE, actsOn("Remind me to call the bank tomorrow", english))
        assertEquals(
            CorpusCatalog.REMINDER_CREATE,
            actsOn("Připomeň mi, abych zavolal mámě", CorpusCatalog.index("cs"))
        )
        // No main clause of its own: read whole.
        assertEquals(CorpusCatalog.CONTACT_CALL, actsOn("I want to call Anna", english))
    }

    @Test
    fun whatWasAskedFirstIsDoneFirst() {
        val result = understand("Trag mir morgen einen Termin ein und zeig mir meine Aufgaben")
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, (result as AssistantUnderstanding.Act).skill.id)
        assertEquals(CorpusCatalog.TASKS, result.also?.id)
    }

    @Test
    fun howAStockStandsIsABalanceQuestion() {
        val keywords = AssistantVocabulary.keywords(
            "", "de", subjects = listOf("konto"), verbs = setOf(AssistantWordGroup.BALANCE)
        )
        assertTrue(keywords.toString(), "konto wie steht" in keywords)
    }

    @Test
    fun whereIsOneThingSearchesForIt() {
        assertEquals(CorpusCatalog.NOTE_SEARCH, actsOn("Wo ist meine Notiz zum Urlaub"))
        assertEquals(CorpusCatalog.NOTE_SEARCH, actsOn("Where is my note about the trip", english))
        // The whole list is opened, not searched.
        assertEquals(CorpusCatalog.NOTES, actsOn("Wo sind meine Notizen"))
    }

    @Test
    fun somethingToPutDownForADayIsAskedWhere() {
        // The dentist is somebody one has an appointment with. Mowing the lawn may be any of three.
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, actsOn("Morgen Zahnarzt eintragen"))
        val result = understand("Morgen Rasen mähen eintragen")
        assertTrue(result is AssistantUnderstanding.NeedsClarification)
        val ids = (result as AssistantUnderstanding.NeedsClarification).candidates.map { it.id }
        assertTrue(ids.toString(), CorpusCatalog.APPOINTMENT_CREATE in ids)
        // A question with a day is not asked back about.
        assertFalse(understand("Was habe ich morgen eingetragen") is AssistantUnderstanding.NeedsClarification)
    }

    private fun skill(index: AssistantIndex, id: String) = index.skills.first { it.skill.id == id }

    private fun withHelp(title: String, text: String) = german.copy(
        help = listOf(AssistantHelpEntry(id = "help", group = "", title = title, lines = listOf(text)))
    )

    @Test
    fun eachWordOfAPhraseIsSaidOnItsOwn() {
        // "zeigen" once as itself and once as a slip of "zeiten" is one word, not two.
        val index = german.copy(
            skills = listOf(
                skill(german, CorpusCatalog.NOTES).copy(keywords = listOf("zeiten zeigen")),
                skill(german, CorpusCatalog.TASKS).copy(keywords = listOf("anweisungen"))
            )
        )
        assertEquals(CorpusCatalog.TASKS, actsOn("Anweisungen zeigen", index))
    }

    @Test
    fun theQuestionBonusNeedsTheHeading() {
        val index = withHelp("Konto und Profil", "Hier steht diesen Monat alles über dein Konto.")
        assertFalse(understand("Was habe ich diesen Monat notiert?", index) is AssistantUnderstanding.Explain)
    }

    @Test
    fun aQuestionAfterOnesOwnStateGetsTheState() {
        val index = withHelp("Notizen und Aufgaben", "Was eine Notiz von einer Aufgabe unterscheidet.")
        assertFalse(understand("Sind meine Notizen schon fertig?", index) is AssistantUnderstanding.Explain)
        assertFalse(understand("Welche Notizen sind noch nicht fertig?", index) is AssistantUnderstanding.Explain)
    }

    @Test
    fun aQuestionForAWordOrAWayIsExplained() {
        val meaning = withHelp("Was eine Notiz bedeutet", "Eine Notiz ist ein kurzer Text.")
        assertTrue(understand("Was bedeutet Notiz?", meaning) is AssistantUnderstanding.Explain)
        val way = withHelp("Eine Notiz schreiben", "Tippe auf Neu und schreibe los.")
        assertTrue(understand("Wie schreibe ich eine Notiz?", way) is AssistantUnderstanding.Explain)
    }

    @Test
    fun whereIsTheDoorOpensIt() {
        val index = withHelp("Wo die Notizen liegen", "Die Notizen findest du im Menü.")
        assertEquals(CorpusCatalog.NOTES, actsOn("Wo sind die Notizen?", index))
    }

    @Test
    fun aHyphenatedWordIsAlsoReadJoined() {
        val index = german.copy(
            skills = listOf(
                skill(german, CorpusCatalog.CONTACTS).copy(keywords = listOf("mailadresse")),
                skill(german, CorpusCatalog.SETTINGS).copy(keywords = listOf("adresse"))
            ),
            // Its own two skills, not the weights of the whole catalogue it was copied from.
            weights = emptyMap()
        )
        assertEquals(CorpusCatalog.CONTACTS, actsOn("E-Mail-Adresse von Anna", index))
    }

    @Test
    fun notYetIsAStateInAQuestion() {
        assertFalse(AssistantSemantics.read("Welche Aufgaben sind noch nicht erledigt?", german, today).refuses)
        assertTrue(AssistantSemantics.read("Trag noch keine Aufgabe ein", german, today).refuses)
    }

    @Test
    fun newVerbGroupsAreThereInEveryLanguage() {
        val change = AssistantVocabulary.keywords("", "de", listOf("adresse"), setOf(AssistantWordGroup.CHANGE))
        assertTrue(change.toString(), "adresse aendern" in change)
        val start = AssistantVocabulary.keywords("", "pl", listOf("czas"), setOf(AssistantWordGroup.START))
        assertTrue(start.toString(), "czas zacznij" in start)
        val stop = AssistantVocabulary.keywords("", "cs", listOf("cas"), setOf(AssistantWordGroup.STOP))
        assertTrue(stop.toString(), "cas ukonci" in stop)
    }

    @Test
    fun aVerbOfCreatingAgreesWithTheActionADayImplies() {
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, actsOn("Trag mir Freitag was in den Kalender ein"))
        // Another verb says something else and keeps the door.
        assertEquals(CorpusCatalog.CALENDAR, actsOn("Zeig mir den Kalender für Freitag"))
    }

    @Test
    fun aQuestionForANumberIsNotExplained() {
        val index = withHelp("Notizen zählen lassen", "So siehst du, wie viele Notizen du hast.")
        assertEquals(CorpusCatalog.NOTE_COUNT, actsOn("Wie viele Notizen habe ich?", index))
    }

    /** One loud word of the catalogue does not make a sentence one for this app. */
    @Test
    fun aWordOfTheCatalogueInASentenceFromOutsideIsNotActedOn() {
        listOf("Wie steht der Euro zum Dollar", "Wann fährt der nächste Bus", "Spiel das neue Album von Coldplay").forEach {
            assertFalse(it, understand(it) is AssistantUnderstanding.Act)
        }
    }

    /**
     * What the networks alone find is asked about before anything is written.
     *
     * With a word in front, because the app's own sentence is no finding: it says itself what it is for.
     */
    @Test
    fun aWritingReadingTheRulesDidNotFindIsNeverSure() {
        val sentences = CorpusTraining.all("de").values.flatten().map { "Du, ${it.text}" }.filterIndexed { at, _ -> at % 400 == 0 }
        assertTrue(sentences.size > 15)
        sentences.forEach { sentence ->
            val ruled = AssistantEngine.openContextOf(sentence, german, today)?.ruled ?: return@forEach
            val result = understand(sentence) as? AssistantUnderstanding.Act ?: return@forEach
            if (result.skill.writes && result.skill.id != (ruled as? AssistantUnderstanding.Act)?.skill?.id) {
                assertTrue("$sentence: ${result.confidence}", result.confidence < AssistantPolicy.SURE)
            }
        }
    }

    /** The bare list is never the end of it, and it takes a word for it to clear one. */
    @Test
    fun nothingIsClearedWithoutAVerbForIt() {
        listOf("Alle Erinnerungen", "Alle meine Erinnerungen", "Erinnerungen").forEach { assertEquals(it, CorpusCatalog.REMINDERS, actsOn(it)) }
        listOf("Lösch bitte alle Erinnerungen", "Alle Erinnerungen weg").forEach { assertEquals(it, CorpusCatalog.REMINDER_CLEAR, actsOn(it)) }
        // It sounds like it and has no word for it: both are offered.
        val asked = understand("Erinnerungen komplett auf null") as AssistantUnderstanding.NeedsClarification
        assertEquals(listOf(CorpusCatalog.REMINDERS, CorpusCatalog.REMINDER_CLEAR), asked.candidates.map { it.id })
    }

    /** Weighing needs sentences to have learnt from; a catalogue of keywords keeps the rules. */
    @Test
    fun onlyATaughtCatalogueIsWeighed() {
        assertTrue(german.isTaught)
        assertFalse(AssistantFixture.index.isTaught)
    }

    /** Butter is mostly wanted, and taken off the list all the same: an order to take something away adds nothing. */
    @Test
    fun whatIsToGoIsNeverAdded() {
        listOf(
            "de" to "Nimm die Butter wieder von der Liste", "en" to "Take the cheese off my list", "pl" to "Skreśl ser z listy", "cs" to "Vyškrtni vajíčka ze seznamu"
        ).forEach { (language, said) ->
            val meant = when (val result = AssistantEngine.understand(said, CorpusCatalog.index(language), today)) {
                is AssistantUnderstanding.Act -> listOf(result.skill)
                is AssistantUnderstanding.NeedsClarification -> result.candidates
                is AssistantUnderstanding.Unclear -> result.suggestions
                is AssistantUnderstanding.Explain -> emptyList()
            }.map { it.id }
            assertTrue("$said: $meant", CorpusCatalog.SHOPPING_CLEAR in meant && CorpusCatalog.SHOPPING_ADD !in meant)
        }
    }

    /** What stands in front of the colon says what it is, and what is written down may sound like anything. */
    @Test
    fun whatIsAnnouncedIsPutDown() {
        listOf(
            Triple("de", "Neue Notiz: Liebes Team, wie immer ist am Freitag Schluss um zwei. Bitte schaltet die Heizung aus.", CorpusCatalog.NOTE_CREATE),
            Triple("de", "Aufgabe: die Lampe im Flur ausmachen", CorpusCatalog.TASK_CREATE),
            Triple("en", "Note: the spare key is under the blue pot", CorpusCatalog.NOTE_CREATE)
        ).forEach { (language, said, meant) ->
            val result = AssistantEngine.understand(said, CorpusCatalog.index(language), today)
            assertEquals(said, meant, (result as? AssistantUnderstanding.Act)?.skill?.id)
        }
    }
}
