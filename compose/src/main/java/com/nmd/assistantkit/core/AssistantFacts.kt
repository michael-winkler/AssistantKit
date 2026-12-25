package com.nmd.assistantkit.core

import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Period
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.time.zone.ZoneOffsetTransition

/**
 * What a telephone knows by itself: the time, the date, how long it is until a day, what seventeen
 * times twenty-three makes, how many kilometres five miles are - and how a coin falls.
 *
 * "Wie spät ist es" was not understood, and nothing makes an assistant look duller. Answered is only what
 * takes no network and no catalogue. An app that has the thing itself goes first: see [of].
 *
 * **How such a question is told.** All of its words have to be known here: "What time is my appointment"
 * has two too many, and is read like any other sentence. So nothing is taken away from the app.
 */
internal object AssistantFacts {

    sealed interface Fact {

        /**
         * The time - in [zone], where a [place] was named.
         *
         * @property where the place with the words before it, as they were said: "in der Schweiz", "we Francji".
         */
        data class Time(val zone: ZoneId? = null, val place: String? = null, val where: String? = null) : Fact

        /** What day [date] is. */
        data class Day(val date: LocalDate, val isToday: Boolean) : Fact

        /** How many days it is until [date], told in the [unit] that was asked for. */
        data class Until(val date: LocalDate, val days: Int, val unit: ChronoUnit = ChronoUnit.DAYS) : Fact

        /** How many days ago [date] was, told in the [unit] that was asked for. */
        data class Since(val date: LocalDate, val days: Int, val unit: ChronoUnit = ChronoUnit.DAYS) : Fact

        /** How far one day is from another. */
        data class Between(val from: LocalDate, val to: LocalDate, val unit: ChronoUnit = ChronoUnit.DAYS) : Fact

        /** The week of the year that begins on [monday]. */
        data class Week(val number: Int, val monday: LocalDate) : Fact

        /** How many of [unit] a [month] of [year] has, or the whole year. */
        data class HowLong(val year: Int, val month: Int?, val count: Int, val unit: ChronoUnit) : Fact

        /**
         * Whether [year] is a leap year.
         *
         * @property next the coming one.
         * @property isAskedFor whether the question was when that is.
         */
        data class LeapYear(val year: Int, val isOne: Boolean, val next: Int, val isAskedFor: Boolean) : Fact

        /** How old somebody is who was born on the day [born] or some time in [year] - today, or [then], in a year that was named. */
        data class Age(val born: LocalDate?, val year: Int, val then: Int?) : Fact {

            /** The age, and the one it may be already where only the year is known. */
            fun years(today: LocalDate): IntRange = when {
                then != null -> then - year..then - year
                born != null -> Period.between(born, today).years.let { it..it }
                else -> maxOf(today.year - year - 1, 0)..today.year - year
            }
        }

        /** What time it is in so many [minutes], or was so many ago - counted from [start], where one was named. */
        data class TimeIn(val minutes: Int, val start: LocalTime? = null) : Fact

        /**
         * How long it is until [time], of the [day] that was named or the next time the clock shows it.
         *
         * @property isEither whether twelve hours later will do: "bis vier", said at noon.
         */
        data class UntilTime(val day: LocalDate?, val time: LocalTime, val isEither: Boolean, val inMinutes: Boolean) : Fact {

            fun at(now: LocalDateTime): LocalDateTime {
                if (day != null) return day.atTime(time)
                val step = if (isEither) HALF_A_DAY else 2 * HALF_A_DAY
                return generateSequence(now.toLocalDate().atTime(time)) { it.plusHours(step) }.first { it >= now.truncatedTo(ChronoUnit.MINUTES) }
            }
        }

        /** How long it is from one time of the day to another, over midnight as well. */
        data class FromTo(val from: LocalTime, val to: LocalTime, val inMinutes: Boolean) : Fact {
            val minutes: Int get() = ChronoUnit.MINUTES.between(from, to).toInt().let { if (it > 0) it else it + MINUTES_OF_A_DAY }
        }

