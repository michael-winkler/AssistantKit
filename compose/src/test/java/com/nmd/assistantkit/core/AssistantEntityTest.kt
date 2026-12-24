package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The values a sentence carries - read apart from what it asks for.
 *
 * **Why the day matters here and nowhere else.** Everything relative is counted from a date, and a
 * test that counted from the real one would pass on a Tuesday and fail on a Sunday. The 18th of
 * September 2026 is a Friday, which is the awkward case on purpose: a weekday said on a Friday is
 * the one most likely to land in the wrong week.
 */
class AssistantEntityTest {

    /** A Friday. */
    private val today = LocalDate.of(2026, 9, 18)

    // ------------------------------------------------------------------- days

    @Test
    fun `the relative days are counted from today`() {
        assertEquals(today, AssistantDates.day("heute", today))
        assertEquals(today.plusDays(1), AssistantDates.day("morgen", today))
        assertEquals(today.plusDays(2), AssistantDates.day("uebermorgen", today))
        assertEquals(today.minusDays(1), AssistantDates.day("gestern", today))
        assertEquals(today.minusDays(2), AssistantDates.day("vorgestern", today))
    }

    /** "Am Montag" is the coming Monday - today included, when today is one. */
    @Test
    fun `a weekday is the coming one`() {
        assertEquals(LocalDate.of(2026, 9, 21), AssistantDates.day("am Montag", today))
        assertEquals(today, AssistantDates.day("am Freitag", today))
    }

    /** "Naechsten Montag" is the Monday of the week after this one, not seven days on. */
    @Test
    fun `next and last weekday count by the week`() {
        assertEquals(LocalDate.of(2026, 9, 21), AssistantDates.day("naechsten Montag", today))
        assertEquals(LocalDate.of(2026, 9, 24), AssistantDates.day("kommenden Donnerstag", today))
        assertEquals(LocalDate.of(2026, 9, 14), AssistantDates.day("letzten Montag", today))
    }

    /** A word that merely begins with a weekday is not that weekday. */
    @Test
    fun `an assembly bonus is not a monday`() {
        assertNull(AssistantDates.day("Montagezuschlag", today))
    }

    @Test
    fun `a written date is read in both notations`() {
        assertEquals(LocalDate.of(2026, 9, 21), AssistantDates.day("21.09.2026", today))
        assertEquals(LocalDate.of(2026, 9, 21), AssistantDates.day("21.09.", today))
        assertEquals(LocalDate.of(2026, 9, 21), AssistantDates.day("2026-09-21", today))
    }

    /** "Vom 21. bis 23. September" names the month once, for both ends. */
    @Test
    fun `a month named once counts for both days`() {
        assertEquals(
            listOf(LocalDate.of(2026, 9, 21), LocalDate.of(2026, 9, 23)),
            AssistantDates.days("vom 21. bis 23. September", today)
        )
    }

    // ------------------------------------------------------------------- periods

    @Test
    fun `a stretch of days is read from both of its ends`() {
        val range = AssistantDates.range("Urlaub vom 12.10.2026 bis 16.10.2026", today)

        assertEquals(LocalDate.of(2026, 10, 12), range?.start)
        assertEquals(LocalDate.of(2026, 10, 16), range?.endInclusive)
    }

    @Test
    fun `from monday to thursday is a stretch of days`() {
        val range = AssistantDates.range("Urlaub von Montag bis Donnerstag", today)

        assertEquals(LocalDate.of(2026, 9, 21), range?.start)
        assertEquals(LocalDate.of(2026, 9, 24), range?.endInclusive)
    }

    /** A named week is trimmed to its working days - nobody requests leave for a Sunday. */
    @Test
    fun `a named week becomes its working days`() {
        val range = AssistantDates.range("Urlaub fuer naechste Woche", today)

        assertEquals(LocalDate.of(2026, 9, 21), range?.start)
        assertEquals(LocalDate.of(2026, 9, 25), range?.endInclusive)
    }

    /** One end named and the other left open stays a question, never a guess. */
    @Test
    fun `an open end is not filled in`() {
        assertNull(AssistantDates.range("Urlaub ab morgen", today))
    }

