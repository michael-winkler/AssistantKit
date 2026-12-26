package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small network that knows how people put things, and what a skill of an app is to it. */
class AssistantKnowledgeTest {

    private fun kindOf(said: String, before: String? = null): String {
        val shares = AssistantKnowledge.of(said, before?.let(AssistantKnowledge.names::indexOf) ?: AssistantKnowledge.NOTHING)
        return AssistantKnowledge.names[shares.indices.maxBy { shares[it] }]
    }

    @Test
    fun theSharesSumToOne() {
        val shares = AssistantKnowledge.of("Wo steckt mein Päckchen?")
        assertEquals(AssistantKnowledge.labels, shares.size)
        assertEquals(1f, shares.sum(), 1e-4f)
        assertEquals("none", AssistantKnowledge.names[AssistantKnowledge.none])
    }

    @Test
    fun aPlainSentenceIsUnderstoodInEveryLanguage() = listOf(
        "Weck mich morgen um Viertel nach fünf" to "alarm.make", "Wake me at a quarter past five tomorrow" to "alarm.make", "Obudź mnie jutro kwadrans po piątej" to "alarm.make", "Vzbuď mě zítra ve čtvrt na šest" to "alarm.make",
        "Wo bleibt mein Paket?" to "parcel.look", "Where is my parcel?" to "parcel.look", "Gdzie utknęła moja paczka?" to "parcel.look", "Kde vězí můj balík?" to "parcel.look",
        "Erzähl mir ein Märchen" to "none", "Tell me a fairy tale" to "none", "Opowiedz mi bajkę" to "none", "Vyprávěj mi pohádku" to "none"
    ).forEach { (said, kind) -> assertEquals(said, kind, kindOf(said)) }

    /** All of them, the next one, one by its name: that is said of a birthday as it is of a note. */
    @Test
    fun whichLookAtAThingIsWantedIsKnownWhateverTheThingIs() = listOf(
        "Zeig mir meine ganzen Notizen" to "all", "Welche Feier kommt als Nächstes dran?" to "next", "Where did I put the note about the boiler?" to "one",
        "How many notes have I got by now?" to "number", "Pokaż mi ostatnie zrobione zdjęcie" to "last", "Co mám v pátek na programu?" to "day", "Was muss ich denn noch alles abarbeiten?" to "open"
    ).forEach { (said, look) ->
        val looks = AssistantKnowledge.meaningOf(said).looks
        assertEquals(1f, looks.sum(), 1e-4f)
        assertEquals(said, look, AssistantKnowledge.looks[looks.indices.maxBy { looks[it] }])
    }

    /** An app with a list of birthdays and one for the next has two skills for one kind of wish. */
    @Test
    fun whichOfTwoSkillsForAThingIsMeantGoesByTheLook() {
        val known = CorpusCatalog.index("de").intentModel.acquaintance
        listOf("Wem muss ich denn als Nächstes gratulieren?" to CorpusCatalog.BIRTHDAY_NEXT, "Ich will alle Geburtstage durchsehen" to CorpusCatalog.BIRTHDAYS)
            .forEach { (said, skill) -> assertEquals(said, skill, known.of(said).shares.maxBy { it.value }.key) }
    }

    /** Whoever wants nothing done may still have said something that is worth an answer. */
    @Test
    fun whatIsSaidToTheAssistantItselfIsKnownInEveryLanguage() = listOf(
        "Du bist mir eine große Hilfe gewesen, danke" to "thanks", "Many thanks for helping me" to "thanks", "Serdeczne dzięki za pomoc" to "thanks", "Moc ti děkuju za pomoc" to "thanks",
        "Du bist so ein nutzloser Blechhaufen" to "rude", "You useless heap of junk" to "rude", "Jesteś kompletnie bezużyteczny" to "rude", "Jsi úplně k ničemu" to "rude",
        "Das hast du super hinbekommen" to "praise", "You did that brilliantly" to "praise", "Świetnie ci to wyszło" to "praise", "To se ti fakt povedlo" to "praise"
    ).forEach { (said, saying) ->
        val meaning = AssistantKnowledge.meaningOf(said)
        assertEquals(1f, meaning.sayings.sum(), 1e-4f)
        assertEquals(said, "none", AssistantKnowledge.names[meaning.kinds.indices.maxBy { meaning.kinds[it] }])
        assertEquals(said, saying, AssistantKnowledge.sayings[meaning.sayings.indices.maxBy { meaning.sayings[it] }])
    }

    /** "Und Bananen" is something to buy after the milk, and nothing by itself. */
    @Test
    fun whatWasSaidBeforeCounts() {
        assertEquals("shopping.make", kindOf("und Bananen", before = "shopping.make"))
        assertEquals("timer.take", kindOf("doch nicht, mach ihn wieder aus", before = "timer.make"))
        assertEquals("alarm.take", kindOf("doch nicht, mach ihn wieder aus", before = "alarm.make"))
    }

    @Test
    fun theSameSentenceIsReadTheSameWayAgain() =
        assertArrayEquals(AssistantKnowledge.of("Was steht am Freitag an?"), AssistantKnowledge.of("Was steht am Freitag an?"), 0f)

    @Test
    fun nothingAndVeryMuchAreRead() {
        assertEquals(1f, AssistantKnowledge.of("").sum(), 1e-4f)
        assertEquals(1f, AssistantKnowledge.of("und dann noch ".repeat(80)).sum(), 1e-4f)
    }

    /** Nobody says so: it reads the app's own words and finds out. */
    @Test
    fun everySkillOfAnAppIsKnownForWhatItIs() = listOf("de", "en", "pl", "cs").forEach { language ->
        val known = CorpusCatalog.index(language).intentModel.acquaintance
        listOf(
            "Weck mich morgen um Viertel nach fünf" to CorpusCatalog.ALARM_CREATE, "Where is my parcel?" to CorpusCatalog.PARCEL_TRACK, "Vzbuď mě zítra ve čtvrt na šest" to CorpusCatalog.ALARM_CREATE
        ).forEach { (said, skill) ->
            val meant = known.of(said)
            assertEquals("$language: $said", skill, meant.shares.maxBy { it.value }.key)
            assertTrue("$language: $said", meant.none < 0.5f)
        }
        assertTrue(language, known.of("Tell me a fairy tale").none > 0.5f)
    }
}
