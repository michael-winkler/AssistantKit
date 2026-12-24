package com.nmd.assistantkit.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * What people say for a part of an app without calling it by its name: "Did Tom **write to me**" is about the
 * messages, "I have to **be up at** five" about an alarm, "Lisa **turns forty** in May" about a birthday.
 *
 * The names stand in the catalogue, and these do not: no app calls its messages "written to me". Each row
 * says which part is meant - by a word any app may call it by (see [AssistantConcepts]) - and whether it is
 * said in a question or in an order: "Write me a story" asks for no messages.
 */
internal object AssistantSayings {

    /** All parts something is said of here, each with the words an app may call it by. */
    val parts: Map<String, List<String>> by lazy {
        listOf(MESSAGE, BIRTHDAY, SHOPPING, CONTACT, CALENDAR, NOTES, REMINDER, TIMER, MEDICINE, JOURNAL, BOOKMARK, PLANT, PARCEL, EXPENSE, TASK).associateWith { listOf(it) } +
            (ALARM to listOf(ALARM, "alarm", "alarms", "budzik", "budik"))
    }

    /** The same for what is one action and no part of its own - a dark screen, no sound - each with the beginnings of the words it is called by. */
    val actions: Map<String, List<String>> = mapOf(
        DARK to listOf("dunkel", "dark", "ciemn", "tmav"), SILENT to listOf("stumm", "lautlos", "leise", "silent", "mute", "wycisz", "cich", "ztlum", "tich"),
        LANGUAGE to listOf("sprache", "language", "jezyk", "jazyk")
    )

    /** Those of [parts] that [query] speaks of. */
    fun of(query: String, language: String, today: LocalDate): Set<String> {
        val said = AssistantEngine.tokenize(query)
        val aim = AssistantAims.of(query, language)
        val found = ofRows(query, language).toMutableSet()
        if (isCooked(query, language) || isGiven(query, language)) found += TIMER
        if (isSpoken(said, language)) found += LANGUAGE
        if (aim != AssistantAim.LOOK && isRunOut(query, language)) found += SHOPPING
        if (aim != AssistantAim.LOOK && isSpent(said, language)) found += EXPENSE
        if (aim == AssistantAim.LOOK && said.any { it in COURIERS }) found += PARCEL
        if (aim != AssistantAim.LOOK && isTakenDaily(query, said, language)) found += MEDICINE
        if (isAge(said, language)) found += BIRTHDAY
        if (NUMBER_TO_RING.containsMatchIn(query) || aim == AssistantAim.LOOK && isNumberOf(said, language)) found += CONTACT
        if (aim == AssistantAim.MAKE && (isWrittenTo(said, language) || isToldTo(said, language) || SENT_TO[language].orEmpty().any { stands(it, said, language) })) found += MESSAGE
        if (isWhoIs(said, language)) found += CONTACT
        // "Sag mir **in zehn Minuten** Bescheid" - and no "let me know who wrote".
        if (isToldLater(query, language, today) || AssistantAims.isNotForgotten(query, language)) found += REMINDER
        if (aim != AssistantAim.LOOK && said.any { it in BLOCKING[language].orEmpty() } && AssistantPeriods.words(query, today).isNotEmpty()) found += CALENDAR
        return found
    }

    /**
     * "**Sag mir Bescheid, wenn** Susanne schreibt", "Let me know when Kate writes": to be told once something
     * happens. That is no message to somebody, and nothing with a time to it.
     */
    fun isToldWhen(query: String, language: String, today: LocalDate): Boolean = AssistantEngine.tokenize(query).let { said ->
        said.any { it in ONCE } && said.none { AssistantTimes.isHour(it) || AssistantNumbers.of(it) != null } && LATER[language].orEmpty().any { stands(it, said, language) } && !isToldLater(query, language, today)
    }

    private val ONCE = words("wenn falls sobald when once if as jesli jezeli gdy kiedy jak az kdyz jakmile pokud")

    /** "**Sag mir** in zehn Minuten **Bescheid**": and when. */
    fun isToldLater(query: String, language: String, today: LocalDate): Boolean = AssistantAims.of(query, language) == AssistantAim.MAKE &&
        AssistantEngine.tokenize(query).let { said -> LATER[language].orEmpty().any { stands(it, said, language) } } && isLater(query, today)

    /** "Frag **Tobias**, ob ...", "Richte **Lisa** Grüße aus": somebody is to get it, and what it says may be anything. */
    fun isSentTo(query: String, language: String): Boolean = AssistantAims.of(query, language) == AssistantAim.MAKE && AssistantEngine.tokenize(query).let { said ->
        isWrittenTo(said, language) || isToldTo(said, language) || SENT_TO[language].orEmpty().any { stands(it, said, language) }
    }