    /**
     * "In zwei Wochen" and "KW 42" - the two wordings that have to be computed.
     *
     * A week named as "in two weeks" is **one day**, not a stretch: turning it into seven would
     * book six days nobody asked for. A calendar week is the stretch, counted the ISO way like
     * everything else in this app.
     */
    @Test
    fun `a computed wording is read`() {
        assertEquals(today.plusWeeks(2), AssistantDates.day("in zwei Wochen", today))
        assertEquals(today.plusDays(3), AssistantDates.day("in 3 Tagen", today))
        assertEquals(today.plusMonths(1), AssistantDates.day("in einem Monat", today))

        val week = AssistantPeriods.read("Zeig mir KW 42", today)

        assertEquals(LocalDate.of(2026, 10, 12), week?.from)
        assertEquals(LocalDate.of(2026, 10, 18), week?.to)
    }

    /** Nonsense stays nonsense: a week number the calendar does not have is not a period. */
    @Test
    fun `an impossible week is no week`() {
        assertNull(AssistantPeriods.read("KW 99", today))
        assertNull(AssistantDates.day("in 500 Wochen", today))
    }

    // ------------------------------------------------------------------- which end is which

    /**
     * The preposition decides, not the order.
     *
     * "Von gestern auf morgen" and "auf morgen die Arbeitszeit von gestern" are the same
     * instruction. Read by the order of appearance the second one comes out backwards, and a
     * booking in the wrong week is noticed a month later by somebody else.
     */
    @Test
    fun `the preposition says which day is the start`() {
        val forwards = AssistantDates.roles(
            "Kopiere die Arbeitszeit von gestern auf morgen", today
        )
        val backwards = AssistantDates.roles(
            "Kopiere auf morgen die Arbeitszeit von gestern", today
        )

        assertEquals(today.minusDays(1), forwards.from)
        assertEquals(today.plusDays(1), forwards.to)
        assertEquals(forwards, backwards)
    }

    /** Without a preposition the order still decides - that is right whenever nobody said otherwise. */
    @Test
    fun `unmarked days keep their order`() {
        val roles = AssistantDates.roles("12.10.2026 16.10.2026", today)

        assertEquals(LocalDate.of(2026, 10, 12), roles.from)
        assertEquals(LocalDate.of(2026, 10, 16), roles.to)
        assertTrue(roles.isComplete)
    }

    /** One day named is one end; the other stays open. */
    @Test
    fun `a single day leaves the other end open`() {
        val roles = AssistantDates.roles("Kopiere meine Arbeitszeit auf morgen", today)

        assertEquals(today.plusDays(1), roles.to)
        assertNull(roles.from)
        assertTrue(!roles.isComplete)
    }

    // ------------------------------------------------------------------- times

    @Test
    fun `a time is read in every shape it is written`() {
        assertEquals("07:00", AssistantTimes.time("7"))
        assertEquals("07:30", AssistantTimes.time("7:30"))
        assertEquals("07:30", AssistantTimes.time("730"))
        assertEquals("16:00", AssistantTimes.time("16"))
        assertNull(AssistantTimes.time("25"))
        assertNull(AssistantTimes.time("kein"))
    }

    @Test
    fun `an explicit range says which time is the start`() {
        listOf(
            "von 7 bis 16 Uhr" to ("07:00" to "16:00"),
            "6 - 14:30" to ("06:00" to "14:30")
        ).forEach { (words, expected) ->
            assertEquals(words, expected, AssistantTimes.range(words))
        }
        assertNull(AssistantTimes.range("irgendwann"))
    }

    /** The middle of an ISO date is not a range. */
    @Test
    fun `a date is not a time range`() {
        assertNull(AssistantTimes.range("2026-09-12"))
    }

    // ------------------------------------------------------------------- numbers

    @Test
    fun `a number is read and a date is not one`() {
        val amounts = AssistantNumberExtractor.extract("Arbeitszeit auf 4711", today)
            .filterIsInstance<AssistantEntity.Amount>()
            .map { it.value }

        assertEquals(listOf(4711), amounts)

        val fromDate = AssistantNumberExtractor.extract("am 12.09.2026", today)

        assertTrue(fromDate.isEmpty())
    }

    // ------------------------------------------------------------------- everything at once

