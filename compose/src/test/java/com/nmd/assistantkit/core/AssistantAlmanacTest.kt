package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantFacts.Fact
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a calendar and a clock on the wall can be asked, in the words people ask it with. */
class AssistantAlmanacTest {

    /** A Wednesday. */
    private val today = LocalDate.of(2026, 3, 11)

    private fun fact(said: String, language: String, isOfTheApp: (String) -> Boolean = { true }): Fact? = AssistantFacts.of(said, language, today, isOfTheApp)

    /** Every sentence that is answered with something else than [expected], and with what. */
    private fun assertAnswers(vararg expected: Pair<Pair<String, String>, Fact>) =
        assertEquals("", expected.mapNotNull { (asked, fact) -> fact(asked.second, asked.first).takeIf { it != fact }.let { if (fact(asked.second, asked.first) == fact) null else "$asked: $it" } }.joinToString("\n"))

    private fun week(number: Int, monday: String) = Fact.Week(number, LocalDate.parse(monday))
    private fun day(date: String) = Fact.Day(LocalDate.parse(date), isToday = false)
    private fun since(date: String, days: Int, unit: ChronoUnit = ChronoUnit.DAYS) = Fact.Since(LocalDate.parse(date), days, unit)
    private fun until(date: String, days: Int, unit: ChronoUnit = ChronoUnit.DAYS) = Fact.Until(LocalDate.parse(date), days, unit)
    private fun between(from: String, to: String, unit: ChronoUnit = ChronoUnit.DAYS) = Fact.Between(LocalDate.parse(from), LocalDate.parse(to), unit)

    @Test
    fun theWeekOfADay() = assertAnswers(
        "de" to "In welcher Woche liegt eigentlich Himmelfahrt?" to week(20, "2026-05-11"),
        "de" to "Welche KW ist am 9. September?" to week(37, "2026-09-07"),
        "en" to "What week number is the 3rd of July?" to week(27, "2026-06-29"),
        "pl" to "W którym tygodniu wypada 20 czerwca?" to week(25, "2026-06-15"),
        "cs" to "Do kterého týdne padá 6. července?" to week(28, "2026-07-06")
    )

    @Test
    fun theDaysOfAWeek() = assertAnswers(
        "de" to "Wann fängt die 33. Woche an?" to week(33, "2026-08-10"),
        "de" to "Welches Datum hat der Freitag in KW 30?" to day("2026-07-24"),
        "en" to "When does week 41 begin?" to week(41, "2026-10-05"),
        "pl" to "Kiedy zaczyna się 30. tydzień?" to week(30, "2026-07-20"),
        "cs" to "Kdy začíná 45. týden?" to week(45, "2026-11-02")
    )

    /** The last one of a day that comes every year, and what is asked for is what is counted. */
    @Test
    fun howLongAgoADayWas() = assertAnswers(
        "de" to "Wie viele Tage ist Silvester jetzt her?" to since("2025-12-31", 70),
        "de" to "Wie viele Wochen ist der 1. Februar her?" to since("2026-02-01", 38, ChronoUnit.WEEKS),
        "en" to "How long has it been since the 1st of February?" to since("2026-02-01", 38),
        "pl" to "Ile dni minęło od 6 stycznia?" to since("2026-01-06", 64),
        "cs" to "Kolik dní uplynulo od 1. ledna?" to since("2026-01-01", 69)
    )

    @Test
    fun howLongItStillIs() = assertAnswers(
        "de" to "Wie viele Wochen sind es noch bis zum 1. Juli?" to until("2026-07-01", 112, ChronoUnit.WEEKS),
        "en" to "How many months are left until Halloween?" to until("2026-10-31", 234, ChronoUnit.MONTHS),
        "pl" to "Ile tygodni zostało do 1 września?" to until("2026-09-01", 174, ChronoUnit.WEEKS),
        "cs" to "Kolik týdnů ještě zbývá do 20. září?" to until("2026-09-20", 193, ChronoUnit.WEEKS)
    )