    /**
     * What is wanted by saying so, though [query] orders nothing: whoever has to "**be up at** five" wants an
     * alarm set, and whoever tells that somebody "**was born on** the ninth" wants that kept.
     */
    fun aimOf(query: String, language: String, today: LocalDate): AssistantAim? {
        if (query.trimEnd().endsWith('?')) return null
        val aim = AssistantAims.of(query, language)
        val said = AssistantEngine.tokenize(query)
        if (isGiven(query, language) || aim != AssistantAim.LOOK && isRunOut(query, language)) return AssistantAim.MAKE
        if (aim != null) return null
        // "Oma wird im Mai achtzig": told with its day, and that is to be kept.
        if (isAge(said, language) && isLater(query, today)) return AssistantAim.MAKE
        if (isCooked(query, language) || isSpent(said, language)) return AssistantAim.MAKE
        val rows = ROWS[language].orEmpty().filter { row -> row.does != null && row.isSaidWith(null) && row.sayings.any { stands(it, said, language) } }
        return rows.firstOrNull { !it.isLater || isLater(query, today) }?.does
    }

    /** The one of [actions] all of [query] is a way to ask for: "**Nicht mehr klingeln** bitte", "Kannst du auch **Englisch**". */
    fun actionOf(query: String, language: String): String? = when {
        SILENT in ofRows(query, language) -> SILENT
        isSpoken(AssistantEngine.tokenize(query), language) -> LANGUAGE
        else -> null
    }

    /** "Kannst du auch **Englisch**", "Let's speak **Polish**": a language, and nothing else but speaking. */
    private fun isSpoken(said: List<String>, language: String): Boolean =
        said.any { AssistantKinds.of(it, language) == AssistantKinds.Kind.LANGUAGE } && said.size <= MOST_SPEAKING &&
            said.all { AssistantKinds.of(it, language) == AssistantKinds.Kind.LANGUAGE || it in SPEAKING }

    /** "Die Nudeln **brauchen neun Minuten**": whoever says how long something takes on the stove wants that counted down. */
    fun isCooked(query: String, language: String): Boolean {
        if (query.trimEnd().endsWith('?') || AssistantAims.of(query, language) == AssistantAim.LOOK) return false
        val minutes = AssistantDurations.target(query) ?: return false
        val said = AssistantEngine.tokenize(query)
        return minutes in 1..MOST_MINUTES && said.any { it in COOKING[language].orEmpty() } && said.any { AssistantKinds.of(it, language) == AssistantKinds.Kind.GOODS }
    }

    /** "**Windeln brauchen wir** auch noch", "**Brot** ist auch bald **aus**": something one buys, and that there is none. */
    private fun isRunOut(query: String, language: String): Boolean = query.split(',', ';', '.').map(AssistantEngine::tokenize).any { said ->
        val goods = said.indices.filter { AssistantKinds.of(said[it], language) == AssistantKinds.Kind.GOODS }
        // "I need **a place that will deliver** pizza" is about something else.
        goods.isNotEmpty() && said.none { AssistantKinds.of(it, language) == AssistantKinds.Kind.ELSEWHERE } && MISSING[language].orEmpty().any { saying ->
            said.indices.any { at ->
                said.subList(at, minOf(at + saying.size, said.size)) == saying &&
                    goods.any { thing -> (if (thing < at) thing + 1 until at else at + saying.size until thing).let { it.count() <= MOST_BESIDE && it.none { word -> said[word] in GOING_ON } } }
            } || stands(saying, said, language) && goods.any { it in 0..MOST_BESIDE }
        }
    }

    private const val MOST_BESIDE = 3
    private val GOING_ON = words("that which who to der die das um ktore ktory ktora ktere ktery ktera")

    /** "Utratil jsem **12 eur** za kebab", "Zwölf Euro für den Döner **ausgegeben**": money, how much, and that it is gone. */
    private fun isSpent(said: List<String>, language: String): Boolean =
        said.any { it in SPENDING } && said.any { AssistantKinds.of(it, language) == AssistantKinds.Kind.MONEY || it in CURRENCIES } &&
            said.any { it.toIntOrNull() != null || AssistantNumbers.of(it) != null }

    private val SPENDING = words(
        "ausgegeben bezahlt gekostet gezahlt spent paid cost wydalem wydalam wydalismy zaplacilem zaplacilam kosztowal kosztowala kosztowalo utratil utratila utratili " +
            "zaplatil zaplatila zaplatili stal stala stalo"
    )
    private val CURRENCIES = words("eur euro chf usd gbp zl pln kc czk")

    /** "**Give me five minutes** on the clock", "Gib mir mal zehn Minuten": and not "in ten minutes". */
    fun isGiven(query: String, language: String): Boolean {
        val said = AssistantEngine.tokenize(query).filter { it !in SMALL }
        val giving = GIVING[language] ?: return false
        val count = said.getOrNull(giving.size) ?: return false
        return said.take(giving.size) == giving && (AssistantNumbers.of(count) != null || count.toIntOrNull() != null) && AssistantDurations.target(query) != null
    }

    private val GIVING = mapOf("de" to listOf("gib", "mir"), "en" to listOf("give", "me"), "pl" to listOf("daj", "mi"), "cs" to listOf("dej", "mi"))
    private val SMALL = words("mal bitte please just prosze prosim")

