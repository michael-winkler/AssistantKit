package com.nmd.assistantkit.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * The days that have a name of their own: "Heiligabend", "Easter Monday", "Silvester", "Boże Narodzenie".
 *
 * "Remind me on Christmas Eve to call Grandma" says a day as plainly as "on the 24th". Half of them stand
 * fast in the calendar, the other half move with Easter, which is worked out (Meeus, for the Gregorian
 * calendar) - nothing is looked up. Always the coming one: at the end of December Easter is next year's.
 *
 * Expects the spelling of [AssistantPeriods.fold].
 */
internal object AssistantNamedDays {

    /** The coming day called [name], today included - or `null` where no day is called that. */
    fun day(name: String, today: LocalDate): LocalDate? =
        day(name, today.year)?.let { if (it < today) day(name, today.year + 1) else it }

    /** The day called [name] in [year]. */
    fun day(name: String, year: Int): LocalDate? = NAMES[name.trim().replace(SPACES, " ")]?.invoke(year)

    /** Every name, the longest first: "Christmas Eve" before "Christmas". */
    val PATTERN: String by lazy { pattern(NAMES.keys) }

    /**
     * The names that can only be the day, without an "on" before them. "Weihnachten bei Oma" says as much what is on
     * as when, and "Silvester" may be somebody.
     */
    val ALONE: String by lazy { pattern(NAMES.keys.filter { name -> DAYS.any { name.endsWith(it) } }) }
    private val DAYS = listOf("eve", " day", "tag", "abend", "freitag", "mittwoch", "advent", "neujahr", "vecer", "wigilia", "wigilie", " monday", " sunday", " friday")

    private fun pattern(names: Collection<String>) = names.sortedByDescending { it.length }.joinToString("|") { it.replace(" ", "\\.?\\s+") }

    /** The Sunday of Easter. */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val century = year / 100
        val rest = year % 100
        val h = (19 * a + century - century / 4 - (century - (century + 8) / 25 + 1) / 3 + 15) % 30
        val l = (32 + 2 * (century % 4) + 2 * (rest / 4) - h - rest % 4) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val day = h + l - 7 * m + 114
        return LocalDate.of(year, day / 31, day % 31 + 1)
    }

    /** "1. Advent" as well as "1 Advent". */
    private val SPACES = Regex("""\.?\s+""")

    private val NAMES: Map<String, (Int) -> LocalDate> by lazy {
        buildMap {
            fun names(names: String, day: (Int) -> LocalDate) = names.split(',').forEach { put(it.trim(), day) }
            fun fixed(month: Int, day: Int, names: String) = names(names) { LocalDate.of(it, month, day) }
            fun fromEaster(days: Long, names: String) = names(names) { easter(it).plusDays(days) }

            fixed(1, 1, "neujahr,neujahrstag,new year,new years,new years day,new year s day,nowy rok,novy rok")
            fixed(1, 6, "heilige drei koenige,dreikoenig,epiphany,trzech kroli,tri krale")
            fixed(2, 14, "valentinstag,valentines day,valentine s day,walentynki,walentynek,valentyna")
            fixed(10, 3, "tag der deutschen einheit")
            fixed(10, 31, "halloween,reformationstag")
            fixed(11, 1, "allerheiligen,all saints day,wszystkich swietych")
            fixed(11, 11, "sankt martin,martinstag,st martin")
            fixed(12, 6, "nikolaus,nikolaustag,mikolajki,mikolajkach,mikulase")
            fixed(12, 24, "heiligabend,heiligen abend,heiliger abend,heilig abend,christmas eve,wigilia,wigilie,wigilii,stedry den,stedry vecer,vanoce,vanocich,vanoc")
            fixed(12, 25, "weihnachten,erster weihnachtstag,ersten weihnachtstag,christmas,christmas day,xmas,boze narodzenie,bozego narodzenia")
            fixed(12, 26, "zweiter weihnachtstag,zweiten weihnachtstag,boxing day")
            fixed(12, 31, "silvester,new years eve,new year s eve,sylwester,sylwestra,silvestr,silvestra")
            fromEaster(-48, "rosenmontag")
            fromEaster(-46, "aschermittwoch,ash wednesday,sroda popielcowa,srode popielcowa")
            fromEaster(-3, "gruendonnerstag,maundy thursday")
            fromEaster(-2, "karfreitag,good friday,wielki piatek,velky patek")
            fromEaster(0, "ostern,ostersonntag,easter,easter sunday,wielkanoc,wielkanocy,velikonoce,velikonocich,velikonoc")
            fromEaster(1, "ostermontag,easter monday,poniedzialek wielkanocny,velikonocni pondeli")
            fromEaster(39, "himmelfahrt,christi himmelfahrt,vatertag,ascension day")
            fromEaster(49, "pfingsten,pfingstsonntag,pentecost,whitsun,zielone swiatki")
            fromEaster(50, "pfingstmontag,whit monday")
            // The second Sunday in May, but for Poland, where it is a day of the month.
            names("muttertag,den matek") { LocalDate.of(it, 5, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY)) }
            fixed(5, 26, "dzien matki")
            // The four Sundays before Christmas.
            listOf("erster,ersten,1", "zweiter,zweiten,2", "dritter,dritten,3", "vierter,vierten,4").forEachIndexed { at, which ->
                names(which.split(',').joinToString(",") { "$it advent" }) { year ->
                    LocalDate.of(year, 12, 25).with(TemporalAdjusters.previous(DayOfWeek.SUNDAY)).minusWeeks(3L - at)
                }
            }
        }
    }
}