    @Test
    fun howFarOneDayIsFromAnother() = assertAnswers(
        "de" to "Wie viele Tage liegen zwischen dem 3. April und dem 1. Juni?" to between("2026-04-03", "2026-06-01"),
        // The new year begins in between.
        "de" to "Wie viele Wochen sind es vom 1. Dezember bis zum 1. März?" to between("2026-12-01", "2027-03-01", ChronoUnit.WEEKS),
        "en" to "How many days are there from 10 June to 2 September?" to between("2026-06-10", "2026-09-02"),
        "pl" to "Ile dni jest od 5 maja do 20 czerwca?" to between("2026-05-05", "2026-06-20"),
        "cs" to "Kolik dnů je od 2. června do 30. srpna?" to between("2026-06-02", "2026-08-30")
    )

    @Test
    fun theDayAfterSoManyOthers() = assertAnswers(
        "de" to "Welches Datum haben wir in sechs Wochen?" to day("2026-04-22"),
        "de" to "Welcher Tag war vor 40 Tagen?" to day("2026-01-30"),
        "en" to "What will the date be in 45 days?" to day("2026-04-25"),
        "pl" to "Jaka data będzie za 50 dni?" to day("2026-04-30"),
        "cs" to "Jaké datum bude za 80 dní?" to day("2026-05-30")
    )

    @Test
    fun howLongAMonthAndAYearAre() = assertAnswers(
        "de" to "Wie viele Tage hat der September?" to Fact.HowLong(2026, 9, 30, ChronoUnit.DAYS),
        "de" to "Wie viele Wochen hat das Jahr 2032?" to Fact.HowLong(2032, null, 53, ChronoUnit.WEEKS),
        "en" to "How many days does February have in 2032?" to Fact.HowLong(2032, 2, 29, ChronoUnit.DAYS),
        "pl" to "Ile dni ma listopad?" to Fact.HowLong(2026, 11, 30, ChronoUnit.DAYS),
        "pl" to "Ile tygodni ma 2026 rok?" to Fact.HowLong(2026, null, 53, ChronoUnit.WEEKS),
        "cs" to "Kolik dnů má duben?" to Fact.HowLong(2026, 4, 30, ChronoUnit.DAYS)
    )

    /** 1900 was none, and 1600 was one. */
    @Test
    fun whichYearsAreLeapYears() = assertAnswers(
        "de" to "Ist 2032 ein Schaltjahr?" to Fact.LeapYear(2032, true, 2028, false),
        "de" to "Welches Jahr ist das nächste Schaltjahr?" to Fact.LeapYear(2028, true, 2028, true),
        "en" to "Was 1900 a leap year?" to Fact.LeapYear(1900, false, 2028, false),
        "en" to "Was 1600 a leap year?" to Fact.LeapYear(1600, true, 2028, false),
        "pl" to "Czy rok 2030 jest przestępny?" to Fact.LeapYear(2030, false, 2028, false),
        "cs" to "Je 2036 přestupný rok?" to Fact.LeapYear(2036, true, 2028, false)
    )

    @Test
    fun theTimeAfterSoManyHours() = assertAnswers(
        "de" to "Wie viel Uhr ist es in drei Stunden?" to Fact.TimeIn(180),
        "de" to "Wie spät war es vor 45 Minuten?" to Fact.TimeIn(-45),
        "en" to "What time will it be in 95 minutes?" to Fact.TimeIn(95),
        "pl" to "Która będzie godzina za trzy kwadranse?" to Fact.TimeIn(45),
        "cs" to "Kolik bude hodin za tři čtvrtě hodiny?" to Fact.TimeIn(45)
    )

    /** Without what it is about, nobody could say when that is over. */
    @Test
    fun whenSomethingIsOverAndWhenToLeave() = assertAnswers(
        "de" to "Das Spiel beginnt um 18:30 und dauert 105 Minuten, wann ist es zu Ende?" to Fact.TimeIn(105, LocalTime.of(18, 30)),
        "en" to "The concert starts at 7:30 pm and lasts three hours, when does it end?" to Fact.TimeIn(180, LocalTime.of(19, 30)),
        "en" to "I have to be there at 9:15 and need 25 minutes, when should I leave?" to Fact.TimeIn(-25, LocalTime.of(9, 15)),
        "pl" to "Mecz zaczyna się o 18:30 i trwa 105 minut, kiedy się skończy?" to Fact.TimeIn(105, LocalTime.of(18, 30)),
        "cs" to "Zápas začíná v 18:30 a trvá 105 minut, kdy skončí?" to Fact.TimeIn(105, LocalTime.of(18, 30))
    )