    /** "Ich soll jetzt jeden Morgen Ramipril **nehmen**" - and no bus. */
    private fun isTakenDaily(query: String, said: List<String>, language: String): Boolean =
        said.any { it in TAKING[language].orEmpty() } && (said.any { it in DAILY } || AssistantRepeats.of(query)?.unit == ChronoUnit.DAYS) &&
            said.mapNotNull { AssistantKinds.of(it, language) }.all { it == AssistantKinds.Kind.MEDICINE || it == AssistantKinds.Kind.NUMBER }

    private fun ofRows(query: String, language: String): Set<String> {
        val said = AssistantEngine.tokenize(query)
        val aim = AssistantAims.of(query, language)
        return ROWS[language].orEmpty().filter { row -> row.isSaidWith(aim) && row.sayings.any { stands(it, said, language) } }.map { it.of }.toSet()
    }

    /** Whether [query] says when: a day, a time or how long until then. */
    private fun isLater(query: String, today: LocalDate): Boolean =
        AssistantTimes.times(query).isNotEmpty() || AssistantPeriods.words(query, today).isNotEmpty() || AssistantDurations.target(query) != null

    /**
     * Whether the words of [saying] stand in [said] in their order, and close enough to belong together.
     * The "*" is somebody else: "gib **Sabine** Bescheid" and not "gib **mir** Bescheid". The "@" is a person
     * right there: "news from **Jonas**" and not "news from the village".
     */
    private fun stands(saying: List<String>, said: List<String>, language: String): Boolean = said.indices.any { start ->
        var at = start
        var isOther = false
        // "Remember **that** ..." goes on, "..., remember that" has said it all.
        val isOpen = saying.last() in OPENING
        said[start] == saying.first() && saying.drop(1).all { word ->
            if (word == OTHER) return@all (said.getOrNull(at + 1) != null && said[at + 1] !in SELF).also { isOther = true }
            if (word == PERSON) return@all said.drop(at + 1).dropWhile { it in ARTICLES || it in LEADING || it in AGAIN }.firstOrNull()?.let { isPerson(it, language) } == true
            val next = (at + (if (isOther) 2 else 1)..minOf(at + MOST_BETWEEN, said.lastIndex))
                .firstOrNull { said[it] == word && !(word in PARTICLES && said.getOrNull(it + 1).let { behind -> behind in ARTICLES || behind in PRONOUNS }) }
            isOther = false
            if (next != null) at = next
            next != null
        } && !(isOpen && at == said.lastIndex)
    }

    private const val OTHER = "*"
    private const val PERSON = "@"
    private val AGAIN = words("nochmal noch gleich denn again then")
    private val OPENING = words("dass that ze ob if whether czy jestli zda")
    private val SELF = words("mir uns me us mi nam mich mnie nas")

    /** "Schreib das **auf**" keeps something, "schreib Milch **auf die** Liste" says where it goes. */
    private val PARTICLES = words("auf ab")
    private val PRONOUNS = words("mich dich ihn sie es uns euch")
    private val ARTICLES = words("der die das den dem des mein meine meinen meiner meinem unsere unseren unserer unser ein eine einen einem einer")

    /** "Hat **mir** Tom gestern Abend **geschrieben**". */
    private const val MOST_BETWEEN = 5

    /**
     * "Peter wird am dritten Mai **vierzig**", "Peter **turns 40**": somebody and the age they come to. A
     * number that counts something else has that behind it - "wird 20 Grad warm" - or a small word in front:
     * "wird auf 15 Uhr verschoben".
     */
    private fun isAge(said: List<String>, language: String): Boolean {
        val from = said.indexOfFirst { it in COMING_TO[language].orEmpty() }
        if (from < 1 || said[from - 1] in NOBODY) return false
        return (from + 1..said.lastIndex).any { at ->
            val years = said[at].toIntOrNull() ?: AssistantNumbers.of(said[at])
            years != null && years in 1..OLDEST && said[at - 1] !in IN_FRONT_OF_NUMBERS &&
                said.getOrNull(at + 1).let { it == null || it in YEARS || it in IN_FRONT_OF_DAYS }
        }
    }

    private const val OLDEST = 120

    /** "Kennst du die **Nummer von Lena**", "**Lenas Nummer**": somebody's, and no parcel's. */
    private fun isNumberOf(said: List<String>, language: String): Boolean = said.indices.any { at ->
        said[at] in NUMBERS && (said.getOrNull(at - 1)?.let { isPerson(it.removeSuffix("s"), language) || isPerson(it, language) } == true ||
            said.getOrNull(at + 1) in OF && (at + 2..at + 3).any { next -> said.getOrNull(next)?.let { isReached(it, language) } == true } ||
            // "Die Postleitzahl **meiner Chefin**", "nazwisko **Jana**".
            said.drop(at + 1).dropWhile { it in ARTICLES }.firstOrNull()?.let { isPerson(it, language) } == true ||
            said.getOrNull(at - 1)?.let { AssistantNames.isName(it.removeSuffix("ovo").removeSuffix("ova").removeSuffix("uv").removeSuffix("ino").removeSuffix("in")) } == true ||
            // "The accountant**'s number**".
            said.getOrNull(at - 1) == "s" && said.getOrNull(at - 2)?.let { isReached(it, language) } == true)
    }

