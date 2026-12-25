package com.nmd.assistantkit.core

import java.time.temporal.ChronoUnit

/**
 * The words a calendar and a clock are asked with, each with what it says of the question - see [AssistantAlmanac].
 *
 * All of them are written the way [AssistantPeriods.fold] spells them. A word that only links the others is known and says
 * nothing. A word that stands in none of the lists is somebody's own, and then the question is one for the app.
 */
internal object AssistantAlmanacWords {

    /** What a word says of the question it stands in. */
    enum class Role {
        /** What a question begins with, how many of something, and how long. */
        QUERY, HOW, LONG, WHAT, WHEN,

        /** A day, the time and the number of a week are asked for. [THE_DATE] asks by itself: "**Datum** in 100 Tagen". */
        DATE, THE_DATE, TIME, WEEK, EVEN,

        /** The number of a week that is named, and the "kolik" of a question for the time. */
        NUMBER, HOW_LATE,

        SINCE, AGO, AHEAD, UNTIL, LEFT, BETWEEN,

        /** What was said before is meant: "Wie lange ist **das** her?" */
        THAT,

        AGE, BORN, LEAP,

        /** Of the clocks that go forward and back. [OF_TIME] is what changes there, and much else: "When does the **time** change?" */
        CHANGE, CLOCK, OF_TIME, FORWARD, BACK, SUMMER, WINTER, SPRING, AUTUMN, LOST, GAINED, AN_HOUR,

        BEGIN, END, NEXT, HAVE, PLUS,

        /** Being there, and setting off: "Wenn ich 40 Minuten brauche, wann bin ich **da**?" */
        THERE, LEAVE,

        /** A part of the day with no hour to it. When that is is for everybody to say: "bis heute **Abend**". */
        PART,

        /** It is over. */
        OVER,

        /** Whoever asks speaks of themselves: "Wie viele Tage habe **ich** im März" is about their days, not about March. */
        ME,

        IF, AND
    }

    /**
     * The words of one language.
     *
     * @property units what is counted, where a number of them is asked for: "wie viele **Tage**".
     * @property shifts which week, month or year of them all is meant, counted from this one: "**nächste** Woche".
     * @property yearly the words that are a year by themselves: "letos".
     * @property spoken how people write what they say, and what it stands for: "isses" - "ist es".
     */
    class Words(
        val language: String, private val roles: Map<String, Set<Role>>, private val units: Map<String, ChronoUnit>, private val shifts: Map<String, Int>, private val yearly: Map<String, Int>,
        private val spoken: List<Pair<Regex, String>>
    ) {
        fun roles(word: String): Set<Role>? = roles[word]
        fun shift(word: String?): Int? = shifts[word]
        fun yearOf(word: String): Int? = yearly[word]

        /** [text] in the words the lists are written in. */
        fun plain(text: String): String {
            val meant = spoken.fold(text) { said, (shape, meant) -> shape.replace(said, meant) }
            // "Přestupnej", as it is said: only where the word is none of its own, as "spočítej" is.
            return if (language != "cs") meant else CZECH_ENDING.replace(meant) { match -> if (match.value in roles) match.value else match.value.dropLast(2) + "y" }
        }

        fun isCounted(word: String): Boolean = word in units

        /** What [word] asks a number of. "Tydnu" is a week as well as weeks in Czech without its accents: weeks are counted. */
        fun unit(word: String, before: List<String>): ChronoUnit? = units[word]?.takeIf {
            // "V kolik hodin", "v kolikátém týdnu".
            word !in ALSO_ONE || before.any(COUNTING::contains) && before.takeLast(NEAR).takeLastWhile { it.all(Char::isLetter) }.none(WITHIN::contains)
        }

        /** "The week **after next**". */
        fun isAfterNext(next: String?, behind: String?): Boolean = next == "after" && behind == "next"
        fun isBeforeLast(next: String?, behind: String?): Boolean = next == "before" && behind == "last"
    }

    fun of(language: String): Words? = ALL[language]?.value

