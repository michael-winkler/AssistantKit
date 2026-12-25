package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** How a talk goes on where no rule of grammar says so: it takes to know how people talk. */
class AssistantGoingOnTest {

    private val today = LocalDate.of(2026, 3, 11)

    private class Turn(val skill: String?, val confidence: Float, val request: String)

    private fun last(language: String, vararg said: String): Turn = last(CorpusCatalog.index(language), *said)

    private fun last(index: AssistantIndex, vararg said: String): Turn {
        var context = AssistantContext()
        var turn: AssistantDialogueTurn? = null
        said.forEach { query ->
            turn = AssistantDialogue.interpret(context, query, index, today).also { read ->
                (read.reading.result as? AssistantUnderstanding.Act)?.let { context = context.about(it.skill, read.request) }
            }
        }
        val act = turn!!.reading.result as? AssistantUnderstanding.Act
        return Turn(act?.skill?.id, act?.confidence ?: 0f, turn.request)
    }

    /** "Genauso lange" says how long only together with what was said before, and the host sees only this request. */
    @Test
    fun whatIsLeftOutComesFromTheLastRequest() = listOf(
        Triple("de", listOf("Stell den Timer auf acht Minuten", "die Kartoffeln brauchen genauso lange"), "acht Minuten"),
        Triple("en", listOf("Set a timer for eight minutes", "same again for the potatoes"), "eight minutes"),
        Triple("cs", listOf("Nastav minutku na osm minut", "brambory potřebují stejně"), "osm minut")
    ).forEach { (language, talk, value) ->
        val turn = last(language, *talk.toTypedArray())
        assertEquals(talk.last(), CorpusCatalog.TIMER_START, turn.skill)
        assertTrue(turn.request, value in turn.request)
    }

    /** Whoever has the day off wants the alarm to be quiet - and is asked first, for it was not said. */
    @Test
    fun aReasonIsUnderstoodAndAskedAbout() = last("de", "Weck mich um fünf Uhr", "ach, morgen hab ich ja frei").let {
        assertEquals(CorpusCatalog.ALARM_OFF, it.skill)
        assertTrue("${it.confidence}", it.confidence < AssistantPolicy.SURE)
    }

    @Test
    fun whatNeverBelongedHereIsNotDrawnIn() = listOf(
        "de" to listOf("Setz Mehl auf die Einkaufsliste", "und wer hat gestern gespielt?"), "en" to listOf("Add flour to the shopping list", "who won the match last night?"),
        "pl" to listOf("Dodaj mąkę do listy zakupów", "a kto wczoraj wygrał?"), "cs" to listOf("Přidej mouku na nákupní seznam", "a kdo včera vyhrál?")
    ).forEach { (language, talk) -> assertNull(talk.last(), last(language, *talk.toTypedArray()).skill) }

    /** A refusal is nothing to buy. */
    @Test
    fun aRefusalIsNotTheNextThingOnTheList() = listOf(
        "de" to listOf("Setz Mehl auf die Einkaufsliste", "ach nee, lass gut sein"), "en" to listOf("Add flour to the shopping list", "oh no, never mind"),
        "pl" to listOf("Dodaj mąkę do listy zakupów", "nie, zapomnij o tym"), "cs" to listOf("Přidej mouku na nákupní seznam", "ne, zapomeň na to")
    ).forEach { (language, talk) -> assertNull(talk.last(), last(language, *talk.toTypedArray()).skill) }

    /** All of it sounds like the timer, and like stopping it. Only a word that says so stops it without a question. */
    @Test
    fun whatRunsIsNotStoppedOnAGuess() = listOf(
        "de" to listOf("Stell den Timer auf zwölf Minuten", "lass ihn ruhig an", "das war's"),
        "en" to listOf("Set a timer for twelve minutes", "just let it run", "that's it"),
        "pl" to listOf("Ustaw minutnik na dwanaście minut", "niech sobie działa", "to wszystko"),
        "cs" to listOf("Nastav minutku na dvanáct minut", "nech ji běžet", "to je všechno")
    ).forEach { (language, talk) ->
        talk.drop(1).forEach { reply ->
            val turn = last(language, talk.first(), reply)
            assertTrue("$reply: ${turn.skill} ${turn.confidence}", turn.skill != CorpusCatalog.TIMER_STOP || turn.confidence < AssistantPolicy.SURE)
        }
    }