    /** Whoever has a number one may ring: a person, or the dentist. */
    private fun isReached(word: String, language: String): Boolean = isPerson(word, language) || AssistantKinds.of(word, language) == AssistantKinds.Kind.VISIT

    /** "Ich komme später, **sag das bitte Lena**": that is told somebody, and not shown. */
    fun isToldTo(said: List<String>, language: String): Boolean = said.indices.any { at ->
        said[at] in TELLING && said.getOrNull(at + 1) in IT &&
            said.drop(at + 2).dropWhile { it in ARTICLES || it in LEADING || it in TO }.firstOrNull()?.let { isPerson(it, language) || it in THEM } == true
    }

    private val TELLING = words("sag sage sagt sagen richte schreib tell write pass forward powiedz przekaz napisz rekni vyrid napis")
    private val IT = words("das es that this it to")
    private val TO = words("on to do auch noch ze")
    private val THEM = words("ihr ihm ihnen her him them jej jemu im ji mu jim")

    /** "**Schreib Mama** einen Glückwunsch", "**Schick meiner Schwester** einen Gruß" - and not "schreib Lena **auf** die Liste". */
    private fun isWrittenTo(said: List<String>, language: String): Boolean {
        val verb = said.indexOfFirst { it in WRITING }
        if (verb < 0) return false
        val person = (verb + 1..minOf(verb + MOST_BEFORE_NAME, said.lastIndex)).firstOrNull { isPerson(said[it], language) } ?: return false
        return (verb + 1 until person).all { said[it] in ARTICLES || said[it] in LEADING || said[it] in SENT_AS || said[it] in TO_WHOM } && said.getOrNull(person + 1) !in PLACING
    }

    /** "**Wer ist Anna**": one of the people one knows - the famous have two names. */
    private fun isWhoIs(said: List<String>, language: String): Boolean = said.size in 3..MOST_ASKED_WHO && WHO_IS[language].orEmpty().any { said.take(it.size) == it } &&
        (said[said.lastIndex - 1] in TITLES || isPerson(said.last(), language) && !isPerson(said[said.lastIndex - 1], language))

    private const val MOST_ASKED_WHO = 5
    private val WHO_IS = mapOf(
        "de" to listOf(listOf("wer", "ist"), listOf("wer", "war")), "en" to listOf(listOf("who", "is"), listOf("whos"), listOf("who", "s")),
        "pl" to listOf(listOf("kto", "to"), listOf("kim", "jest")), "cs" to listOf(listOf("kdo", "je"), listOf("kdo", "to"))
    )

    /** What is said to have somebody told something, with a person in it. */
    private val SENT_TO: Map<String, List<List<String>>> = mapOf(
        "de" to "frag @,frage @,gib @,gebt @,richte @,sag @,sage @,lass @ wissen,gruess @,gruesse @,erinnere @,antworte @",
        "en" to "ask @,let @ know,tell @,remind @,greet @,answer @,give @ my",
        "pl" to "zapytaj @,spytaj @,daj @ znac,daj znac @,powiedz @,przekaz @,pozdrow @,przypomnij @,odpisz @,napisz do @",
        "cs" to "zeptej se @,dej @ vedet,dej vedet @,rekni @,vyrid @,pozdravuj @,pripomen @,odepis @,napis @"
    ).mapValues { (_, sayings) -> sayings.split(',').map { it.split(' ') } }

    private fun isPerson(word: String, language: String): Boolean = AssistantNames.isName(word) || word in TITLES ||
        AssistantKinds.of(word, language) == AssistantKinds.Kind.RELATIVE || (language == "pl" || language == "cs") && AssistantNames.isShortForm(word)

    /** What stands before a name nobody can know: "**Frau** Kern", "**Mr** Doyle", "**pani** Nowak". */
    private val TITLES = words("frau herr herrn dr mr mrs ms miss pan pana panu panem pani pania slecna slecne slecnu")

    private const val MOST_BEFORE_NAME = 5
    private val NUMBERS = words(
        "nummer telefonnummer handynummer mobilnummer number numer numeru telefon cislo adresse anschrift address adres adresu nachname nachnamen vorname familienname " +
            "postleitzahl plz surname lastname postcode nazwisko nazwiska prijmeni psc"
    )
    private val OF = words("von vom of for od do na")
    private val WRITING = words(
        "schreib schreibe schreiben schick schicke schicken sende sag sage sagen sagt richte write text send message tell napisz wyslij powiedz przekaz napis posli rekni vyrid " +
            "mail maile email antworte reply"
    )

