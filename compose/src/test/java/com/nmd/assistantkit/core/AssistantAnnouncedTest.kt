package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** What is on, where a sentence only says so and asks for nothing. */
class AssistantAnnouncedTest {

    /** A Wednesday. */
    private val today = LocalDate.of(2026, 3, 11)

    private fun check(vararg cases: Pair<String, String?>) {
        val wrong = cases.mapNotNull { (sentence, wanted) ->
            val got = AssistantContents.text(sentence, today = today)
            if (got == wanted) null else "\"$sentence\" -> $got, wanted $wanted"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun aThingBesideItsDayIsWhatItIsAbout() = check(
        "Elternabend Dienstag um sieben" to "Elternabend",
        "Kaffee mit Jonas, Mittwoch nächste Woche, 16 Uhr" to "Kaffee mit Jonas",
        "Morgen Mittag Pizza mit den Kollegen" to "Pizza mit den Kollegen",
        "Haircut on Thursday at quarter past four" to "Haircut",
        "Dinner at Rosa's, Friday 7pm" to "Dinner at Rosa's",
        "Obiad z teściami w niedzielę o czternastej" to "Obiad z teściami",
        "Oběd s tchyní v neděli ve dvě" to "Oběd s tchyní"
    )

    @Test
    fun thatSomethingIsOnIsNoPartOfIt() = check(
        "Am Samstag hab ich Handballtraining" to "Handballtraining",
        "Übermorgen kommt der Heizungsableser zwischen acht und zehn" to "Heizungsableser",
        "Um halb neun fängt morgen der Kurs an" to "Kurs",
        "Der Umzug ist am 30. April" to "Umzug",
        "Nächsten Donnerstag muss ich zum Orthopäden" to "Orthopäden",
        "Vom 3. bis zum 9. August sind wir in Dänemark" to "Dänemark",
        "On Saturday we've got the school fair" to "School fair",
        "The plumber is coming on Monday between nine and eleven" to "Plumber",
        "There's a parents meeting on the 24th at seven" to "Parents meeting",
        "I need to renew my passport by next Friday" to "Renew my passport",
        "W piątek mam rozmowę o pracę o jedenastej" to "Rozmowę o pracę",
        "Jutro przychodzi hydraulik między ósmą a dziesiątą" to "Hydraulik",
        "Zítra přijde instalatér mezi osmou a desátou" to "Instalatér",
        "V pondělí musím vrátit knihy do knihovny" to "Vrátit knihy do knihovny"
    )

    @Test
    fun whatSomebodyDoesIsWrittenDownAsATask() = check(
        "Ich hole morgen um drei die Kinder von der Schule ab" to "Kinder von der Schule abholen",
        "Freitagabend essen wir bei Tina" to "Bei Tina essen",
        "Ich treffe mich am Samstag mit Paul in der Stadt" to "Mit Paul in der Stadt treffen",
        "Am Sonntag gehen wir ins Museum" to "Museum",
        "Am 12. hat Mama Geburtstag" to "Mama hat Geburtstag",
        "We fly to Porto on the 5th of June" to "Fly to Porto"
    )

    @Test
    fun aLabelAndTheNameOfAListAreNotTheThing() = check(
        "Neue Reise: Lissabon, 3. bis 7. Mai" to "Lissabon",
        "New appointment: physio, Tuesday at 8.15" to "Physio",
        "Nowe spotkanie: Tomek, wtorek o trzynastej" to "Tomek",
        "Nová schůzka: Tomáš, úterý ve 13 hodin" to "Tomáš",
        "Packliste Sonnencreme und Badehose" to "Sonnencreme und Badehose",
        // Two letters in the wrong order.
        "Einkuafsliste Reis und Bohnen" to "Reis und Bohnen",
        "Shopping list: rice, beans, tortillas" to "Rice, beans, tortillas",
        // These are about the list.
        "Einkaufsliste leeren" to null,
        "Packliste anzeigen" to null
    )

    @Test
    fun howLongItTakesIsNoPartOfIt() = check(
        "Laundry, half an hour" to "Laundry",
        "Makaron, dziesięć minut" to "Makaron",
        "Reifenwechsel Freitag 8 Uhr 30, dauert eine Stunde" to "Reifenwechsel",
        "Band practice tonight at half eight for two hours" to "Band practice"
    )

    @Test
    fun aPartOfTheDayMayNameTheThing() = check(
        "Tomorrow evening quiz night at the pub" to "Quiz night at the pub",
        "The girls' evening is on Friday" to "Girls' evening",
        "Pay the gardener the day after tomorrow" to "Pay the gardener",
        "Book club on Tuesday at eight" to "Book club"
    )

    @Test
    fun aRequestMayFollowWithoutNamingAnything() = check(
        "Kannst du für Samstag um zwölf Grillen mit den Nachbarn eintragen" to "Grillen mit den Nachbarn",
        "Kino z Olą w piątek o dwudziestej, dodaj" to "Kino z Olą",
        "In half an hour, remind me to feed the cat" to "Feed the cat",
        "Half an hour from now, remind me to put the bread in" to "Put the bread in",
        "Trag Sport am Dienstag um acht ein" to "Sport"
    )

    @Test
    fun whatAsksOrSaysNothingYetIsNotTaken() = check(
        "Hab ich morgen Sport?" to null,
        "Hab ich morgen Sport" to null,
        "Was ist am Freitag" to null,
        "Is there anything on tomorrow" to null,
        "Termin am Montag um neun" to null,
        "Gib mir morgen eine Erinnerung" to null,
        "Zeig mir morgen" to null,
        "Weck mich morgen um sechs" to null,
        "Get me up at five on Sunday" to null,
        "Obudź mnie jutro o siódmej" to null,
        "Vielleicht am Freitag" to null,
        "Co mam jutro" to null,
        "Smaž zítřejší schůzku" to null
    )

    /** What is measured is the thing, wherever the length stands. */
    @Test
    fun howLongMayStandInFront() = check(
        "Mittwoch ab zehn hab ich eine Stunde Klavier" to "Klavier",
        "Der Kuchen braucht noch eine Viertelstunde" to "Kuchen",
        "Three quarters of an hour for the bread" to "Bread",
        "Ten minute stretch, starting now" to "Stretch",
        "Block out an hour for the car service on Friday from 9 am" to "Car service",
        "zítra 10.15 kadeřnice, cca 30 min" to "Kadeřnice"
    )

    @Test
    fun whatIsSaidBehindItSaysNothingMore() = check(
        "Oma Else hat am 3. Juni Geburtstag, den dürfen wir nicht vergessen." to "Oma Else hat Geburtstag",
        "Finn wird am 9. Oktober zwölf, speicher das bitte." to "Finn wird zwölf",
        "Wir fahren von Montag bis Mittwoch nach Wien, leg die Reise mal an." to "Nach Wien fahren",
        "Our anniversary is on 9 May, we mustn't forget it" to "Anniversary",
        "Am Sonntag muss i an den Kuchen für die Oma denken" to "Kuchen für die Oma"
    )

    @Test
    fun aListByWhatIsOnItIsNoPartOfIt() = check(
        "Dopisz do zakupów cebulę i ryż" to "Cebulę i ryż",
        "Přidej na nákup rýži a cibuli" to "Rýži a cibuli",
        "add mopping the kitchen to my jobs" to "Mopping the kitchen",
        "wrzuć mi na jutro do zadań umyć okna" to "Umyć okna",
        "Dodaj lek: Ibuprom, codziennie" to "Ibuprom, codziennie",
        "note to self shelf is 80 cm wide" to "Shelf is 80 cm wide",
        "przypomnij mi o praniu dla mamy o czwartej po południu" to "Praniu dla mamy"
    )

    /** The number is the time or belongs to the thing, and never both. */
    @Test
    fun aNumberIsTheTimeOrHowManyThereAre() = check(
        "morgen 8 Zahnarzt" to "Zahnarzt",
        "dentist tomorrow 8" to "Dentist",
        "Freitag 18 Essen bei Oma" to "Essen bei Oma",
        "Erinnere mich morgen an 3 Pakete" to "3 Pakete",
        "Remind me about 3 parcels tomorrow" to "3 parcels",
        "Przypomnij mi o 3 paczkach" to "3 paczkach"
    )
}