    /** One sentence, three kinds of value, each read by the reader it belongs to. */
    @Test
    fun `one sentence gives up every value it carries`() {
        val found = AssistantEntities.read("Arbeitszeit fuer morgen von 7 bis 16 auf 4711", today)

        assertTrue(found.any { it is AssistantEntity.Day && it.date == today.plusDays(1) })
        assertEquals(
            listOf("07:00", "16:00"),
            found.filterIsInstance<AssistantEntity.Time>().map { it.value }
        )
        assertTrue(found.filterIsInstance<AssistantEntity.Amount>().any { it.value == 4711 })
    }

    // ------------------------------------------------------------------- the way times are said

    @Test
    fun `a time is not taken from the date or the count beside it`() {
        listOf("am 12.09. um 9 Uhr", "am 21. September um 9", "in 3 Tagen um 9").forEach {
            assertEquals(it, listOf("09:00"), AssistantTimes.times(it))
        }
        assertEquals(emptyList<String>(), AssistantTimes.times("um 8 Stunden verlängern"))
        assertEquals(emptyList<String>(), AssistantTimes.times("o drugiej notatce"))
        assertEquals(null, AssistantTimes.time("im Dezember 2025"))
    }

    @Test
    fun `spoken times are read`() {
        mapOf(
            "um 19.30 Uhr" to "19:30", "9 Uhr 15" to "09:15", "um neun" to "09:00",
            "halb acht" to "07:30", "Viertel nach 7" to "07:15", "zehn vor acht" to "07:50",
            "tomorrow at 3 pm" to "15:00", "at half past six" to "06:30",
            "heute Abend um 8" to "20:00", "v 14 hodin" to "14:00", "o dziewiątej" to "09:00"
        ).forEach { (text, time) ->
            assertEquals(text, listOf(time), AssistantTimes.times(text))
            assertEquals(text, time, AssistantTimes.time(text))
        }
    }

    @Test
    fun `spans keep both their ends`() {
        assertEquals(listOf("08:30", "16:15"), AssistantTimes.times("von 8.30 bis 16.15 Uhr"))
        assertEquals(listOf("09:00", "17:00"), AssistantTimes.times("from 9am to 5pm"))
        assertEquals(listOf("09:00", "17:00"), AssistantTimes.times("9-17 Uhr"))
        assertEquals(listOf("07:00", "16:00"), AssistantTimes.times("7 und 16 Uhr"))
    }

    @Test
    fun `lengths in minutes and in words`() {
        mapOf(
            "30 Minuten" to 30, "eine halbe Stunde" to 30, "anderthalb Stunden" to 90,
            "2 Stunden 30 Minuten" to 150, "half an hour" to 30
        ).forEach { (text, minutes) -> assertEquals(text, minutes, AssistantDurations.target(text)) }
    }

    // ------------------------------------------------------------------- in words

    /** A recogniser writes numbers as it pleases, and a timer must not depend on it. */
    @Test
    fun `a length is read in words as in digits`() = listOf(
        "Timer auf fünfundzwanzig Minuten" to 25,
        "eineinhalb Stunden" to 90,
        "dreieinhalb Stunden" to 210,
        "eine Stunde und zehn Minuten" to 70,
        "eine Dreiviertelstunde" to 45,
        "forty minutes" to 40,
        "two and a half hours" to 150,
        "an hour and a quarter" to 75,
        "czterdzieści minut" to 40,
        "półtorej godziny" to 90,
        "čtyřicet minut" to 40,
        "hodinu a půl" to 90
    ).forEach { (said, minutes) -> assertEquals(said, minutes, AssistantDurations.target(said)) }

    @Test
    fun `a time is read the way it is spoken`() = listOf(
        "um fünf vor halb neun" to "08:25",
        "um viertel vor acht" to "07:45",
        "um drei viertel neun" to "08:45",
        "um neun Uhr zwanzig" to "09:20",
        "at twenty to nine" to "08:40",
        "at half past eight" to "08:30",
        "at nine twenty" to "09:20",
        "za dziesięć ósma" to "07:50",
        "o dziewiątej dwadzieścia" to "09:20",
        "ve čtvrt na devět" to "08:15"
    ).forEach { (said, time) -> assertEquals(said, listOf(time), AssistantTimes.times(said)) }

    @Test
    fun `a span may be said in words`() {
        assertEquals(listOf("08:00", "10:00"), AssistantTimes.times("von acht bis zehn"))
        assertEquals(listOf("14:00", "16:00"), AssistantTimes.times("zwischen vierzehn und sechzehn Uhr"))
    }