    /** "Bloß nicht wegwerfen" sounds like throwing away. Nobody is asked whether that is wanted. */
    @Test
    fun aNoIsNoOrder() = listOf(
        Triple("de", "Stell den Timer auf zwölf Minuten", "aber bloß nicht ausmachen"), Triple("en", "Set a timer for twelve minutes", "please don't switch it off"),
        Triple("de", "Zeig mir meine Notizen", "bloß keine davon wegwerfen"), Triple("de", "Zeig mir meine Erinnerungen", "die will ich alle behalten"),
        Triple("en", "Show me my reminders", "don't get rid of any of them"), Triple("en", "Show me the shopping list", "keep all of it, I still have to go"),
        Triple("pl", "Pokaż moje przypomnienia", "żadnego nie wyrzucaj"), Triple("cs", "Ukaž moje připomínky", "žádnou nevyhazuj")
    ).forEach { (language, before, reply) ->
        val turn = last(language, before, reply)
        assertTrue("$reply: ${turn.skill}", turn.skill !in setOf(CorpusCatalog.TIMER_STOP, CorpusCatalog.NOTE_DELETE, CorpusCatalog.REMINDER_CLEAR, CorpusCatalog.SHOPPING_CLEAR))
    }

    /** Not to be there is no refusal, but why it is to go. It is asked about first, as all that goes. */
    @Test
    fun aNoMayBeTheReason() = listOf(
        listOf("de", CorpusCatalog.APPOINTMENT_CANCEL, "Trag für Freitag um drei Fußpflege ein", "da bin ich ja gar nicht in der Stadt"),
        listOf("en", CorpusCatalog.APPOINTMENT_CANCEL, "Put foot care in for Friday at three", "she just rang, she can't do it"),
        listOf("de", CorpusCatalog.SUBSCRIPTION_CANCEL, "Zeig mir meine Abos", "das Fitnessstudio nutze ich gar nicht mehr"),
        listOf("pl", CorpusCatalog.SUBSCRIPTION_CANCEL, "Pokaż moje subskrypcje", "na siłownię już w ogóle nie chodzę"),
        listOf("cs", CorpusCatalog.SUBSCRIPTION_CANCEL, "Ukaž moje předplatné", "do posilovny už vůbec nechodím")
    ).forEach { (language, skill, before, reply) ->
        val turn = last(language, before, reply)
        assertEquals(reply, skill, turn.skill)
        assertTrue("$reply: ${turn.confidence}", turn.confidence < AssistantPolicy.SURE)
    }

    /** What is not to be sent is not sent, and what somebody is to be told may have any "no" in it. */
    @Test
    fun aNoMayBeWhatIsToBeSaid() {
        listOf(
            Triple("de", "Schreib Fritz, dass ich später komme", "nein, schick ihm bloß nichts"), Triple("en", "Text Fred that I'll be late", "please don't send him anything"),
            Triple("pl", "Napisz do Adama, że jadę", "nie wysyłaj mu nic"), Triple("cs", "Napiš Petrovi, že jedu", "nic mu neposílej")
        ).forEach { (language, before, reply) -> assertTrue(reply, last(language, before, reply).skill != CorpusCatalog.MESSAGE_SEND) }
        assertEquals(CorpusCatalog.MESSAGE_SEND, last("de", "Schreib Fritz, dass ich später komme", "nein, sag ihm lieber, ich komme gar nicht").skill)
        assertEquals(CorpusCatalog.MESSAGE_SEND, last("en", "Text Fred that I'll be late", "no, tell him I'm not coming at all").skill)
    }

    /** A remark is nothing to buy, and no question is about a trip because it follows an alarm. */
    @Test
    fun whatIsOnlySaidStaysAlone() = listOf(
        "de" to listOf("Setz Mehl auf die Einkaufsliste", "das wird ein guter Kuchen"), "en" to listOf("Wake me at six", "what's the capital of Peru"),
        "de" to listOf("Weck mich um sechs", "das wird hart"), "cs" to listOf("Vzbuď mě v šest", "to bude zase den")
    ).forEach { (language, talk) -> assertNull(talk.last(), last(language, *talk.toTypedArray()).skill) }