    @Test
    fun howLongItIsUntilATimeOfTheDay() = assertAnswers(
        "de" to "Wie viele Stunden noch bis 22 Uhr?" to Fact.UntilTime(null, LocalTime.of(22, 0), isEither = false, inMinutes = false),
        "de" to "Wie lange ist es noch bis Mittag?" to Fact.UntilTime(null, LocalTime.NOON, isEither = false, inMinutes = false),
        "en" to "How many minutes until quarter past eleven?" to Fact.UntilTime(null, LocalTime.of(11, 15), isEither = true, inMinutes = true),
        "pl" to "Ile godzin zostało do 21:30?" to Fact.UntilTime(null, LocalTime.of(21, 30), isEither = false, inMinutes = false),
        "cs" to "Jak dlouho ještě do 21:30?" to Fact.UntilTime(null, LocalTime.of(21, 30), isEither = false, inMinutes = false)
    )

    /** "Bis vier" is the next time a clock on the wall shows it, and "bis 16 Uhr" that one. */
    @Test
    fun aTimeWithoutItsHalfOfTheDayIsTheNextOne() {
        fun at(isEither: Boolean, hour: Int) = Fact.UntilTime(null, LocalTime.of(hour, 0), isEither, inMinutes = false).at(LocalDateTime.of(2026, 3, 11, 10, 0))
        assertEquals(LocalDateTime.of(2026, 3, 11, 16, 0), at(isEither = true, hour = 4))
        assertEquals(LocalDateTime.of(2026, 3, 12, 4, 0), at(isEither = false, hour = 4))
        assertEquals(LocalDateTime.of(2026, 3, 11, 16, 0), at(isEither = false, hour = 16))
    }

    /** Over midnight as well, and from nine to five are eight hours. */
    @Test
    fun howLongItIsFromOneTimeToAnother() {
        fun minutes(said: String, language: String) = (fact(said, language) as? Fact.FromTo)?.minutes
        assertEquals(510, minutes("Wie viele Stunden sind es von halb acht bis 16 Uhr?", "de"))
        assertEquals(465, minutes("Wie lange ist es von 22:45 bis 6:30?", "de"))
        assertEquals(480, minutes("How many hours is it from nine to five?", "en"))
        assertEquals(480, minutes("Ile godzin jest od szóstej do czternastej?", "pl"))
        assertEquals(480, minutes("Kolik hodin je od šesti do čtrnácti?", "cs"))
    }

    /** Whoever says only the year may have had a birthday already, or not. */
    @Test
    fun howOldSomebodyIs() {
        fun years(said: String, language: String) = (fact(said, language) as? Fact.Age)?.years(today)
        assertEquals(37..37, years("I was born on 2 June 1988, how old does that make me?", "en"))
        assertEquals(54..55, years("Wie alt ist jemand, der 1971 geboren wurde?", "de"))
        assertEquals(46..46, years("Ile lat ma ktoś, kto urodził się 12 grudnia 1979?", "pl"))
        assertEquals(24..25, years("Jak je starý člověk, který se narodil v roce 2001?", "cs"))
        assertEquals(60..60, years("Wie alt werde ich 2050, wenn ich 1990 geboren bin?", "de"))
    }

    @Test
    fun whenTheClocksChange() {
        fun change(said: String, language: String, zone: String = "Europe/Berlin") =
            (fact(said, language) as? Fact.ClockChange)?.of(today.atTime(10, 0).atZone(ZoneId.of(zone)))?.dateTimeBefore?.toLocalDate()
        val (spring, autumn) = LocalDate.of(2026, 3, 29) to LocalDate.of(2026, 10, 25)
        assertEquals(spring, change("Wann wird wieder auf Sommerzeit umgestellt?", "de"))
        assertEquals(autumn, change("Wann ist die Sommerzeit vorbei?", "de"))
        assertEquals(autumn, change("When are the clocks put back?", "en"))
        assertEquals(spring, change("Kiedy przestawiamy zegarki na czas letni?", "pl"))
        assertEquals(autumn, change("Kdy se přechází na zimní čas?", "cs"))
        // The last one was three days ago there, and nobody touches a clock in Tokyo.
        assertEquals(LocalDate.of(2026, 11, 1), change("When do we change the clocks?", "en", "America/New_York"))
        assertNull(change("When do we change the clocks?", "en", "Asia/Tokyo"))
    }