    /** What somebody gets: "Send **an email to** Emilia", "**Nachricht an** Tom". */
    private val SENT_AS = words(
        "email mail mails nachricht message text note sms brief karte gruss whatsapp maila emaila maile wiadomosc smsa zpravu zprava mejl esemesku smsku kurze schnelle quick short " +
            "eine einen a an krotka krotkiego kratkou"
    )
    private val TO_WHOM = words("an to do pro")
    private val LEADING = words("mal bitte please doch das es der dem that this it to my our mojej mojemu moim me memu moji")
    private val PLACING = words("auf in ins on onto na do to")

    /**
     * @property isAsked whether it is said in a question as well: "**Where** was Goethe born" is about no birthday one knows.
     * @property does what whoever says so wants done, though nothing is ordered - and with [isLater] only where a time is said.
     */
    private class Row(
        val of: String, val aim: AssistantAim?, sayings: String, private val isAsked: Boolean = true, val does: AssistantAim? = null, val isLater: Boolean = false
    ) {
        val sayings: List<List<String>> = sayings.split(',').map { it.trim().split(' ') }

        fun isSaidWith(aim: AssistantAim?): Boolean = (this.aim == null || this.aim == aim) && (isAsked || aim != AssistantAim.LOOK)
    }

    private fun words(text: String): Set<String> = text.split(' ').toSet()

    const val MESSAGE = "nachricht"
    private const val ALARM = "wecker"
    private const val BIRTHDAY = "geburtstag"
    private const val SHOPPING = "einkauf"
    const val CONTACT = "kontakte"
    private const val CALENDAR = "kalender"
    private const val NOTES = "notiz"
    private const val DARK = "dunkel"
    const val SILENT = "stumm"
    private const val TIMER = "timer"
    private const val MEDICINE = "medikament"
    private const val JOURNAL = "tagebuch"
    private const val BOOKMARK = "lesezeichen"
    private const val PLANT = "pflanze"
    private const val PARCEL = "paket"
    const val EXPENSE = "ausgabe"
    private const val TASK = "aufgabe"
    const val LANGUAGE = "sprache"
    const val REMINDER = "erinnerung"

    /** What may stand beside the name of a language where nothing but speaking it is meant. */
    private val SPEAKING = words(
        "kannst du auch sprichst redest verstehst sprechen reden verstehen bitte lieber jetzt auf in mal wir lass uns stell um sprich rede mit mir ich moechte will " +
            "anzeigen zeigen can you also speak talk understand show display do please now to in lets let us switch with me could i want would like rather the app " +
            "czy mowisz umiesz rozumiesz mow mowic po prosze teraz ze mna moge mozesz tez " +
            "mluvis umis rozumis mluv mluvit prosim ted se mnou muzes taky take na"
    )
    private const val MOST_SPEAKING = 7

    /** Longer than this nothing stands on the stove. */
    private const val MOST_MINUTES = 240
    private val COOKING = mapOf(
        "de" to words("brauchen braucht muss muessen dauert dauern kocht kochen backt backen zieht ziehen gart garen"),
        "en" to words("need needs take takes cook cooks bake bakes boil boils simmer simmers steep steeps"),
        "pl" to words("potrzebuje potrzebuja musi musza gotuje gotuja gotowac piecze piec"), "cs" to words("potrebuje potrebuji musi vari varit pece pect")
    )
    private val TAKING = mapOf(
        "de" to words("nehme nehmen einnehmen"), "en" to words("take taking"), "pl" to words("biore brac zazywam zazywac"), "cs" to words("beru brat uzivam uzivat")
    )
    /** What says of a thing that there is none left, or that it is to be had. */
    private val MISSING: Map<String, List<List<String>>> = mapOf(
        "de" to "brauchen wir,brauche ich,brauch ich,wir brauchen,ich brauche,ich brauch,fehlt,fehlen,ist leer,sind leer,ist alle,sind alle,ist aus,sind aus,geht aus," +
            "gehen aus,zur neige,ist aufgebraucht,ausgegangen,muss her,muessen her,muss mit,muessen mit,nachkaufen,mitbringen,nimm mit,wird knapp,werden knapp,ist weg,sind weg",
        "en" to "out of,run out,ran out,running low,low on,we need,i need,is gone,are gone,is empty,are finished,is finished,used up,could use,last of,none left,no left",
        "pl" to "brakuje,sie skonczyl,sie skonczyla,sie skonczylo,sie skonczyly,skonczyl sie,skonczyla sie,skonczylo sie,skonczyly sie,konczy sie,koncza sie,sie konczy,sie koncza," +
            "potrzebujemy,potrzebuje,nie ma,nie mamy,trzeba kupic,trzeba dokupic",
        "cs" to "dosel,dosla,doslo,dosly,dochazi,dochazeji,chybi,potrebujeme,potrebuju,potrebuji,neni,nemame,nejsou,treba koupit,treba dokoupit"
    ).mapValues { (_, sayings) -> sayings.split(',').map { it.split(' ') } }