    /** A list of guests is nothing the network ever heard of. So it has no say in whether there is one more. */
    @Test
    fun oneMoreOfAKindNobodyKnowsIsOneMore() {
        val guest = entry("guest_add", "Gast eintragen", "gästeliste", "auf die gästeliste", writes = true)
        val index = AssistantIndex(
            skills = listOf(guest, entry("table_plan", "Sitzplan", "sitzplan", "tische")), stopWords = setOf("die", "der", "das", "auf", "und", "mir"), language = "de"
        )
        val turn = AssistantDialogue.interpret(AssistantContext().about(guest.skill, "Setz Familie Krug auf die Gästeliste"), "und Familie Brandt", index, today)
        assertEquals("guest_add", (turn.reading.result as? AssistantUnderstanding.Act)?.skill?.id)
        assertEquals("Setz Familie Brandt auf die Gästeliste", turn.request)
    }

    /** An app that was taught no sentences knows at least what nobody asks an app. */
    @Test
    fun aForeignQuestionIsForeignBehindAnAnswerToo() {
        val tasks = AssistantIndex(
            skills = listOf(entry("tasks", "Tasks", "tasks", "task", "to-do"), entry("task_add", "New task", "new task", "add task", writes = true)),
            stopWords = setOf("show", "my", "me", "the", "a", "and"), language = "en",
            outOfScopeExamples = listOf("who won the cup", "who won the race", "how high is the tower", "what is the capital of peru", "who wrote the book", "how old is the king")
        )
        assertNull(last(tasks, "show my tasks", "and who won the cup?").skill)
    }

    private fun entry(id: String, title: String, vararg keywords: String, writes: Boolean = false) = AssistantSkillEntry(
        skill = AssistantSkill(
            id = id, titleRes = 0, descriptionRes = 0, keywordsRes = 0, ability = AssistantAbility.RUN, icon = AssistantIcon.HELP, module = "all", confirms = writes
        ),
        title = title, description = "", keywords = keywords.toList()
    )

    /** The host sees nothing but the request. "Längst erledigt" alone would not tell it what. */
    @Test
    fun whatIsToldAsDoneKeepsItsName() = last("de", "Neue Aufgabe: Keller aufräumen", "ist längst erledigt").let {
        assertEquals(CorpusCatalog.TASK_DONE, it.skill)
        assertTrue(it.request, "Keller aufräumen" in it.request)
    }

    @Test
    fun anotherThingInPlaceOfTheLastOneStillIs() = last("de", "Setz Mehl auf die Einkaufsliste", "nein, Zucker").let {
        assertEquals(CorpusCatalog.SHOPPING_ADD, it.skill)
        assertTrue(it.request, "Zucker" in it.request && "Mehl" !in it.request)
    }

    /** One thing is to come off the list. That is no reason to empty it, and even less to put something on it. */
    @Test
    fun takingOneThingBackDoesNotEmptyTheList() {
        assertNull(last("de", "Setz Mehl auf die Einkaufsliste", "nimm es wieder runter").skill)
        assertNull(last("en", "Put flour on the shopping list", "take that off once more").skill)
        assertEquals("that is what it says", CorpusCatalog.SHOPPING_CLEAR, last("de", "Setz Mehl auf die Einkaufsliste", "lösch das wieder").skill)
    }

    /** "Es" is not what was shown last where the order makes no sense with it. */
    @Test
    fun anOrderThatIsClearByItselfKeepsItsOwnWords() = last("de", "Zeig mir die Termine", "mach es hell").let {
        assertEquals(CorpusCatalog.DARK_MODE, it.skill)
        assertEquals("mach es hell", it.request)
    }

    @Test
    fun theNewValueIsTheOneNamedLast() {
        assertEquals("Mittwoch um zehn", AssistantMentions.newest("Montag geht doch nicht, lieber Mittwoch um zehn", today))
        assertEquals("twenty minutes", AssistantMentions.newest("an hour is too long, twenty minutes will do", today))
        assertNull(AssistantMentions.newest("das passt mir gar nicht", today))
    }

    /** What is said no to is not the new value, on whichever side of the "no" it stands. */
    @Test
    fun aValueThatIsRefusedIsNotTheNewOne() {
        listOf(
            "lieber um zehn, nicht um neun" to "um zehn", "nicht um neun sondern um zehn" to "um zehn", "um zehn nicht um neun" to "um zehn",
            "um neun geht nicht um zehn schon" to "um zehn", "make it Monday, Friday doesn't work" to "Monday", "not at five but at six" to "at six",
            "raczej o dziesiątej, nie o dziewiątej" to "o dziesiątej", "radši v deset, ne v devět" to "v deset"
        ).forEach { (said, value) -> assertEquals(said, value, AssistantMentions.newest(said, today)) }
        assertNull(AssistantMentions.newest("um neun geht es nicht", today))
    }
}