    private val CZECH_ENDING = Regex("\\b[a-z]{3,}ej\\b")
    private val ALSO_ONE = setOf("tydnu", "roku", "hodin")
    private val COUNTING = setOf("kolik", "kolika", "pocet")
    private val WITHIN = setOf("v", "ve")
    private const val NEAR = 3

    /** What a word counts, in any of the languages. */
    fun unit(word: String): ChronoUnit = UNITS.entries.firstOrNull { (starts, _) -> starts.any(word::startsWith) }?.value ?: ChronoUnit.DAYS
    private val UNITS = mapOf(
        listOf("woch", "week", "wk", "tyd", "tyg") to ChronoUnit.WEEKS, listOf("monat", "month", "mth", "mies", "mesic") to ChronoUnit.MONTHS,
        listOf("jahr", "year", "yr", "rok", "rock", "roce", "lat", "let") to ChronoUnit.YEARS
    )

    /** The week, month or year that [word] is one of, in the forms one of them is spoken of. */
    fun whole(word: String): ChronoUnit? = if (word in WHOLE) unit(word) else null
    private val WHOLE = ("woche week tydzien tygodniu tygodnia tygodniem tyden tydnu tydne tydnem monat monats month miesiac miesiacu miesiaca mesic mesici mesice " +
        "jahr jahres jahrs year rok roku roce rokiem rokem").split(' ').toSet()

    /** Which one [said] counts, further than a month has days: "dreiundvierzigste", "forty third", "czterdziesty trzeci". */
    fun ordinal(said: String): Int? {
        AssistantWordedDays.ordinal(said)?.let { return it }
        val words = said.split(' ', '-')
        val last = words.last()
        val ones = AssistantWordedDays.ordinal(last) ?: stem(last)?.let { ORDINALS[it] ?: ORDINAL_TENS[it] }
        if (words.size == 2) (AssistantNumbers.of(words[0])?.takeIf { it >= 20 && it % 10 == 0 } ?: stem(words[0])?.let { ORDINAL_TENS[it] })?.let { tens -> ones?.takeIf { it < 10 }?.let { return tens + it } }
        return ones ?: GERMAN_ORDINAL.matchEntire(last)?.let { AssistantNumbers.of(it.groupValues[1]) }?.takeIf { it >= 20 }
    }

    private fun stem(word: String): String? = ENDINGS.firstOrNull(word::endsWith)?.let(word::removeSuffix)
    private val ENDINGS = listOf("iego", "ego", "eho", "iej", "iho", "ych", "ich", "ym", "im", "em", "ej", "ia", "y", "i", "a", "e")
    private val GERMAN_ORDINAL = Regex("([a-z]+)ste[nrsm]?")
    private val ORDINALS = listOf(
        "pierwsz prvn", "drug druh", "trzec tret", "czwart ctvrt", "piat pat", "szost sest", "siodm sedm", "osm", "dziewiat devat", "dziesiat desat", "jedenast jedenact", "dwunast dvanact", "trzynast trinact",
        "czternast ctrnact", "pietnast patnact", "szesnast sestnact", "siedemnast sedmnact", "osiemnast osmnact", "dziewietnast devatenact"
    ).flatMapIndexed { at, stems -> stems.split(' ').map { it to at + 1 } }.toMap()
    private val ORDINAL_TENS = mapOf(
        "dwudziest" to 20, "trzydziest" to 30, "czterdziest" to 40, "piecdziesiat" to 50, "szescdziesiat" to 60, "siedemdziesiat" to 70, "osiemdziesiat" to 80, "dziewiecdziesiat" to 90,
        "dvacat" to 20, "tricat" to 30, "ctyricat" to 40, "padesat" to 50, "sedesat" to 60, "sedmdesat" to 70, "osmdesat" to 80, "devadesat" to 90
    )