    /** Who brings parcels: "Kommt **DHL** heute noch", "Did the **postman** bring anything". */
    private val COURIERS = words(
        "dhl hermes dpd ups gls fedex inpost evri postbote postbotin paketbote paketbotin paketdienst brieftraeger kurier lieferung geliefert zugestellt postman mailman " +
            "courier delivery delivered listonosz dostawa dostarczona kuryr postak doruceni doruceno zasilkovna"
    )
    private val DAILY = words("taeglich daily codziennie dziennie denne")

    private val ROWS = mapOf(
        "de" to listOf(
            Row(MESSAGE, AssistantAim.LOOK, "mir geschrieben,uns geschrieben,mir geantwortet,uns geantwortet,mir schrieb,mich angeschrieben,bei mir gemeldet,jemand gemeldet,wer gemeldet"),
            Row(
                MESSAGE, AssistantAim.MAKE, "antworte,antworten,beantworte,beantworten,schreib zurueck,schreibe zurueck,gruesse,gruss,glueckwuensche,schreib ihr," +
                    "schreib ihm,schreib ihnen,schreibe ihr,schreibe ihm,schreibe ihnen,schick ihr,schick ihm,schick ihnen,gib * bescheid,sag * bescheid," +
                    "sage * bescheid,richte * aus,frag * ob,frage * ob"
            ),
            Row(DARK, AssistantAim.MAKE, "display dunkel,bildschirm dunkel,display hell,bildschirm hell,display dunkler,bildschirm dunkler,es dunkler,es heller,es dunkel"),
            Row(NOTES, AssistantAim.MAKE, "notier,notiere,notieren,vermerk,vermerke,schreib auf,schreibe auf,aufschreiben,halt fest,halte fest,festhalten,merk dir dass,merke dir dass,vergiss nicht dass"),
            Row(CALENDAR, AssistantAim.TAKE, "sag ab,sage ab,absagen,faellt aus,ausfallen,entfaellt,faellt flach,findet statt"),
            Row(DARK, null, "zu hell,so hell,zu grell,so grell", isAsked = false),
            Row(SILENT, null, "nicht klingeln,keinen ton,ton aus,ton abstellen,klappe halten,handy ruhe,ruhe geben,keine toene", isAsked = false),
            Row(PLANT, null, "wasser gekriegt,wasser bekommen,wasser gegeben,sind gegossen,ist gegossen,blumen gegossen,pflanzen gegossen", isAsked = false, does = AssistantAim.MAKE),
            Row(MESSAGE, AssistantAim.LOOK, "neues von @,was von @"),
            Row(TASK, AssistantAim.LOOK, "muss schaffen,muss erledigen,noch erledigen,zu erledigen,soll erledigen,noch zu tun,muss abarbeiten"),
            Row(CONTACT, AssistantAim.LOOK, "heisst @,name von @"),
            Row(ALARM, null, "wach machen,wachmachen,aus dem bett,wach sein,wach werden,muss raus,muss aufstehen,muss hoch", does = AssistantAim.MAKE, isLater = true),
            Row(NOTES, null, "zettel mit,zettel zum,zettel zur,zettel ueber,zettel von,einen zettel", isAsked = false, does = AssistantAim.MAKE),
            Row(REMINDER, AssistantAim.MAKE, "damit ich nicht vergesse,damit ich nicht vergess,dass ich nicht vergesse,dass ich nicht vergess"),
            Row(REMINDER, AssistantAim.TAKE, "nicht mehr sagen,nicht mehr erinnern,nicht mehr daran,nicht erinnern"),
            Row(CONTACT, AssistantAim.MAKE, "der heisst,die heisst,er heisst,sie heisst,nummer ist"),
            Row(BIRTHDAY, null, "alt wird,aelter wird,wird aelter,wird volljaehrig"),
            Row(BIRTHDAY, null, "geboren,zur welt", isAsked = false, does = AssistantAim.MAKE, isLater = true),
            Row(BOOKMARK, null, "seite behalten,seite merken,seite speichern,link behalten,link merken,link speichern,artikel merken,artikel speichern", isAsked = false, does = AssistantAim.MAKE),
            Row(JOURNAL, null, "war tag,tag war,war heute schoen,war es heute schoen", isAsked = false, does = AssistantAim.MAKE),
            Row(SHOPPING, AssistantAim.LOOK, "was einkaufen,was besorgen,was kaufen")
        ),
        "en" to listOf(
            Row(
                MESSAGE, AssistantAim.LOOK, "wrote me,written me,write me,wrote to me,written to me,write to me,texted me,text me,emailed me,messaged me," +
                    "heard from,hear from,hear back,been in touch,got in touch"
            ),
            Row(
                MESSAGE, AssistantAim.MAKE, "reply,respond,write back,get back to,greetings,regards,best wishes,write him,write her,write them,text him,text her," +
                    "text them,tell him,tell her,tell them,let * know,ask * if,ask * whether"
            ),
            Row(DARK, AssistantAim.MAKE, "screen dark,screen darker,screen brighter,display dark,display darker,display brighter,it darker,it brighter,it dark"),
            Row(NOTES, AssistantAim.MAKE, "write down,jot down,note down,note that,take down,remember that"),
            Row(CALENDAR, AssistantAim.TAKE, "call off,called off,cant make,not happening"),
            Row(DARK, null, "too bright,so bright,hurts eyes", isAsked = false),
            Row(SILENT, null, "stop ringing,dont ring,not ring,no sound,sound off,phone up,phone quiet,be quiet,phone shut,no sounds,no more sounds", isAsked = false),
            Row(PLANT, null, "been watered,are watered,is watered,had water,got water,gave water", isAsked = false, does = AssistantAim.MAKE),
            Row(MESSAGE, AssistantAim.LOOK, "news from @,word from @,anything from @"),
            Row(TASK, AssistantAim.LOOK, "to get done,have to get done,need to get done,left to do,still to do"),
            Row(CONTACT, AssistantAim.LOOK, "name of @,whats @ name,what is @ name,what s @ name"),
            Row(ALARM, null, "be up at,be up by,be awake,get me up,out of bed,get up at,have to be up,need to be up", does = AssistantAim.MAKE, isLater = true),
            Row(REMINDER, AssistantAim.MAKE, "so i dont forget,dont let me forget,make sure i dont forget"),
            Row(REMINDER, AssistantAim.TAKE, "dont remind,not remind,stop reminding,no need to remind,dont tell me again"),
            Row(CONTACT, AssistantAim.MAKE, "his name is,her name is,their name is,hes called,shes called,number is"),
            Row(BIRTHDAY, null, "gets older,get older,getting older,old will"),
            Row(BIRTHDAY, null, "was born,were born,born on", isAsked = false, does = AssistantAim.MAKE, isLater = true),
            Row(BOOKMARK, null, "keep page,save page,keep link,save link,save article,keep article", isAsked = false, does = AssistantAim.MAKE),
            Row(JOURNAL, null, "was day,day was,dear diary,today was", isAsked = false, does = AssistantAim.MAKE),
            Row(SHOPPING, AssistantAim.LOOK, "what buy")
        ),
        "pl" to listOf(
            Row(
                MESSAGE, AssistantAim.LOOK, "do mnie pisal,do mnie pisala,do mnie pisali,do mnie napisal,do mnie napisala,pisal do mnie,pisala do mnie,napisal do mnie," +
                    "napisala do mnie,mi napisal,mi napisala,napisal mi,napisala mi,mi odpisal,mi odpisala,odpisal mi,odpisala mi,odezwal sie,odezwala sie"
            ),
            Row(MESSAGE, AssistantAim.MAKE, "odpowiedz,odpisz,odpowiedziec,odpisac,pozdrowienia,zyczenia,napisz mu,napisz jej,napisz im,napisz do,napisac do,daj * znac,zapytaj * czy,spytaj * czy"),
            Row(DARK, AssistantAim.MAKE, "ekran ciemny,ekran ciemniejszy,ekran jasniejszy,ekran ciemniej,ekran jasniej,to ciemniej,to jasniej"),
            Row(NOTES, AssistantAim.MAKE, "zanotuj,zanotowac,notuj,zapisz sobie,zapamietaj ze"),
            Row(CALENDAR, AssistantAim.TAKE, "odwolaj,odwolac,odpada,nie odbedzie,przepada"),
            Row(DARK, null, "za jasno,zbyt jasno", isAsked = false),
            Row(SILENT, null, "nie dzwon,przestan dzwonic,bez dzwieku", isAsked = false),
            Row(PLANT, null, "podlane,podlana,podlany,dostaly wode,dostala wode", isAsked = false, does = AssistantAim.MAKE),
            Row(MESSAGE, AssistantAim.LOOK, "nowego od @,wiesci od @"),
            Row(TASK, AssistantAim.LOOK, "co zrobienia,co zalatwienia,musze zalatwic,mam zalatwic"),
            Row(CONTACT, AssistantAim.LOOK, "nazywa sie @,sie nazywa @,ma na imie @"),
            Row(ALARM, null, "z lozka,musze wstac", does = AssistantAim.MAKE, isLater = true),
            Row(REMINDER, AssistantAim.MAKE, "zebym nie zapomnial,zebym nie zapomniala,zebym nie zapomnia"),
            Row(REMINDER, AssistantAim.TAKE, "nie przypominaj,nie musisz przypominac"),
            Row(CONTACT, AssistantAim.MAKE, "nazywa sie,ma na imie,numer to"),
            Row(BIRTHDAY, null, "lat konczy,konczy lat,lat skonczy,bedzie starszy,bedzie starsza"),
            Row(BIRTHDAY, null, "urodzil sie,urodzila sie,urodzony,urodzona", isAsked = false, does = AssistantAim.MAKE, isLater = true),
            Row(BOOKMARK, null, "zapisz strone,zachowaj strone,zapisz link,zachowaj link,zapisz artykul", isAsked = false),
            Row(JOURNAL, null, "byl dzien,dzien byl", isAsked = false, does = AssistantAim.MAKE),
            Row(SHOPPING, AssistantAim.LOOK, "co kupic,co dokupic")
        ),
        "cs" to listOf(
            Row(
                MESSAGE, AssistantAim.LOOK, "mi psal,mi psala,psal mi,psala mi,mi napsal,mi napsala,napsal mi,napsala mi,mi odepsal,mi odepsala,odepsal mi,odepsala mi," +
                    "se mi ozval,se mi ozvala"
            ),
            Row(MESSAGE, AssistantAim.MAKE, "odpovez,odepis,odpovedet,odepsat,pozdravy,pozdrav,prani,napis mu,napis ji,napis jim,dej * vedet,zeptej se * jestli,zeptej se * zda"),
            Row(DARK, AssistantAim.MAKE, "obrazovku tmavou,obrazovku tmavsi,obrazovku svetlejsi,displej tmavsi,displej svetlejsi,to tmavsi,to svetlejsi"),
            Row(NOTES, AssistantAim.MAKE, "zaznamenej,poznamenej,zapis si,napis si,zapamatuj si ze"),
            Row(CALENDAR, AssistantAim.TAKE, "odrekni,odvolej,odpada,rusi se,se rusi,nekona se,se nekona"),
            Row(DARK, null, "moc svetla,moc jasno,prilis jasno", isAsked = false),
            Row(SILENT, null, "nezvon,prestan zvonit,bez zvuku", isAsked = false),
            Row(PLANT, null, "zalite,zality,zalita,dostaly vodu,dostala vodu", isAsked = false, does = AssistantAim.MAKE),
            Row(MESSAGE, AssistantAim.LOOK, "noveho od @,zpravy od @"),
            Row(TASK, AssistantAim.LOOK, "musim vyridit,mam vyridit,musim stihnout,musim zvladnout"),
            Row(CONTACT, AssistantAim.LOOK, "jmenuje se @,se jmenuje @,jmenuje @"),
            Row(ALARM, null, "z postele,musim vstavat,musim vstat,bud me,budte me", does = AssistantAim.MAKE, isLater = true),
            Row(REMINDER, AssistantAim.MAKE, "at nezapomenu,abych nezapomnel,abych nezapomnela"),
            Row(REMINDER, AssistantAim.TAKE, "nepripominej,uz mi nepripominej,nemusis pripominat"),
            Row(CONTACT, AssistantAim.MAKE, "jmenuje se,se jmenuje,cislo je"),
            Row(BIRTHDAY, null, "let bude,bude let,bude starsi"),
            Row(BIRTHDAY, null, "narodil se,narodila se,se narodil,se narodila,narozen,narozena", isAsked = false, does = AssistantAim.MAKE, isLater = true),
            Row(BOOKMARK, null, "uloz stranku,uloz odkaz,uloz clanek", isAsked = false),
            Row(JOURNAL, null, "byl den,den byl", isAsked = false, does = AssistantAim.MAKE),
            Row(SHOPPING, AssistantAim.LOOK, "co koupit,co nakoupit")
        )
    )

