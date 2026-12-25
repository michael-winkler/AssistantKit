package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** What is said to the assistant as to a person beside what is wanted, and what of it belongs to what is wanted. */
class AssistantMannersTest {

    private val today = LocalDate.of(2026, 3, 11)

    private fun without(sentence: String, language: String = "de") = AssistantManners.without(sentence, language, today)

    @Test
    fun anInsultIsNoPartOfTheRequest() = listOf(
        "Du Blödmann, erinnere mich um neun an die Mülltonne" to "erinnere mich um neun an die Mülltonne",
        "Du nutzlose Kiste stell den Wecker auf fünf" to "stell den Wecker auf fünf",
        "Stell den Timer auf acht Minuten, du Trottel" to "Stell den Timer auf acht Minuten",
        "Stellst du mir den Wecker auf fünf, du Schlafmütze?" to "Stellst du mir den Wecker auf fünf?"
    ).forEach { (said, left) -> assertEquals(left, without(said)) }

    @Test
    fun thanksAndPraiseAreNoPartOfItEither() = listOf(
        "Setz Zucker auf die Liste danke dir" to "Setz Zucker auf die Liste",
        "Danke, und jetzt noch Mehl" to "noch Mehl",
        "Super gemacht, zeig mir die Fotos" to "zeig mir die Fotos",
        "Setz Zucker und Mehl auf die Liste, vielen Dank" to "Setz Zucker und Mehl auf die Liste"
    ).forEach { (said, left) -> assertEquals(left, without(said)) }

    @Test
    fun whatIsOnlySwornIsGoneWhereverItStands() = listOf(
        "Wo zum Kuckuck sind meine Notizen" to "Wo sind meine Notizen",
        "Erinnere mich am Freitag an den blöden Elternabend" to "Erinnere mich am Freitag an den Elternabend",
        "Erinnere mich endlich an die Miete" to "Erinnere mich an die Miete"
    ).forEach { (said, left) -> assertEquals(left, without(said)) }

    /** It is for somebody else, it is what is to be written down, or it is all there is. */
    @Test
    fun whatIsMeantForSomebodyElseOrWrittenDownStays() = listOf(
        "Schreib Lena, du bist ein Schatz", "Schreib meinem Bruder, danke fürs Abholen", "Notiz: danke an alle Helfer", "Erinnere mich daran, Oma danke zu sagen", "Kauf ihr ein Merci",
        "Danke", "Du Trottel", "Danke, bis morgen", "Notiz Fahrrad kaputt, so ein Mist", "Setz Mist auf die Einkaufsliste", "Endlich Ferien am Freitag eintragen", "Mathe 7. Klasse üben"
    ).forEach { assertEquals(it, without(it)) }

    @Test
    fun nothingAndOnlySignsStayWhatTheyAre() = listOf("", " ", "!!!", ",", "🙂", "?").forEach { assertEquals(it, without(it)) }

    /** What the app is asked for is the same with all of it, and so is what it writes down. */
    @Test
    fun theRequestIsTheSameWithAndWithoutIt() {
        val index = CorpusCatalog.index("de")
        listOf(
            "Du Blödmann, erinnere mich um neun an die Mülltonne" to CorpusCatalog.REMINDER_CREATE, "Setz Zucker auf die Liste danke dir" to CorpusCatalog.SHOPPING_ADD,
            "Du nutzlose Kiste stell den Wecker auf fünf" to CorpusCatalog.ALARM_CREATE
        ).forEach { (said, skill) ->
            val turn = AssistantDialogue.interpret(AssistantContext(), said, index, today)
            assertEquals(said, skill, (turn.reading.result as? AssistantUnderstanding.Act)?.skill?.id)
            assertEquals(said, without(said), turn.request)
        }
    }
}