    private fun words(
        language: String, roles: Map<Role, String>, little: String, days: String, weeks: String, months: String, years: String, hours: String, minutes: String, shifts: Map<Int, String>,
        yearly: Map<Int, String> = emptyMap(), spoken: List<Pair<Regex, String>> = emptyList()
    ): Words {
        fun all(words: String) = words.split(' ').filter { it.isNotEmpty() }
        val said = mutableMapOf<String, Set<Role>>()
        fun put(words: String, role: Set<Role>) = all(words).forEach { said[it] = said[it].orEmpty() + role }
        val units = listOf(
            days to ChronoUnit.DAYS, weeks to ChronoUnit.WEEKS, months to ChronoUnit.MONTHS, years to ChronoUnit.YEARS, hours to ChronoUnit.HOURS, minutes to ChronoUnit.MINUTES
        ).flatMap { (words, unit) -> all(words).map { it to unit } }.toMap()
        fun counted(by: Map<Int, String>) = by.flatMap { (count, words) -> all(words).map { it to count } }.toMap()
        put(little, emptySet())
        units.keys.forEach { put(it, emptySet()) }
        shifts.values.forEach { put(it, emptySet()) }
        roles.forEach { (role, words) -> put(words, setOf(role)) }
        return Words(language, said, units, counted(shifts), counted(yearly), spoken)
    }

    private fun spoken(vararg all: Pair<String, String>) = all.map { (said, meant) -> Regex(said) to meant }

    private val ALL: Map<String, Lazy<Words>> = mapOf("de" to lazy { german() }, "en" to lazy { english() }, "pl" to lazy { polish() }, "cs" to lazy { czech() })