    /** What is said of the end of a span is said of its beginning. */
    @Test
    fun `an afternoon span is one from end to end`() {
        assertEquals(listOf("14:00", "16:00"), AssistantTimes.times("from two to four pm"))
        assertEquals(listOf("11:00", "13:00"), AssistantTimes.times("from 11 to 1 pm"))
        assertEquals(listOf("09:00", "11:00"), AssistantTimes.times("between nine and eleven am"))
    }

    /** From one to five nobody has an appointment at night, unless that is said or somebody gets up. */
    @Test
    fun `an hour said as a time is one of the day`() {
        listOf("morgen um drei", "tomorrow at three").forEach { assertEquals(it, listOf("15:00"), AssistantTimes.times(it)) }
        assertEquals(listOf("15:30"), AssistantTimes.times("am Freitag um halb vier"))
        listOf("morgens um drei", "nachts um drei", "weck mich um drei", "wake me at three", "um 03:00", "um 3:00").forEach {
            assertEquals(it, listOf("03:00"), AssistantTimes.times(it))
        }
        assertEquals(listOf("09:00"), AssistantTimes.times("um neun"))
        // Every evening is one of them as well, and a night has two ends.
        assertEquals(listOf("19:00"), AssistantTimes.times("jeden Abend um sieben"))
        assertEquals(listOf("22:00"), AssistantTimes.times("every night at ten"))
        assertEquals(listOf("03:00"), AssistantTimes.times("every night at three"))
    }

    @Test
    fun `a span lies in one day`() {
        assertEquals(listOf("09:00", "15:00"), AssistantTimes.times("von neun bis drei"))
        assertEquals(listOf("14:00", "16:00"), AssistantTimes.times("von zwei bis vier"))
        assertEquals(listOf("22:00", "06:00"), AssistantTimes.times("von 22 bis 6 Uhr"))
    }

    @Test
    fun `an hour of the evening may take two words`() {
        assertEquals(listOf("21:00"), AssistantTimes.times("o dwudziestej pierwszej"))
        assertEquals(listOf("22:00"), AssistantTimes.times("ve dvacet dva hodin"))
        assertEquals(listOf("10:00", "16:00"), AssistantTimes.times("o dziesiątej i o szesnastej"))
        assertEquals(listOf("09:00", "10:30"), AssistantTimes.times("od devíti do půl jedenácté."))
        assertEquals(listOf("08:00", "10:00"), AssistantTimes.times("mezi osmou a desátou"))
        assertEquals(listOf("19:30"), AssistantTimes.times("tonight half seven"))
        assertEquals(listOf("05:00"), AssistantTimes.times("get me up at five"))
        assertEquals(listOf("17:00", "19:00"), AssistantTimes.times("od pěti do sedmi večer"))
    }

    @Test
    fun `what is done in the evening is not done at seven in the morning`() {
        assertEquals(listOf("19:00"), AssistantTimes.times("Elternabend um sieben"))
        assertEquals(listOf("20:00"), AssistantTimes.times("dinner at eight"))
        assertEquals(listOf("07:00"), AssistantTimes.times("Zahnarzt um sieben"))
        assertEquals(listOf("07:30"), AssistantTimes.times("Kino 07:30"))
    }

    @Test
    fun `midday is twelve unless an hour is said`() {
        listOf("Samstag mittags", "morgen Mittag", "am Mittag", "at midday").forEach { assertEquals(it, listOf("12:00"), AssistantTimes.times(it)) }
        assertEquals(listOf("13:00"), AssistantTimes.times("mittags um eins"))
        listOf("Mittagessen mit Lena", "morgen Nachmittag").forEach { assertEquals(it, emptyList<String>(), AssistantTimes.times(it)) }
    }

    @Test
    fun `a span may be written with one half of the day`() {
        assertEquals(listOf("14:00", "14:45"), AssistantTimes.times("Staff meeting Monday 2 to 2.45 pm"))
        assertEquals(listOf("09:30", "11:00"), AssistantTimes.times("9:30-11 am"))
    }

