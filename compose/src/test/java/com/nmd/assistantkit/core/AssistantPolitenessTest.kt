package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** What is put around an order to be polite is no part of it. */
class AssistantPolitenessTest {

    private fun without(language: String, said: String) = AssistantPoliteness.without(said, language)

    @Test
    fun theOrderIsWhatStandsBehindTheFrame() = listOf(
        Triple("de", "Wärst du so lieb und erinnerst mich um drei an die Wäsche", "erinner mich um drei an die Wäsche"),
        Triple("de", "Hey, waerst du bitte so gut und oeffnest die Karte?", "oeffne die Karte?"),
        Triple("de", "Sei bitte so freundlich und lies mir das vor", "lies mir das vor"),
        Triple("de", "Tu mir den Gefallen und stell den Wecker auf sechs", "stell den Wecker auf sechs"),
        Triple("de", "Könntest du mir einen Gefallen tun? Such die Kellernotiz", "Such die Kellernotiz"),
        Triple("de", "Wären Sie so nett und würden mich um elf wecken", "würden mich um elf wecken"),
        Triple("en", "Would you be so kind as to read it out", "read it out"),
        Triple("en", "Be a dear and set the alarm for six", "set the alarm for six"),
        Triple("en", "Do me a favour: find the cellar note", "find the cellar note"),
        Triple("pl", "Bądź tak dobra i pokaż mapę", "pokaż mapę"),
        Triple("pl", "Zrób mi przysługę i znajdź notatkę o piwnicy", "znajdź notatkę o piwnicy"),
        Triple("cs", "Buď tak laskavá a ukaž mapu", "ukaž mapu"),
        Triple("cs", "Udělej mi laskavost a najdi poznámku o sklepě", "najdi poznámku o sklepě")
    ).forEach { (language, said, order) -> assertEquals(said, order, without(language, said)) }

    /** "Du schreibst" and "schreib!" are not always the same word without its ending. */
    @Test
    fun aGermanVerbGetsTheFormOfAnOrder() = listOf(
        "liest das vor" to "lies das vor", "trägst das ein" to "trag das ein", "setzt Tee auf die Liste" to "setz Tee auf die Liste", "würdest das notieren" to "würdest das notieren"
    ).forEach { (said, order) -> assertEquals(said, order, without("de", "Wärst du so nett und $said")) }

    /** "Du rufst an" is said behind an "und" alone. A name with that ending keeps it. */
    @Test
    fun aNameIsNoVerb() = listOf(
        "Tu mir einen Gefallen: August anrufen" to "August anrufen", "Tust du mir einen Gefallen? Kunst nachschlagen" to "Kunst nachschlagen", "Sei so lieb und Horst anrufen" to "Horst anrufen"
    ).forEach { (said, order) -> assertEquals(said, order, without("de", said)) }

    /** Whoever pastes a page full of blanks waits no longer than anybody else. */
    @Test(timeout = 10_000)
    fun aRunOfBlanksIsReadAtOnce() = listOf("de", "en", "pl", "cs").forEach { language ->
        val said = "a" + " ".repeat(20_000) + "b"
        assertEquals(said, without(language, said))
    }

    @Test
    fun whatStandsBehindTheOrderIsLeftOutAsWell() = listOf(
        Triple("de", "Notiere bitte den Zählerstand, wenn du so lieb wärst.", "Notiere bitte den Zählerstand"),
        Triple("de", "Öffne die Karte, wenn es dir nichts ausmacht", "Öffne die Karte"),
        Triple("en", "Note the meter reading, if you'd be so kind.", "Note the meter reading"),
        Triple("en", "open the map if you don't mind", "open the map"),
        Triple("pl", "Pokaż mapę, jeśli to nie problem", "Pokaż mapę"),
        Triple("cs", "Ukaž mapu, když budeš tak hodný", "Ukaž mapu")
    ).forEach { (language, said, order) -> assertEquals(said, order, without(language, said)) }

    /** What somebody else is to be asked so nicely is theirs. */
    @Test
    fun whatIsSaidToSomebodyElseStays() = listOf(
        "de" to "Schreib Lena, bring bitte Eis mit, wenn du so lieb wärst", "en" to "Text Lena to bring ice, if you don't mind",
        "de" to "Schreib Lena: Wärst du so nett und bringst Eis mit"
    ).forEach { (language, said) -> assertEquals(said, without(language, said)) }

    @Test
    fun whereNothingIsPutAroundItItStaysAsItIs() = listOf(
        "de" to "Kannst du den Wecker auf sechs stellen", "de" to "Lena war so nett und hat mir geholfen", "de" to "Tust du mir einen Gefallen?", "de" to "", "en" to "Could you open the map",
        "en" to "Lena did me a favour", "pl" to "Byłbyś tak miły i zapisał to", "cs" to "Ukaž mapu", "fr" to "Sois gentil et ouvre la carte"
    ).forEach { (language, said) -> assertEquals(said, without(language, said)) }

    /** The whole way: it is understood, and the host sees the order without the frame. */
    @Test
    fun aPoliteRequestIsTakenLikeAnyOther() = listOf(
        Triple("de", "Wärst du so gut und stellst einen Timer auf sieben Minuten", CorpusCatalog.TIMER_START), Triple("en", "Be a dear and start a timer for seven minutes", CorpusCatalog.TIMER_START),
        Triple("pl", "Bądź tak miły i ustaw minutnik na siedem minut", CorpusCatalog.TIMER_START), Triple("cs", "Buď tak hodný a nastav minutku na sedm minut", CorpusCatalog.TIMER_START)
    ).forEach { (language, said, skill) ->
        val turn = AssistantDialogue.interpret(AssistantContext(), said, CorpusCatalog.index(language), LocalDate.of(2026, 3, 11))
        assertEquals(said, skill, (turn.reading.result as? AssistantUnderstanding.Act)?.skill?.id)
        assertEquals(said, without(language, said), turn.request)
    }
}