    private fun german() = words(
        "de",
        mapOf(
            Role.QUERY to "wie wieviel wieviele wievielen wievielte wievielten",
            Role.HOW to "wieviel wieviele wievielen viel viele vielen anzahl zahl",
            Role.LONG to "lang lange laenge dauer zeitspanne weit auseinander differenz unterschied abstand zeit",
            Role.WHAT to "was welche welcher welches welchen welchem",
            Role.WHEN to "wann zeitraum",
            Role.DATE to "datum tag wochentag wievielte wievielten wievielter nacht",
            Role.THE_DATE to "datum wievielte wievielten wievielter",
            Role.TIME to "spaet uhrzeit uhr",
            Role.OF_TIME to "uhr zeit",
            Role.WEEK to "kw kalenderwoche woche wochennummer ungerade ungeraden",
            Role.EVEN to "ungerade ungeraden",
            Role.NUMBER to "nummer",
            Role.SINCE to "seit seitdem her vergangen zurueck rum herum vorbei verstrichen",
            Role.AGO to "vor",
            Role.AHEAD to "in nach",
            Role.UNTIL to "bis",
            Role.LEFT to "noch uebrig verbleiben verbleibend verbleibt",
            Role.BETWEEN to "zwischen dazwischen",
            Role.THAT to "das es dann da dies",
            Role.AGE to "alt alter aelter",
            Role.BORN to "geboren geburtsdatum geburtstag geburtsjahr geb jahrgang baujahr welt",
            Role.LEAP to "schaltjahr schaltjahre schaltjahren schaltjahres",
            Role.CHANGE to "zeitumstellung umgestellt umstellen umstellung umstellt umstelle stellt stelle stellen gestellt dreht drehen gedreht vorgestellt zurueckgestellt zurueckstellen vorstellen",
            Role.CLOCK to "uhr uhren zeitumstellung sommerzeit winterzeit normalzeit",
            Role.FORWARD to "vor vorgestellt vorstellen vorgedreht vordrehen",
            Role.BACK to "zurueck zurueckgestellt zurueckstellen zurueckgedreht zurueckdrehen",
            Role.SUMMER to "sommerzeit",
            Role.WINTER to "winterzeit normalzeit",
            Role.SPRING to "fruehling fruehjahr",
            Role.AUTUMN to "herbst",
            Role.LOST to "geklaut klaut weniger verlieren verliert kuerzer gestohlen genommen weggenommen fehlt",
            Role.GAINED to "geschenkt schenkt mehr laenger gewinnen gewinnt dazu zusaetzlich",
            Role.AN_HOUR to "stunde",
            Role.BEGIN to "beginnt beginn beginnen anfang faengt startet start ab los",
            Role.END to "endet ende enden aufhoert hoert schluss vorbei",
            Role.NEXT to "naechste naechsten naechster naechstes naechstem wieder kommende kommenden",
            Role.HAVE to "gibt hat haben hatte",
            Role.PLUS to "plus weiterzaehle",
            Role.THERE to "da dort fertig zurueck ankommen ankomme ankunft daheim zuhause hause vorbei aus rum",
            Role.LEAVE to "los losfahren losgehen loslaufen aufbrechen abfahren aufstehen raus starten anfangen losmuss",
            Role.OVER to "war waren hatte hatten fiel fielen bestand gab",
            Role.PART to "abend abends morgens frueh vormittag vormittags nachmittag nachmittags nachts",
            Role.ME to "ich",
            Role.IF to "wenn falls",
            Role.AND to "und"
        ),
        little = "hey hallo hi ok okay der die er sie wochenende also bitte mal denn eigentlich gerade grad jetzt momentan aktuell genau genaue genauen ueberhaupt nochmal kannst koenntest koennen koennten kann du dir mir uns ihnen sagen sag sage " +
            "sagt nenn nenne verrat verrate zeig zeige zeigt zeigen angezeigt weisst weiss gib danke assistent ihr wir man wer jemand jemandem person leute mensch menschen eine ein einen einem einer eines den dem des im an " +
            "am ans auf aus von vom zu zum zur fuer mit bei beim um oder ob wie wo dass so schon doch ja nein nicht kein keine keinen keins nur aber kurz schnell gern gerne wuerde moechte will wollte wissen ausrechnen rechne " +
            "rechnen berechne berechnen berechnet nachsehen nachschauen nachgucken gucken guck schau schauen sehen ist sind waere waeren sein bin bist wird werden wurde wurden geworden werde habe hab haette geben geht gehen " +
            "liegt liegen lagen faellt fallen kommt kommen komme kam dauert dauern bleibt bleiben muss muessen soll sollen warten durchhalten gilt gelten gehoert umfasst vergeht vergehen verstreicht verstreichen trennen trennt " +
            "ergibt ergeben macht machen steht stehen heisst stimmt zaehl zaehle zaehlen gezaehlt jahr jahres jahrs monat monats kalender insgesamt zusammen gesamt ungefaehr etwa circa ca rund gleich halt eben nun wohl " +
            "wirklich tatsaechlich vielleicht mein meine meinen deine seine ihre unser unsere tochter sohn opa oma mutter vater mama papa bruder schwester kind frau mann freund freundin tante onkel chef chefin kollege kollegin " +
            "baby enkel enkelin mal ganz ganze ganzen volle vollen restliche",
        days = "tage tagen", weeks = "wochen kalenderwochen", months = "monate monaten", years = "jahre jahren", hours = "stunden std", minutes = "minuten min",
        shifts = mapOf(
            0 to "dieser diese dieses diesen diesem aktuelle aktuellen aktueller aktuelles laufende laufenden", 1 to "naechste naechsten naechster naechstes naechstem kommende kommenden kommender kommendes",
            -1 to "letzte letzten letzter letztes letztem vergangene vergangenen vergangenes vorige vorigen voriges", 2 to "uebernaechste uebernaechsten uebernaechster uebernaechstes",
            -2 to "vorletzte vorletzten vorletzter vorletztes"
        ),
        yearly = mapOf(0 to "heuer"),
        spoken = spoken(
            """\bisses\b""" to "ist es", """\bis\b""" to "ist", """\bsinds\b""" to "sind es", """\bwars\b""" to "war es", """\bgibts\b""" to "gibt es", """\bdauerts\b""" to "dauert es", """\bwirds\b""" to "wird es",
            """\bfuer (?:ein|n|nen|einen|einem) (?=(?:wochen)?tag\b|datum\b)""" to "welcher ", """\btag der woche\b""" to "wochentag", """\bwie ?viel uhr\b""" to "wie spaet",
            """\bn\b""" to "ein", """\bne\b""" to "eine", """\bnem\b""" to "einem", """\bner\b""" to "einer", """\bnen\b""" to "einen", """\bkannste\b""" to "kannst du", """\bseid\b""" to "seit",
            """\bhaben wa\b""" to "haben wir"
        )
    )