    @Test
    fun `an hour from which on is a time and a number of people is none`() {
        assertEquals(listOf("10:00"), AssistantTimes.times("Mittwoch ab zehn hab ich Klavier"))
        assertEquals(listOf("11:00"), AssistantTimes.times("Ab elf bin ich beim Arzt"))
        assertEquals(emptyList<String>(), AssistantTimes.times("ab zehn Personen"))
        assertEquals(listOf("06:00"), AssistantTimes.times("budzik na szóstą"))
        assertEquals(listOf("06:00"), AssistantTimes.times("budík na šestou"))
        assertEquals(listOf("13:00"), AssistantTimes.times("v sobotu v jednu odpoledne"))
    }

    @Test
    fun `the night of a day begins in its evening`() {
        assertEquals(listOf("19:00"), AssistantTimes.times("Barbecue tomorrow night at seven"))
        assertEquals(listOf("20:00"), AssistantTimes.times("Friday night at eight"))
    }

    @Test
    fun `the days of a month are no hours`() {
        listOf("od 3 do 6 maja", "3 to 6 May", "3 bis 6 Mai", "od 3 do 6 května").forEach { assertEquals(it, emptyList<String>(), AssistantTimes.times(it)) }
    }

    @Test
    fun `an hour and so many minutes are a length where something is measured`() {
        assertEquals(75, AssistantDurations.target("minutnik godzina piętnaście"))
        assertEquals(80, AssistantDurations.target("časovač hodina dvacet"))
        assertEquals(45, AssistantDurations.target("Der Kuchen braucht noch eine Dreiviertelstunde"))
    }

    /** Whoever was to be reminded of three parcels was woken at three. */
    @Test
    fun `how many there are of something is no time`() {
        listOf(
            "Erinnere mich morgen an 3 Pakete", "Setz 6 Eier auf die Liste", "Remind me about 3 parcels tomorrow", "put 6 beers on the list", "kup 6 jajek", "Připomeň mi 3 balíky",
            "Przypomnij mi o 3 paczkach", "Kauf 12 Rosen", "2 Schrauben M6"
        ).forEach { assertEquals(it, emptyList<String>(), AssistantTimes.times(it)) }
    }

    @Test
    fun `a bare number is the time behind its day and in an answer`() {
        listOf("morgen 8 Zahnarzt", "dentist tomorrow 8", "jutro 8 fryzjer", "zítra 8 zubař", "8", "8 passt mir", "8 works for me", "8 bitte").forEach {
            assertEquals(it, listOf("08:00"), AssistantTimes.times(it))
        }
    }

    /** The minutes behind "Uhr" were left out wherever something went on behind them. */
    @Test
    fun `an hour keeps its minutes whatever goes on behind them`() = listOf(
        "um siebzehn Uhr dreißig kommt der Maler" to "17:30",
        "Freitag um neun Uhr zehn holt Ben das Auto ab" to "09:10",
        "um vierzehn Uhr zwanzig muss ich beim Notar sein" to "14:20",
        "um zehn Uhr fünf Kisten abholen" to "10:00",
        "osiemnasta trzydzieści basen" to "18:30"
    ).forEach { (said, time) -> assertEquals(said, listOf(time), AssistantTimes.times(said)) }

    @Test
    fun `how exact an hour is meant does not hide it`() = listOf(
        "um Punkt sieben" to "07:00", "morgen Punkt sieben wecken" to "07:00", "so gegen circa acht" to "08:00", "um spätestens zehn Unterlagen abgeben" to "10:00",
        "at about nine" to "09:00", "brunch around 11ish" to "11:00", "v přesně osm" to "08:00", "o około dwunastej" to "12:00",
        // A little before is not the hour itself.
        "kurz vor acht" to "07:55", "shortly after nine" to "09:05", "tuż przed dziewiątą" to "08:55", "krátce po osmé" to "08:05", "kurz vor halb neun" to "08:30"
    ).forEach { (said, time) -> assertEquals(said, listOf(time), AssistantTimes.times(said)) }

    @Test
    fun `a mark behind the hour does not take it away`() = listOf(
        "Morgen um acht: Auto zur Werkstatt" to "08:00", "Tomorrow at nine: call the plumber" to "09:00", "Jutro o ósmej: odebrać paczkę" to "08:00",
        "Sobota, dwudziesta: koncert Zosi" to "20:00", "Fryzjer we wtorek, piętnasta" to "15:00", "Zítra v osm: odvézt děti" to "08:00"
    ).forEach { (said, time) -> assertEquals(said, listOf(time), AssistantTimes.times(said)) }