        /**
         * When the clocks change: [toSummer] or back, whichever comes first where that was not said.
         *
         * @property year the one that was named.
         * @property isOver whether the last time is meant.
         */
        data class ClockChange(val toSummer: Boolean?, val year: Int?, val isOver: Boolean) : Fact {

            /** `null` where the clocks are left alone. */
            fun of(now: ZonedDateTime): ZoneOffsetTransition? {
                val rules = now.zone.rules
                val from = if (year == null || year == now.year && !isOver) now.toInstant() else ZonedDateTime.of(year, 1, 1, 0, 0, 0, 0, now.zone).toInstant()
                val all = if (isOver && year == null) generateSequence(rules.previousTransition(from)) { rules.previousTransition(it.instant) }
                else generateSequence(rules.nextTransition(from)) { rules.nextTransition(it.instant) }
                return all.take(MOST_CHANGES).firstOrNull { toSummer == null || it.isGap == toSummer }
            }
        }

        /**
         * What [said] makes, as it is written: "17 × 23". Not [isExact] where the decimals go on.
         *
         * @property money the code of what is counted, "EUR"; `null` for a number and nothing more.
         * @property isPercent the result is one: 20 of 80 are 25 %.
         * @property share what the percentage alone comes to, where one is put on top or taken off.
         */
        data class Sum(
            val said: List<Any>, val result: BigDecimal, val isExact: Boolean,
            val money: String? = null, val isPercent: Boolean = false, val share: BigDecimal? = null
        ) : Fact

        /** So much of a [currency], within a [Sum]. */
        data class Money(val number: BigDecimal, val currency: String)

        /**
         * What [said] is in another measure: [result] of [unit] ([AssistantMeasures]), each called as it is
         * behind its number - "1 mila", "3 mile", "5 mil".
         */
        data class Measured(val said: List<Amount>, val result: BigDecimal, val unit: String, val isExact: Boolean) : Fact

        /** How many of what: "5 Meilen". */
        data class Amount(val number: BigDecimal, val unit: String)

        /** A coin is thrown ([AssistantChance]). */
        data object Coin : Fact

        /** So many dice are, with so many [sides] each. */
        data class Dice(val count: Int, val sides: Int) : Fact

        /** Any number of those between [from] and [to], and both of them. */
        data class AnyNumber(val from: Int, val to: Int) : Fact

        /** One of [all], whichever it is. */
        data class AnyOf(val all: List<String>) : Fact
    }

    /** What [query] asks a telephone for - or `null` where it asks for anything else, or [index] has it itself. */
    fun of(query: String, index: AssistantIndex, today: LocalDate): Fact? {
        val fact = of(query, index.language, today, index.mentioned::contains) ?: return null
        // Never by the name of its class: R8 renames that in the app somebody installs, and in no test.
        val own = when (fact) {
            is Fact.Time -> CLOCK
            is Fact.Day -> CALENDAR
            is Fact.Until, is Fact.Since, is Fact.Between -> COUNTDOWN
            is Fact.Week -> WEEKS
            is Fact.HowLong, is Fact.LeapYear, is Fact.ClockChange -> CALENDAR
            is Fact.TimeIn, is Fact.UntilTime, is Fact.FromTo -> CLOCK
            is Fact.Age -> AGES
            // "Split 90 pounds between four" may be the very thing the app is for.
            is Fact.Sum -> if (fact.said.first() is Fact.Money && '÷' in fact.said) CALCULATOR + SPLITTER else CALCULATOR
            is Fact.Measured -> CONVERTER
            is Fact.Coin, is Fact.Dice, is Fact.AnyNumber, is Fact.AnyOf -> CHANCE
        }
        // "Hours left today" are those of the shift where an app counts hours.
        if (fact is Fact.UntilTime && fact.day == null && fact.time == LocalTime.MIDNIGHT && index.subjects.any(HOURS::contains)) return null
        return fact.takeIf { index.skills.none { entry -> entry.keywords.any { it in own } } }
    }