    private fun english() = words(
        "en",
        mapOf(
            Role.QUERY to "how where",
            Role.HOW to "many much amount count total",
            Role.LONG to "long longer far difference apart duration length",
            Role.WHAT to "what which whats",
            Role.WHEN to "when whens",
            Role.DATE to "date dates day weekday night",
            Role.THE_DATE to "date",
            Role.TIME to "time clock hour",
            Role.OF_TIME to "time clock hour",
            Role.WEEK to "week wk cw kw iso",
            Role.EVEN to "odd even",
            Role.NUMBER to "number",
            Role.SINCE to "since passed gone elapsed",
            Role.AGO to "ago back earlier",
            Role.AHEAD to "in away from",
            Role.UNTIL to "until till til to before",
            Role.LEFT to "left more longer remaining remain still go",
            Role.BETWEEN to "between",
            Role.THAT to "that it this then there they he she",
            Role.AGE to "old age",
            Role.BORN to "born dob birth birthday birthdate",
            Role.LEAP to "leap",
            Role.CHANGE to "change changes changed changing changeover switch",
            Role.CLOCK to "clocks summertime wintertime",
            Role.FORWARD to "forward forwards ahead",
            Role.BACK to "back backward backwards",
            Role.SUMMER to "summertime",
            Role.WINTER to "wintertime",
            Role.SPRING to "spring",
            Role.AUTUMN to "autumn fall",
            Role.LOST to "lose loses losing less shorter",
            Role.GAINED to "gain gains extra",
            Role.AN_HOUR to "hour",
            Role.BEGIN to "start starts started begin begins starting beginning first",
            Role.END to "end ends ended ending finish finishes over",
            Role.NEXT to "next again coming upcoming",
            Role.HAVE to "have has had get got there",
            Role.PLUS to "plus add",
            Role.THERE to "there done finished home back ready arrive arriving over",
            Role.LEAVE to "leave leaving depart go start off",
            Role.OVER to "was were did had wasn",
            Role.PART to "morning afternoon evening tonight",
            Role.ME to "i",
            Role.IF to "if when once",
            Role.AND to "and"
        ),
        little = "hey hello hi ok okay weekend so please pls just actually exactly right now currently exact can could would you your tell me us say said give show know knows let s d ll re ve m t am is are be been being does do don isn " +
            "will shall should may might must a an the of on at for with by about as or how we our who someone somebody person people kid child son daughter mum mom dad brother sister wife husband friend my his her their him them " +
            "grandad grandpa grandma granny nan uncle aunt cousin nephew niece boss neighbour neighbor girlfriend boyfriend partner baby parents " +
            "calculate check see find look wondering wonder want need year month calendar both whole full another run runs fall falls land lands fit fits belong belongs contain contains cover covers put turn gets make " +
            "makes going take takes till yes not whether because yet already really also maybe but happen happens happened roughly around approximately today's where",
        days = "days", weeks = "weeks wks", months = "months", years = "years yrs", hours = "hours hrs", minutes = "minutes mins min",
        shifts = mapOf(0 to "this current", 1 to "next coming following", -1 to "last previous"),
        spoken = spoken(
            """\bnumber of\b""" to "count of", """\b(week|wk) no\b\.?""" to "$1 number", """\b(?:british |central european )?summer ?time\b|\bdaylight savings?(?: time)?\b|\bdst\b|\bbst\b""" to "summertime",
            """\bwinter ?time\b|\bstandard time\b""" to "wintertime", """\bspring forward\b""" to "clocks spring forward", """\bfall back\b""" to "clocks fall back", """\bdate of birth\b""" to "dob",
            """\bday of (?:the )?week\b""" to "weekday", """\bhow much (?:more )?time\b""" to "how long", """\bwork out\b""" to "calculate", """\bremind me,? (?=how|what|when|which)""" to "tell me ", """\bwhere (?:do|would|will) (i|we|you) (?:end up|land|get to|get|be)\b""" to "which date", """(?<=\d)\s?hrs?\b""" to " hours"
        )
    )