    /** What is said to be told something later. */
    private val LATER: Map<String, List<List<String>>> = mapOf(
        "de" to "benachrichtige mich,benachrichtig mich,mich benachrichtigen,benachrichtigung,gib mir bescheid,gebt mir bescheid,mir bescheid,sag mir,sage mir,meld dich,melde dich",
        "en" to "notify me,alert me,ping me,nudge me,notification,let me know,tell me,give me a shout,give me a nudge",
        "pl" to "powiadom mnie,powiadomic mnie,powiadomienie,daj mi znac,powiedz mi,dac mi znac",
        "cs" to "upozorni me,upozornit me,upozorneni,oznameni,dej mi vedet,rekni mi,dat mi vedet"
    ).mapValues { (_, sayings) -> sayings.split(',').map { it.split(' ') } }

    /** "**Blockier** mir morgen Nachmittag zwei Stunden". */
    private val BLOCKING = mapOf(
        "de" to words("block blocke blockier blockiere blocken blockieren"), "en" to words("block"), "pl" to words("zablokuj zablokowac"), "cs" to words("zablokuj zablokovat")
    )

    /** The verbs of coming to an age. */
    private val COMING_TO = mapOf("de" to words("wird werde werden"), "en" to words("turns turn turning"), "pl" to words("konczy skonczy"), "cs" to words("bude oslavi slavi"))

    /** "**Es** wird morgen dreißig Grad". */
    private val NOBODY = words("es it to")
    private val IN_FRONT_OF_NUMBERS = words("um auf ab bis gegen vor nach am der den dem at to by about around from until till o na do od kolem v ve")
    private val YEARS = words("jahre jahr years year lat let roku rok")
    private val IN_FRONT_OF_DAYS = words("am im an on in this next w we v ve na")

    /** "0171 5556677", "+49 30 123456": written like a number one rings, and not like a date. */
    private val NUMBER_TO_RING = Regex("""(?<![\d.,/-])(?:\+\d{2}|0[1-9])[\d /()-]{5,}\d""")
}
