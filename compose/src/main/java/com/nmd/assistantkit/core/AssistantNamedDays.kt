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
    fun day(name: String, year: Int): LocalDate? = NAMES[name.trim().replace(SPACES, " ").replace(LONG_CHRISTMAS_DAY, CHRISTMAS_DAY)]?.invoke(year)

    /** Whether a word of [text] begins one of the names. Asked first: there are many names and few sentences with one. */
    fun mayStandIn(text: String): Boolean = WORD.findAll(text).any { it.value in FIRST_WORDS }
    private val FIRST_WORDS: Set<String> by lazy { NAMES.keys.mapNotNull { WORD.find(it)?.value }.toSet() }
    private val WORD = Regex("""[a-z\d]+""")

    /** Every name, the longest first: "Christmas Eve" before "Christmas". */
    val PATTERN: String by lazy { pattern(NAMES.keys) }

    /**
     * The names that can only be the day, without an "on" before them. "Weihnachten bei Oma" says as much what is on
     * as when, and "Silvester" may be somebody.
     */
    val ALONE: String by lazy { pattern(NAMES.keys.filter { name -> DAYS.any { name.endsWith(it) } || isAboutWeekday(name) }) }
    private val DAYS = listOf(
        "eve", " day", " night", "tag", "nacht", "abend", "mittwoch", "advent", "neujahr", "vecer", "wigilia", "wigilie", "thanksgiving", "fronleichnam", "allerseelen",
        "boze cialo", "dzien kobiet", "dzien ojca", "dzien dziecka", "dzien matki", "den matek", "den otcu", "den deti", "den zen"
    )

    /** "Velký pátek", "Black Friday": left out, the weekday in it was taken for the coming one. */
    private fun isAboutWeekday(name: String): Boolean = name.split(' ').any { AssistantPeriods.weekday(it) != null }

    private fun pattern(names: Collection<String>) =
        names.sortedByDescending { it.length }.joinToString("|") { it.replace(" ", "\\.?\\s+").replace(CHRISTMAS_DAY, "weihnachts[a-z]*tag") }

    /** The day behind Christmas Eve has a longer name as well. */
    private const val CHRISTMAS_DAY = "weihnachtstag"
    private val LONG_CHRISTMAS_DAY = Regex("weihnachts[a-z]+tag")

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

    /** The [which] Sunday of Advent, the fourth being the last before Christmas. */
    private fun advent(which: Int, year: Int): LocalDate = LocalDate.of(year, 12, 25).with(TemporalAdjusters.previous(DayOfWeek.SUNDAY)).minusWeeks(4L - which)

    /** "1. Advent" as well as "1 Advent". */
    private val SPACES = Regex("""\.?\s+""")

    private val NAMES: Map<String, (Int) -> LocalDate> by lazy {
        buildMap {
            fun names(names: String, day: (Int) -> LocalDate) = names.split(',').forEach { put(it.trim(), day) }
            fun fixed(month: Int, day: Int, names: String) = names(names) { LocalDate.of(it, month, day) }
            fun fromEaster(days: Long, names: String) = names(names) { easter(it).plusDays(days) }
            fun nth(which: Int, day: DayOfWeek, month: Int, names: String, plus: Long = 0) =
                names(names) { LocalDate.of(it, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(which, day)).plusDays(plus) }

            fixed(1, 1, "neujahr,neujahrstag,new year,new years,new years day,new year s day,nowy rok,nowego roku,nowym rokiem,novy rok,noveho roku,novym rokem")
            fixed(1, 6, "heilige drei koenige,heiligen drei koenige,heiligen drei koenigen,dreikoenig,epiphany,trzech kroli,tri krale,tri kralu")
            fixed(2, 14, "valentinstag,valentines day,valentine s day,walentynki,walentynek,walentynkami,valentyna,valentynem")
            fixed(3, 8, "weltfrauentag,frauentag,international womens day,international women s day,womens day,women s day,dzien kobiet,mezinarodni den zen,den zen,mdz,dnia kobiet,dniem kobiet")
            fixed(3, 17, "st patricks day,st patrick s day,saint patrick s day,paddys day,paddy s day")
            fixed(4, 1, "april fools day,april fool s day,prima aprilis")
            fixed(4, 30, "walpurgisnacht,carodejnice,carodejnic")
            fixed(5, 1, "tag der arbeit,may day,swieto pracy,swieta pracy,svatek prace,svatku prace,prvni maj,prvniho maje,prvnim majem")
            fixed(5, 8, "den vitezstvi,dne vitezstvi")
            fixed(6, 1, "kindertag,dzien dziecka,dnia dziecka,dniem dziecka,den deti,dne deti")
            fixed(6, 19, "juneteenth")
            fixed(6, 23, "dzien ojca,dnia ojca,dniem ojca")
            fixed(7, 4, "independence day")
            fixed(7, 5, "cyrila a metodeje,cyrilem a metodejem")
            fixed(7, 6, "upaleni jana husa,upalenim jana husa,upaleni mistra jana husa")
            fixed(8, 15, "mariae himmelfahrt,maria himmelfahrt,wniebowziecie,wniebowziecia,wniebowzieciem,matki boskiej zielnej")
            fixed(9, 20, "weltkindertag")
            fixed(9, 28, "svaty vaclav,svateho vaclava,svatym vaclavem,den ceske statnosti,dne ceske statnosti")
            fixed(10, 3, "tag der deutschen einheit")
            fixed(10, 28, "vznik republiky,vzniku republiky,vznikem republiky")
            fixed(10, 31, "halloween,reformationstag")
            fixed(11, 1, "allerheiligen,all saints day,wszystkich swietych,wszystkimi swietymi")
            fixed(11, 2, "allerseelen,all souls day,zaduszki,zaduszek,zaduszkami,dusicky,dusickach,dusicek,dusickami")
            fixed(11, 5, "bonfire night,guy fawkes night,guy fawkes day")
            fixed(11, 11, "sankt martin,martinstag,st martin,swieto niepodleglosci,swieta niepodleglosci,swietem niepodleglosci,dzien niepodleglosci,dnia niepodleglosci,remembrance day,veterans day")
            fixed(11, 17, "den boje za svobodu a demokracii,dne boje za svobodu a demokracii")
            fixed(11, 30, "andrzejki,andrzejek,andrzejkami")
            fixed(12, 4, "barbaratag,barborka,barborke,barborki")
            fixed(12, 6, "nikolaus,nikolaustag,mikolajki,mikolajkach,mikolajek,mikolajkami,mikulase,mikulasem")
            fixed(12, 24, "heiligabend,heiligen abend,heiliger abend,heilig abend,christmas eve,wigilia,wigilie,wigilii,stedry den,stedreho dne,stedrym dnem,stedry vecer,stedreho vecera,stedrym vecerem,vanoce,vanocich,vanoc,vanocemi")
            fixed(12, 25, "weihnachten,erster weihnachtstag,ersten weihnachtstag,1 weihnachtstag,christmas,christmas day,xmas,boze narodzenie,bozego narodzenia,bozym narodzeniem,bozi hod,boziho hodu")
            fixed(12, 26, "zweiter weihnachtstag,zweiten weihnachtstag,2 weihnachtstag,boxing day,st stephens day,st stephen s day,stepana")
            fixed(12, 31, "silvester,new years eve,new year s eve,sylwester,sylwestra,sylwestrem,silvestr,silvestra,silvestrem")
            fromEaster(-52, "weiberfastnacht,altweiberfastnacht,altweiber,tlusty czwartek,tlustego czwartku,tlustym czwartkiem,tucny ctvrtek")
            fromEaster(-48, "rosenmontag")
            fromEaster(-47, "faschingsdienstag,fastnachtsdienstag,veilchendienstag,shrove tuesday,pancake day,pancake tuesday,mardi gras,sledzik,ostatki,masopustni utery")
            fromEaster(-46, "aschermittwoch,ash wednesday,sroda popielcowa,srode popielcowa,srody popielcowej")
            fromEaster(-21, "mothering sunday")
            fromEaster(-7, "palmsonntag,palm sunday,niedziela palmowa,niedziele palmowa,niedzieli palmowej,kvetna nedele,kvetnou nedeli,kvetne nedeli")
            fromEaster(-3, "gruendonnerstag,maundy thursday,wielki czwartek,wielkiego czwartku,zeleny ctvrtek,zeleneho ctvrtka")
            fromEaster(-2, "karfreitag,good friday,wielki piatek,wielkiego piatku,wielkim piatkiem,velky patek,velkeho patku,velkym patkem")
            fromEaster(-1, "karsamstag,ostersamstag,holy saturday,easter saturday,wielka sobota,wielka sobote,wielkiej soboty,bila sobota,bilou sobotu,bile soboty")
            fromEaster(0, "ostern,ostersonntag,easter,easter sunday,wielkanoc,wielkanocy,wielkanoca,velikonoce,velikonocich,velikonoc,velikonocemi")
            fromEaster(1, "ostermontag,easter monday,poniedzialek wielkanocny,lany poniedzialek,poniedzialku wielkanocnego,lanego poniedzialku,velikonocni pondeli,velikonocniho pondeli,velikonocnim pondelim")
            fromEaster(39, "himmelfahrt,christi himmelfahrt,vatertag,ascension day")
            fromEaster(49, "pfingsten,pfingstsonntag,pentecost,whitsun,zielone swiatki,zielonych swiatek")
            fromEaster(50, "pfingstmontag,whit monday,svatodusni pondeli")
            fromEaster(60, "fronleichnam,corpus christi,boze cialo,bozego ciala,bozym cialem")
            // The second Sunday in May, but for Poland, where it is a day of the month.
            nth(2, DayOfWeek.SUNDAY, 5, "muttertag,den matek,dne matek,dnem matek")
            fixed(5, 26, "dzien matki,dnia matki,dniem matki")
            nth(3, DayOfWeek.SUNDAY, 6, "fathers day,father s day,den otcu,dne otcu,dnem otcu")
            nth(1, DayOfWeek.SUNDAY, 10, "erntedank,erntedankfest")
            nth(3, DayOfWeek.MONDAY, 1, "martin luther king day,martin luther king jr day,mlk day")
            nth(3, DayOfWeek.MONDAY, 2, "presidents day,president s day")
            nth(1, DayOfWeek.MONDAY, 5, "early may bank holiday")
            // Counted from the end of the month.
            nth(-1, DayOfWeek.MONDAY, 5, "memorial day,spring bank holiday")
            nth(-1, DayOfWeek.MONDAY, 8, "august bank holiday,summer bank holiday")
            nth(1, DayOfWeek.MONDAY, 9, "labor day,labour day")
            nth(2, DayOfWeek.MONDAY, 10, "columbus day,indigenous peoples day,indigenous people s day")
            nth(4, DayOfWeek.THURSDAY, 11, "thanksgiving,thanksgiving day")
            nth(4, DayOfWeek.THURSDAY, 11, "black friday", plus = 1)
            nth(4, DayOfWeek.THURSDAY, 11, "cyber monday", plus = 4)
            // The four Sundays before Christmas, and the days that are counted back from them.
            fun beforeAdvent(days: Long, names: String) = names(names) { advent(4, it).minusWeeks(3).minusDays(days) }
            listOf("erster,ersten,erste,1", "zweiter,zweiten,zweite,2", "dritter,dritten,dritte,3", "vierter,vierten,vierte,4").forEachIndexed { at, which ->
                names(which.split(',').joinToString(",") { "$it advent" }) { advent(at + 1, it) }
            }
            beforeAdvent(7, "totensonntag,ewigkeitssonntag")
            beforeAdvent(11, "buss- und bettag,buss und bettag")
            beforeAdvent(14, "volkstrauertag")
        }
    }
}