    private fun polish() = words(
        "pl",
        mapOf(
            Role.QUERY to "ile ilu jak ktorego",
            Role.HOW to "ile ilu liczba liczbe ilosc",
            Role.LONG to "dlugo dluzej dawno roznica roznice czasu",
            Role.WHAT to "jaki jaka jakie jakim jakich jakiej co ktory ktora ktore ktorym ktorej ktorych",
            Role.WHEN to "kiedy odkad",
            Role.DATE to "dzien dnia data date daty dat ktorego dniach doby dobie",
            Role.THE_DATE to "data date daty ktorego",
            Role.TIME to "godzina godzine godziny ktora ktorej czas czasu zegar zegarze",
            Role.OF_TIME to "czas czasu",
            Role.WEEK to "tydzien tygodniu tygodnia tydz kw parzysty nieparzysty",
            Role.EVEN to "parzysty nieparzysty",
            Role.NUMBER to "numer nr",
            Role.SINCE to "od minelo minal minela minely uplynelo uplynal uplynely zlecialo przeszlo ubieglo",
            Role.AGO to "temu wstecz przed",
            Role.AHEAD to "za",
            Role.UNTIL to "do zanim nim az",
            Role.LEFT to "zostalo pozostalo zostaly zostal pozostaly pozostaje jeszcze brakuje zostaje",
            Role.BETWEEN to "miedzy pomiedzy dzieli",
            Role.THAT to "to wtedy tego ten on ona",
            Role.AGE to "wiek wieku",
            Role.BORN to "urodzony urodzona urodzil urodzila urodzilem urodzilam urodzenia ur rocznik rocznika roczniku swiat urodzonego urodzonej",
            Role.LEAP to "przestepny przestepnym przestepnego",
            Role.CHANGE to "zmiana zmiany zmianie zmiane zmieniamy zmienia zmieniaja zmieni przestawiamy przestawic przestawia przestawiaja przechodzimy przejscie przesuwamy przesunac przesuwa przesuwaja przestawienie przestawiania",
            Role.CLOCK to "zegarki zegarek zegary zegarow zegarkow wskazowki wskazowek",
            Role.FORWARD to "przodu",
            Role.BACK to "tylu cofamy cofnac cofa cofaja",
            Role.SUMMER to "letni letniego",
            Role.WINTER to "zimowy zimowego",
            Role.SPRING to "wiosna wiosne wiosny",
            Role.AUTUMN to "jesien jesienia jesieni",
            Role.LOST to "krocej krotsza tracimy stracimy traci",
            Role.GAINED to "dluzej dluzsza zyskujemy zyskamy zyskuje dodatkowa",
            Role.AN_HOUR to "godzine godzina",
            Role.BEGIN to "zaczyna zaczynaja poczatek poczatku zaczal zaczela rozpoczyna",
            Role.END to "konczy konca koniec",
            Role.NEXT to "nastepny nastepna nastepne nastepnym najblizszy najblizsza najblizszej najblizsze najblizszym znowu znow kolejny kolejna przyszly",
            Role.HAVE to "ma mamy bedzie jest mial miala",
            Role.PLUS to "plus dodam dodac",
            Role.THERE to "miejscu domu gotowe gotowa dojade dotre wroce koniec skonczy",
            Role.LEAVE to "wyjsc wyjechac ruszyc wyruszyc wystartowac zaczac",
            Role.OVER to "byl byla bylo byly mial miala mialo",
            Role.PART to "rano wieczorem wieczor wieczora popoludnie nocy noca",
            Role.ME to "ja mam",
            Role.IF to "jak jesli jezeli gdy kiedy skoro",
            Role.AND to "i a oraz"
        ),
        little = "hej czesc halo ok weekend niedziele prosze poprosze teraz wlasnie dokladnie aktualnie czy mozesz moglbys moglabys mozna mi nam mnie nas powiedz powiedziec podaj podac pokaz wiesz wiedziec chcialbym chcialabym chce dziekuje " +
            "asystencie sie w we na o z ze dla po przy sprawdz sprawdzic policz policzyc oblicz obliczyc wylicz dowiedziec sa beda bede bedziemy bedziesz jestem jestesmy bylismy mieli miec trwa trwaja liczy wypada " +
            "wypadaja wypadnie wypadl wypadlo przypada przypadaja jaką obejmuje kalendarzowy kalendarzowym kalendarzowego kalendarzowych roku rok rokiem miesiac miesiaca miesiacu ktos kogos kto osoba osoby czlowiek corka syn babcia " +
            "dziadek mama tata brat siostra zona maz dziecko wujek ciocia szef szefowa kolega kolezanka juz tylko prawda zgadza lub albo wiec czyli no tak nie ale moj moja moje jego jej razem lacznie pelnych pelne caly calego " +
            "calych okolo mija minie uplywa uplynie trzeba musze musimy czekac wychodzi robi obowiazuje spimy pospimy mowi wybije skonczyl skonczyla zwykly wynosi zajmuje pokazuje swieto swieta swieto swiat naprawde moze chyba " +
            "dokladna dokladny liczac wlacznie",
        days = "dni dniami dniach", weeks = "tygodni tygodnie tygodniach tyg", months = "miesiecy miesiace miesiacach mies", years = "lat lata", hours = "godzin godz godzinach", minutes = "minut minuty minutach min",
        shifts = mapOf(
            0 to "ten tym tego tej biezacy biezacym biezacego obecny obecnym obecnego",
            1 to "nastepny nastepnym nastepnego nastepna nastepnej przyszly przyszlym przyszlego przyszla przyszlej najblizsza najblizszej",
            -1 to "zeszly zeszlym zeszlego zeszla zeszlej ubiegly ubieglym ubieglego ubiegla ubieglej ostatni ostatnim ostatniego ostatnia ostatniej poprzedni poprzednim poprzedniego poprzednia poprzedniej miniony minionym"
        ),
        spoken = spoken(
            """(?<=\d)\s?-(?:go|ego|ty|tego|tym|szego|gi)\b""" to ".", """\bod do\b""" to "od kiedy do kiedy", """\b(dzien|dnia) tygodnia\b""" to "$1", """\bprzypomnij mi,? (?=ile|kiedy|jak|kt)""" to "powiedz mi ", """\bza ile\b""" to "za ile czasu", """\b(?:do )?konca dnia\b""" to "do konca doby"
        )
    )