    @Test
    fun `a time may be written in short or like a timetable`() {
        listOf(
            "Freitag um 19h grillen" to "19:00", "um 18h30 Abfahrt" to "18:30", "ve 21h hokej" to "21:00", "alarm 0715" to "07:15", "Wecker 0330" to "03:30",
            "the bus departs at 1430" to "14:30", "morgen 0730 Uhr Blutabnahme" to "07:30", "obudź mnie o 6.05" to "06:05"
        ).forEach { (said, time) -> assertEquals(said, listOf(time), AssistantTimes.times(said)) }
        listOf("Rechnung 0815 bezahlen", "pay invoice 0815", "verschieb es um 3h", "przesuń spotkanie o 2h", "podrożało o 1.50 zł").forEach {
            assertEquals(it, emptyList<String>(), AssistantTimes.times(it))
        }
    }

    /** "Bis acht" is a time and "nach zehn Runden" counts them. */
    @Test
    fun `an hour is one behind every word a time is said with`() {
        listOf(
            "Bis acht muss der Kuchen fertig sein" to "08:00", "nicht vor neun anrufen" to "09:00", "nach drei bin ich zu Hause" to "15:00", "finish the slides by five" to "17:00",
            "Freitag ab neun zwei Stunden Gartenarbeit" to "09:00", "bądź w domu do ósmej" to "08:00", "na jutro na dziewiątą wizyta u okulisty" to "09:00",
            "na piątek na siedemnastą zebranie działkowców" to "17:00", "o siódmej trening siatkówki" to "07:00", "budík na šest ráno" to "06:00", "schůzka v sedm hodin" to "07:00",
            "alarm for four in the morning" to "04:00", "Monday, twenty past nine" to "09:20", "Friday, twenty-five to eleven" to "10:35", "call Ravi 4pm 20 mins" to "16:00"
        ).forEach { (said, time) -> assertEquals(said, listOf(time), AssistantTimes.times(said)) }
        listOf(
            "nach zehn Runden Pause machen", "na osiemnastą rocznicę kupić obraz", "stůl na sedm lidí", "opowiedz o trzeciej książce", "take one in the morning and two at night",
            "Punkt drei der Liste streichen", "timer na pět hodin"
        ).forEach { assertEquals(it, emptyList<String>(), AssistantTimes.times(it)) }
        assertEquals(listOf("07:00", "08:00"), AssistantTimes.times("budziki na siódmą i na ósmą"))
        assertEquals(listOf("08:00", "10:00"), AssistantTimes.times("od 8 do 10 hodin úklid"))
    }

    @Test
    fun `who has to be out at five does not mean the afternoon`() {
        assertEquals(listOf("05:10"), AssistantTimes.times("Sonntag muss ich schon um zehn nach fünf raus"))
        assertEquals(listOf("05:00"), AssistantTimes.times("be up by five tomorrow"))
        assertEquals(listOf("16:00"), AssistantTimes.times("Bring um vier den Müll raus"))
        assertEquals(listOf("17:00"), AssistantTimes.times("catch up with Dana at five"))
    }

    /** "Dreistündige Sitzung": how long something lasts may be said as what it is like. */
    @Test
    fun `a length may be a quality of what is on`() {
        listOf(
            "Dreistündige Sitzung" to 180, "Zweieinhalbstündiger Flug" to 150, "Halbstündiger Anruf" to 30, "45-minütiger Kurs" to 45, "Zehnminütige Pause" to 10,
            "Two-hour workshop" to 120, "a 90-minute lesson" to 90, "an hour-long call" to 60, "half-hour walk" to 30,
            "Dwugodzinne zebranie" to 120, "Półgodzinna rozmowa" to 30, "Godzinny masaż" to 60, "Czterdziestopięciominutowa lekcja" to 45,
            "Tříhodinová schůze" to 180, "Čtvrthodinová pauza" to 15, "Pětačtyřicetiminutová hodina" to 45, "půldruhé hodiny" to 90
        ).forEach { (said, minutes) -> assertEquals(said, minutes, AssistantDurations.target(said)) }
        listOf("stündlich lüften", "objednat hodinového manžela", "every hour").forEach { assertNull(it, AssistantDurations.target(it)) }
    }
}