    /** @param isOfTheApp whether a word is one the app has a use for: then the question is not one for the calendar. */
    fun of(query: String, language: String, today: LocalDate, isOfTheApp: (String) -> Boolean = { true }): Fact? {
        if (query.length > LONGEST) return null
        AssistantSums.of(query, language)?.let { return it }
        AssistantMeasures.of(query, language)?.let { return it }
        AssistantChance.of(query, language)?.let { return it }
        AssistantAlmanac.of(query, language, today, isOfTheApp)?.let { return it }
        val asking = ASKING[language] ?: return null
        val line = AssistantEngine.tokenize(query).joinToString(" ").replace(AT_THE_MOMENT, " ")
        // A day keeps every word of its name: "New Year's Eve", "Tag der Deutschen Einheit".
        val name = NAMED_DAY.find(line)
        val (year, rest) = year(name?.let { line.removeRange(it.range) } ?: line, today)
        val said = rest.split(' ').filterNot { it.isEmpty() || it in asking.beside }
        if (said.isEmpty()) return null
        fun asks(about: Asking.About) = about.any(said)

        if (name == null && year == null) {
            if (asks(asking.time)) return zoned(query, said, asking.time.words) ?: Fact.Time().takeIf { said.all(asking.time.words::contains) }
            if (asks(asking.week) && said.all(asking.week.words::contains)) return Fact.Week(today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
        }
        val isOver = said.any { it in asking.past }
        // What is left once the question is gone has to be the day.
        fun dayIn(words: Set<String>): LocalDate? = when {
            name != null -> if (said.all(words::contains)) inYear(year, isOver, today) { AssistantNamedDays.day(name.value, it) } else null
            else -> {
                val dates = AssistantPeriods.words(query, today)
                AssistantPeriods.writtenDays(AssistantDates.normalize(query), today).singleOrNull()
                    ?.takeIf { said.all { word -> word in words || word in dates || NTH.matches(word) } }
                    ?.let { day -> if (day.isYearless) inYear(year, isOver, today) { day.date.withYear(it) } else day.date }
            }
        }
        if (asks(asking.until)) dayIn(asking.until.words)?.takeIf { it >= today }?.let { return Fact.Until(it, ChronoUnit.DAYS.between(today, it).toInt()) }
        if (asks(asking.day)) {
            val day = dayIn(asking.day.words)
            if (day != null && (day != today || name != null)) return Fact.Day(day, isToday = day == today)
            if (year == null && said.all { it in asking.day.words || it in asking.today } && asking.isAboutToday(said)) return Fact.Day(today, isToday = true)
        }
        return null
    }

    /**
     * The one meant of a day that comes every year: that of the [year] somebody names, else the coming one - or the
     * last one, where it [isOver]: "An welchem Tag **war** Weihnachten?"
     */
    private fun inYear(year: Int?, isOver: Boolean, today: LocalDate, day: (Int) -> LocalDate?): LocalDate? {
        if (year != null) return day(year)
        val date = day(today.year) ?: return null
        return when {
            isOver && date > today -> day(today.year - 1)
            !isOver && date < today -> day(today.year + 1)
            else -> date
        }
    }

    /** The year [line] speaks of - "dieses Jahr", "next year", "2027" - and what else it says. */
    private fun year(line: String, today: LocalDate): Pair<Int?, String> {
        YEARS.forEach { (years, words) -> words.find(line)?.let { return today.year + years to line.removeRange(it.range) } }
        return YEAR.find(line)?.let { it.groupValues[1].toInt() to line.removeRange(it.range) } ?: (null to line)
    }

    /** "What time is it in New York": the clocks of the world are on the telephone. */
    private fun zoned(query: String, said: List<String>, words: Set<String>): Fact.Time? {
        val at = said.indexOfLast { it in IN }.takeIf { it >= 0 } ?: return null
        if (!said.take(at).all(words::contains)) return null
        val behind = said.drop(at + 1)
        val article = behind.firstOrNull()?.takeIf { it in ARTICLES }
        val place = behind.drop(if (article == null) 0 else 1).dropLastWhile { it in words }.joinToString(" ")
        val zone = ZONES[place] ?: return null
        // The name as it was said: "Nowym Jorku" is right behind its "w".
        val count = place.count { it == ' ' } + 1
        val written = query.trim().trimEnd('?', '.', '!').split(SPACES)
        val named = written.windowed(count).lastOrNull { AssistantEngine.tokenize(it.joinToString(" ")).joinToString(" ") == place } ?: listOf(place)
        val name = named.joinToString(" ") { word -> word.replaceFirstChar(Char::uppercase) }
        return Fact.Time(zone, name, listOfNotNull(said[at], article, name).joinToString(" "))
    }

    // --- The questions ---

    private val NTH = Regex("""\d+(?:st|nd|rd|th)?""")
    private val SPACES = Regex("""\s+""")
    private const val LONGEST = 120
    private const val HALF_A_DAY = 12L
    private const val MINUTES_OF_A_DAY = 24 * 60

    /** A year has two. */
    private const val MOST_CHANGES = 4

    private val NAMED_DAY by lazy { Regex("""\b(?:${AssistantNamedDays.PATTERN})\b""") }

    /** "At" and "in" speak of something else in any other place: "What time is it at?" */
    private val AT_THE_MOMENT = Regex("""\b(?:im (?:moment|augenblick)|zur zeit|at the moment|w tej chwili|v tuto chvili)\b""")

    /** Which year is meant, counted from this one. */
    private val YEARS = listOf(
        0 to Regex("""\b(?:in )?(?:diese[sm] jahr|heuer|this year|w tym roku|tego roku|letos)\b"""),
        1 to Regex("""\b(?:im |in )?(?:(?:naechste[sn]|kommende[sn]) jahr|next year|(?:w )?(?:przyszlym|nastepnym) roku|(?:v )?pristim roce|pristi rok)\b"""),
        -1 to Regex("""\b(?:im |in )?(?:(?:letzte[sn]|vorige[sn]) jahr|last year|(?:w )?(?:zeszlym|ubieglym) roku|loni|(?:v )?minulem roce)\b""")
    )
    private val YEAR = Regex("""\b(?:im jahre? |in |w (?=\d+ roku)|w roku |v roce )?((?:19|20|21)\d\d)(?: roku)?\b""")

    /**
     * What one language asks with.
     *
     * @property past the words that say it is over: the last Christmas, not the coming one.
     * @property bound the words that speak of a day named beside them: "**Wann** ist das?" does not ask what day it
     * is, nor does "What's **on** today?"
     * @property pointing those that mean something said before, unless one of [today] is there as well.
     */
    private class Asking(
        beside: String, val time: About, val day: About, val until: About, val week: About, past: String, bound: String, pointing: String, today: String
    ) {

        /** The words that change nothing: "Kannst du mir bitte sagen ...". */
        val beside: Set<String> = beside.split(' ').toSet()
        val past: Set<String> = past.split(' ').toSet()
        val today: Set<String> = today.split(' ').toSet()
        private val bound: Set<String> = bound.split(' ').toSet() + this.past
        private val pointing: Set<String> = pointing.split(' ').toSet()

        fun isAboutToday(said: List<String>): Boolean = said.none(bound::contains) && (said.none(pointing::contains) || said.any(today::contains))

        /**
         * One thing to ask for.
         *
         * @property keys the words that have to be there, of one of them all; [words] those that may.
         */
        class About(keys: String, words: String) {
            private val keys = keys.split(',').map { it.trim().split(' ') }
            val words: Set<String> = words.split(' ').toSet() + this.keys.flatten()
            fun any(said: List<String>): Boolean = keys.any { said.containsAll(it) }
        }
    }

    private val ASKING = mapOf(
        "de" to Asking(
            beside = "hey hallo ok okay also bitte mal denn eigentlich gerade jetzt momentan aktuell aktuelle genau genaue ueberhaupt nochmal kannst koenntest du mir uns sagen " +
                "sag sage nenn nenne verrat verrate zeig zeige weisst gib danke assistent",
            time = Asking.About("wie spaet,viel uhr,wieviel uhr,uhrzeit,die zeit,sagt uhr", "wie spaet viel wieviel uhr uhrzeit zeit die der welche ist es haben wir hat hast was ein wird"),
            day = Asking.About(
                "welches datum,welcher tag,welchen tag,welchem tag,datum heute,das datum,wochentag,wievielte,wievielten,was tag,wann",
                "welches welcher welchen welchem datum tag tage wochentag der den dem das die wievielte wievielten ist sind haben hat wir heute heutige heutigen fuer ein einen was es an am auf " +
                    "faellt fiel war waren im in woche und"
            ),
            until = Asking.About(
                "viele tage bis,wieviele tage bis,lange bis,viele tage noch,vielen tagen,wievielen tagen,wann ist noch",
                "wie viele wieviele viel wieviel lange tage tagen wochen sind ist es dauert noch bis zum zur zu in vielen wievielen dem den der das hin"
            ),
            week = Asking.About("kalenderwoche,kw,welche woche", "welche kalenderwoche kw woche haben ist wir es heute diese der die in sind nummer hat was fuer eine"),
            past = "war waren fiel", bound = "wann an am auf faellt dem im in", pointing = "das", today = "heute heutige heutigen datum"
        ),
        "en" to Asking(
            beside = "hey hello ok okay so please just actually exactly right currently current exact can could you tell me us say show give know do have got check thanks assistant again",
            time = Asking.About("what time,whats time,time is it,the time,time now,what hour,clock say", "what whats s time the is it now hour clock does say i"),
            day = Asking.About(
                "what day,which day,what date,whats date,the date,todays date,day week,weekday,whats today,what today,when",
                "what whats s which day date the of week weekday is it today todays on does did fall will be was a an this and when for now"
            ),
            until = Asking.About("days until,days till,days to,long until,long till,days before,many days,long to", "how many long much days weeks is it are there left until till til to before the of from now away in"),
            week = Asking.About("week number,calendar week,which week,what week", "what whats s which week number calendar is it the of year this are we now today"),
            past = "was did", bound = "when on does fall will be", pointing = "", today = "today todays date"
        ),
        "pl" to Asking(
            beside = "hej czesc ok prosze teraz wlasnie dokladnie aktualnie aktualna aktualny czy mozesz mi nam powiedz powiedziec podaj podac pokaz wiesz dziekuje asystencie",
            time = Asking.About("godzina,godzine,jaki czas", "ktora jaka jest godzina godzine mamy jaki czas to"),
            day = Asking.About(
                "jaki dzien,ktory dzien,jaka data,data dzisiaj,dzisiejsza data,dzisiejsza date,dzien tygodnia,ktorego dzisiaj,ktorego dzis,date,kiedy",
                "jaki ktory jaka ktorego jest mamy dzien data date dzisiejsza dzis dzisiaj tygodnia bedzie beda byl byla bylo byly to wypada wypadaja wypadl wypadla wypadlo wypadaly w kiedy sa"
            ),
            until = Asking.About("dni do,dlugo do,dni zostalo", "ile dni zostalo pozostalo jest jeszcze do za jak dlugo tygodni"),
            week = Asking.About("ktory tydzien,numer tygodnia,jaki tydzien", "ktory jaki numer tydzien tygodnia tygodnie mamy jest roku dzis dzisiaj to"),
            past = "byl byla bylo byly wypadl wypadla wypadlo wypadaly", bound = "kiedy w bedzie beda wypada wypadaja", pointing = "to",
            today = "dzis dzisiaj dzisiejsza data date"
        ),
        "cs" to Asking(
            beside = "hej ahoj ok prosim ted prave presne presny aktualni aktualne muzes mohl bys mi nam rekni rict povez ukaz vis diky asistente",
            time = Asking.About("kolik hodin,jaky cas,kolik hodiny,hodin je", "kolik je hodin hodina hodiny jaky cas to mame"),
            day = Asking.About(
                "kolikateho,jaky den,jake datum,co den,ktery den,den tydnu,den v tydnu,dnesni datum,kdy",
                "kolikateho co je jsou za den dnes dneska jaky jake ktery datum dnesni mame v tydnu bude budou byl byla bylo byly pripada pripadaji pripadl pripadla pripadlo vychazi vychazeji " +
                    "vysel vysla vyslo na kdy to"
            ),
            until = Asking.About("dni do,dlouho do,dnu do,zbyva do,dni zbyva", "kolik dni dnu zbyva zbyvaji jeste je do za jak dlouho tydnu"),
            week = Asking.About("kolikaty tyden,cislo tydne,jaky tyden,ktery tyden", "kolikaty jaky ktery cislo tyden tydne je mame v roce dnes ted"),
            past = "byl byla bylo byly pripadl pripadla pripadlo vysel vysla vyslo", bound = "kdy na bude budou pripada pripadaji vychazi vychazeji", pointing = "to",
            // "Co je to za den": that is how one asks for today.
            today = "dnes dneska dnesni datum za"
        )
    )

    /** What a catalogue calls it that answers this itself - see [of]. */
    private val CLOCK = setOf(
        "uhrzeit", "wie spaet", "wie spaet ist es", "what time is it", "current time", "clock", "godzina", "ktora godzina", "kolik je hodin", "hodiny"
    )
    private val CALENDAR = setOf(
        "datum", "welcher tag", "welcher tag ist heute", "date", "todays date", "what day is it", "data", "dzisiejsza data", "dnesni datum"
    )
    private val COUNTDOWN = setOf("tage bis", "days until", "dni do")
    private val HOURS = setOf("stunden", "ueberstunden", "hours", "overtime", "godziny", "godzin", "nadgodziny", "hodiny", "hodin")
    private val AGES = setOf("alter", "alter berechnen", "altersrechner", "wie alt", "age", "age calculator", "how old", "wiek", "oblicz wiek", "vek", "vypocet veku")
    private val WEEKS = setOf("kalenderwoche", "kw", "calendar week", "numer tygodnia", "cislo tydne")
    private val CALCULATOR = setOf("rechner", "taschenrechner", "rechnen", "calculator", "kalkulator", "kalkulacka")
    private val SPLITTER = setOf(
        "rechnung teilen", "kosten teilen", "kosten aufteilen", "aufteilen", "split", "split bill", "split a bill", "split the bill", "split costs", "podzial rachunku",
        "podziel rachunek", "podzielic rachunek", "rozdelit ucet", "rozuctovat", "deleni uctu"
    )
    private val CHANCE = setOf("wuerfel", "wuerfeln", "muenze", "muenzwurf", "zufallszahl", "coin", "dice", "random number", "kostka", "kosci", "moneta", "losowa liczba", "kostky", "mince", "nahodne cislo")
    private val CONVERTER = setOf("umrechner", "umrechnen", "einheiten umrechnen", "converter", "unit converter", "convert units", "przelicznik", "przelicznik jednostek", "prevodnik", "prevod jednotek")

    private val IN = setOf("in", "w", "we", "v", "ve", "auf", "na")

    /** "In **der** Schweiz", "in **the** Czech Republic". */
    private val ARTICLES = setOf("der", "die", "den", "dem", "the")

    /** The clock of a city: those the calendar of time zones is named after, and what they are called elsewhere. */
    private val ZONES: Map<String, ZoneId> by lazy {
        buildMap {
            ZoneId.getAvailableZoneIds().filter { it.count { char -> char == '/' } == 1 && it.substringBefore('/') in PARTS }.sorted().forEach { id ->
                put(AssistantEngine.normalize(id.substringAfter('/').replace('_', ' ')).trim(), ZoneId.of(id))
            }
            CITIES.forEach { (id, names) -> names.split(',').forEach { put(it, ZoneId.of(id)) } }
        }
    }
    private val PARTS = setOf("Africa", "America", "Asia", "Atlantic", "Australia", "Europe", "Pacific")
    private val CITIES = mapOf(
        "America/New_York" to "new york city,nowym jorku,new yorku,washington,waszyngtonie,washingtonu,boston,bostonu,bostonie,miami,atlanta,philadelphia",
        "America/Los_Angeles" to "san francisco,las vegas,seattle,san diego,kalifornien,california,kalifornii,kalifornii", "America/Chicago" to "houston,dallas,texas,chicagu",
        "America/Mexico_City" to "mexiko stadt,mexico city,mexiko", "America/Sao_Paulo" to "rio de janeiro,rio,sao paulo", "America/Toronto" to "ottawa,montreal",
        "Asia/Tokyo" to "tokio,tokiu,japan,japonii,japonsku", "Asia/Shanghai" to "peking,beijing,pekinie,pekingu,china,chinach,cine,schanghai,szanghaju",
        "Asia/Kolkata" to "neu delhi,new delhi,delhi,mumbai,indien,india,indiach,indii", "Asia/Singapore" to "singapur,singapurze,singapuru", "Asia/Hong_Kong" to "hongkong,hongkongu",
        "Asia/Bangkok" to "thailand,tajlandii,thajsku,bangkoku", "Asia/Dubai" to "dubaj,dubaju,dubaji,abu dhabi", "Asia/Seoul" to "seulu,soulu,suedkorea",
        "Australia/Sydney" to "canberra", "Africa/Cairo" to "kairo,kairze,kahire,aegypten,egypt,egipcie,egypte", "Africa/Johannesburg" to "kapstadt,cape town,suedafrika",
        "Europe/London" to "londyn,londynie,londyne,england,grossbritannien,anglii,edinburgh,manchester", "Europe/Paris" to "paryzu,parizi,frankreich,france,francji,francii,lyon,nizza",
        "Europe/Berlin" to "berlinie,berline,deutschland,germany,niemczech,nemecku,muenchen,hamburg,koeln,frankfurt,munich,cologne", "Europe/Madrid" to "madrycie,madridu,barcelona,barcelonie,spanien,spain,hiszpanii,spanelsku,mallorca",
        "Europe/Rome" to "rom,rzymie,rime,mailand,milan,italien,italy,wloszech,italii,venedig,venice", "Europe/Vienna" to "wien,wiedniu,vidni,oesterreich,austria,austrii,rakousku",
        "Europe/Warsaw" to "warschau,warszawie,varsave,polen,poland,polsce,polsku,krakau,krakow,krakowie", "Europe/Prague" to "prag,pradze,praze,tschechien,czech republic,czechach,cesku",
        "Europe/Zurich" to "zuerich,genf,geneva,bern,schweiz,switzerland,szwajcarii,svycarsku", "Europe/Athens" to "athen,atenach,griechenland,greece,grecji,recku",
        "Europe/Moscow" to "moskau,moskwie,moskve", "Europe/Istanbul" to "istambule,stambule,istanbulu,tuerkei,turkey,turcji,turecku,ankara", "Europe/Lisbon" to "lissabon,lizbonie,lisabonu,portugal,portugalii,portugalsku",
        "Europe/Copenhagen" to "kopenhagen,kopenhadze,kodani", "Europe/Brussels" to "bruessel,brukseli,bruselu", "Europe/Kiev" to "kiew,kyiv,kijowie,kyjeve", "Atlantic/Reykjavik" to "island,iceland,islandii,islandu",
        "Pacific/Auckland" to "neuseeland,new zealand,nowej zelandii,novem zelandu,wellington", "Pacific/Honolulu" to "hawaii,hawajach,havaji", "Europe/Amsterdam" to "amsterdamie,holland"
    )
}