    private fun czech() = words(
        "cs",
        mapOf(
            Role.QUERY to "kolik kolika jak kolikateho kolikate kolikaty kolikatem ktereho",
            Role.HOW to "kolik kolika pocet",
            Role.LONG to "dlouho dyl dlouha dlouhy dlouhe dlouhou doba dobu dobou rozdil casu",
            Role.WHAT to "co jaky jaka jake jakem jakym jakeho ktery ktera ktere kterem kterym kterych jakych",
            Role.WHEN to "kdy odkdy dokdy",
            Role.DATE to "den dne dnem dnech datum data datu datem kolikateho kolikate ktereho",
            Role.THE_DATE to "datum data datu datem kolikateho kolikate",
            Role.TIME to "hodin hodiny hodinach cas",
            Role.OF_TIME to "cas casu hodin hodiny",
            Role.WEEK to "tyden tydne tydnu kolikaty kolikatem kt kw sudy lichy",
            Role.EVEN to "sudy lichy",
            Role.NUMBER to "cislo",
            Role.HOW_LATE to "kolik",
            Role.SINCE to "od ode uplynulo uplynul uplynuly ubehlo ubehl ubehly uteklo zpatky co",
            Role.AGO to "pred zpet zpatky nazpet",
            Role.AHEAD to "za",
            Role.UNTIL to "do nez az",
            Role.LEFT to "zbyva zbyvaji jeste chybi zbylo",
            Role.BETWEEN to "mezi",
            Role.THAT to "to potom ten pak tehdy",
            Role.AGE to "stary stara stare vek veku",
            Role.BORN to "narozen narozena narozeny narozene narozeneho narodil narodila narodilo narodili nar narozeni rocnik rocniku svet",
            Role.LEAP to "prestupny prestupneho prestupnem",
            Role.CHANGE to "meni zmena zmene zmeny zmenu menit prechazi prechod prehazuje prehodit posouva posouvaji posouvaj posouvat posune posouvame",
            Role.CLOCK to "hodinky hodiny",
            Role.FORWARD to "dopredu",
            Role.BACK to "dozadu zpatky zpet vratit",
            Role.SUMMER to "letni letniho",
            Role.WINTER to "zimni zimniho",
            Role.SPRING to "jare jaro jara",
            Role.AUTUMN to "podzim podzimu",
            Role.LOST to "brat vezmou bere kratsi mene min prijdeme",
            Role.GAINED to "pridavat pridaji dyl dele navic vic delsi",
            Role.AN_HOUR to "hodinu hodina",
            Role.BEGIN to "zacina zacne zacal zacala zacinaji zacatek zacatku",
            Role.END to "konci konec konce skonci",
            Role.NEXT to "dalsi zas zase znovu priste pristi",
            Role.HAVE to "ma mit bude mel mela",
            Role.PLUS to "plus prictu pricti pripoctu",
            Role.THERE to "tam hotovo doma dorazim prijedu zpatky konec",
            Role.LEAVE to "vyrazit vyjet odejit vyjit",
            Role.OVER to "byl byla bylo byly mel mela melo nebyl nebyla nebylo",
            Role.PART to "rano vecer odpoledne dopoledne noci",
            Role.ME to "ja mam",
            Role.IF to "kdyz pokud az",
            Role.AND to "a i"
        ),
        little = "hej hele ahoj ok vikend prosim prosimte te ted prave presne aktualni aktualnimu muzes muzete mohl mohla bys byste by mi nam me nas si se rekni rict reknes povez ukaz vis nevis diky asistente v ve na o z ze s k ke u pro po " +
            "je jsou jsem sem jste budou budeme budes byt bych mame maji mas musim musime potrebuju potrebuji vedet zajimalo zajima spocitej spocitat vypocitej nahodou jestli zda jak ano ne nebo anebo letos roku rok roce mesic " +
            "mesici mesice kalendarni kalendarniho kalendarnich kalendarnim tydny pripada pripadne pada padne padaji vychazi vyjde spada zahrnuje trva trvat trvalo plati platit uplyne uplyva ubehne dostanu dostaneme pocitam cekat " +
            "pockat vydrzet nekdo nekomu kdo clovek cloveku dite dcera syn babicka deda mama tata bratr sestra manzel manzelka teta stryc sef muj moje moji jeho jeji mu ji jim uz jen ale celkem presny cely celych zhruba asi " +
            "pravda jo pry normalni ukazovat dela sebe kterou ma byva ta ty tu tom tim teda tedy tak svatek svatku dat prisel prisla opravdu vlastne spat spime vyspime",
        days = "dni dny dnu", weeks = "tydnu tydny tydnech", months = "mesicu mesice mesicich", years = "let roku roky letech", hours = "hodin hodinach", minutes = "minut minuty minutach min",
        shifts = mapOf(
            0 to "tento tenhle tomto tomhle tohoto tohohle letosni letosnim letosniho soucasny soucasnem aktualni", 1 to "pristi pristim pristiho",
            -1 to "minuly minulem minuleho minula minule minulou minulou lonsky lonskem lonskeho posledni posledniho poslednim", 2 to "prespristi prespristim", -2 to "predminuly predminulem"
        ),
        yearly = mapOf(0 to "letos letosek letosku", -1 to "loni lonske lonskych"),
        spoken = spoken(
            """yho\b""" to "eho", """tejd""" to "tyd", """bejv""" to "byv", """\bpul ([a-z]+)y\b""" to "pul $1e", """\bdvema\b|\bdvouma\b""" to "2", """\btremi\b|\btrema\b""" to "3", """\bctyrmi\b|\bctyrma\b|\bctyr\b""" to "4",
            """\bpeti\b""" to "5", """\bsesti\b""" to "6", """\bsedmi\b""" to "7", """\bosmi\b""" to "8", """\bdeviti\b""" to "9", """\bdes[ei]ti\b""" to "10", """\bz dneska\b""" to "dnes", """\bjedenacti\b""" to "11", """\bdvanacti\b""" to "12",
            """\bdvaceti\b""" to "20", """\btriceti\b""" to "30", """\bod do\b""" to "od kdy do kdy", """\bden v tydnu\b""" to "den"
        )
    )
}