    /** Months are said once, and a day after another is behind it: "from the 28th to the 3rd". */
    @Test
    fun whatIsToldBeforeIsAskedAbout() = assertAnswers(
        "de" to "Am 12. September heiraten wir, wie viele Wochen sind das noch?" to until("2026-09-12", 185, ChronoUnit.WEEKS),
        "en" to "We moved in on the 4th of January, how many days ago was that?" to since("2026-01-04", 66),
        "pl" to "Kurs trwa od 2 marca do 30 kwietnia, ile to dni?" to between("2026-03-02", "2026-04-30"),
        "cs" to "Dovolená začíná 4. července, kolik je to ještě týdnů?" to until("2026-07-04", 115, ChronoUnit.WEEKS)
    )

    /** What the calendar knows nothing about is left to the app - and so is what sounds like it. */
    @Test
    fun theAppIsLeftWhatIsIts() {
        val left = listOf(
            "de" to "Wie lange ist mein Zahnarzttermin am Freitag?", "de" to "Wie viele Stunden habe ich von Montag bis Freitag gearbeitet?",
            "de" to "Erinnere mich in fünf Wochen ans Impfen", "de" to "In welcher Woche fahren wir nach Wien?", "de" to "Wie alt ist Oma?",
            "de" to "Buche den Raum von 8 bis 10", "de" to "Wann ist die nächste Prüfung?", "de" to "Stell den Wecker auf 7 Uhr",
            "de" to "Wer hat am 29. Februar Geburtstag?", "pl" to "Kto ma urodziny 29 lutego?", "de" to "Wie viel habe ich seit Januar ausgegeben?", "de" to "Wie viele Kilometer bin ich im März gelaufen?",
            "en" to "How long is my dentist appointment on Friday?", "en" to "Remind me in three weeks to call the bank", "en" to "How old is Grandma?",
            "en" to "Set a timer for 75 minutes", "en" to "How much did I spend between the 1st and the 15th?", "en" to "When is my next exam?",
            "en" to "The doctor prescribed it for ten days, add it",
            "pl" to "Ile godzin spędziłem w pracy od wtorku do czwartku?", "pl" to "Przypomnij mi za trzy tygodnie o podatkach", "pl" to "Ile wydałem w marcu?",
            "cs" to "Kolik hodin jsem byl v práci od úterý do čtvrtka?", "cs" to "Připomeň mi za tři týdny daně", "cs" to "Kdy píšu další test?"
        )
        assertEquals(emptyMap<Pair<String, String>, Fact>(), left.associateWith { (language, said) -> fact(said, language) }.filterValues { it != null })
    }

    /** One word more is no harm, as long as the app does nothing with it. */
    @Test
    fun aWordTheAppHasNoUseForMayBeInIt() {
        val asked = "Wie viele Stunden Schlaf sind das von 23 bis 7 Uhr?"
        assertEquals(480, (fact(asked, "de") { false } as? Fact.FromTo)?.minutes)
        assertNull(fact(asked, "de") { it == "schlaf" })
        assertNull(fact("Wie viele Stunden Arbeit und Schlaf sind das von 23 bis 7 Uhr?", "de") { false })
    }

    /** Each is known by the name people call it by, in the sentence they say it in. */
    @Test
    fun theDaysThatHaveANameAreKnownInEveryForm() {
        fun date(said: String, language: String) = (fact(said, language) as? Fact.Until)?.date
        assertEquals(LocalDate.of(2026, 11, 1), date("Ile dni zostało do Wszystkich Świętych?", "pl"))
        assertEquals(LocalDate.of(2026, 12, 25), date("Ile dni do Bożego Narodzenia?", "pl"))
        assertEquals(LocalDate.of(2026, 10, 28), date("Kolik dní zbývá do 28. října?", "cs"))
        assertEquals(LocalDate.of(2026, 9, 7), date("How many days until Labor Day?", "en"))
        assertEquals(LocalDate.of(2026, 6, 19), date("How many days until Juneteenth?", "en"))
    }
}
