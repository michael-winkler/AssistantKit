package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * What a sentence wants written down: "Erinnere mich morgen um 8 an den Zahnarzt" - "Zahnarzt".
 *
 * **What this is for.** A day and a time have a shape, the text of a note has none: it is whatever
 * is left when everything that only asks for the note is taken away. Without it the assistant took
 * the day and the time from that sentence and then asked "What should I remind you of?" - of the
 * one thing that had just been said.
 *
 * **How it reads.** The words of the request are taken off the front and the end - the verb, the
 * thing to be made ("a note"), the polite words, the day and the time - and what stands between
 * them is the content. Where the sentence marks it ("daran, dass ...", "about ...", "Notiz: ...",
 * quotation marks), the mark decides. Where it neither names one of the verbs or things below nor
 * leaves anything over, the answer is `null` and the flow asks, as it did before.
 *
 * Meant for [com.nmd.assistantkit.flow.AssistantFlow.prefill], next to [AssistantDates] and
 * [AssistantTimes].
 */
object AssistantContents {

    /**
     * The text [sentence] wants kept, with a capital first letter - or `null` when it names none.
     *
     * @param keepsDates `false` where the flow keeps the day and the time in slots of their own (a
     * reminder): they are taken off the text. `true` where the text is all there is (a note):
     * "Notiere, dass morgen die Handwerker kommen" would be worth nothing without its "morgen".
     */
    fun text(
        sentence: String,
        keepsDates: Boolean = false,
        today: LocalDate = Assistant.today()
    ): String? {
        val reading = Reading(sentence, keepsDates, today)
        val content = reading.quoted() ?: reading.behindColon() ?: reading.leftOver() ?: return null
        return content.trim { it.isWhitespace() || it in EDGES }
            .takeIf { it.count(Char::isLetter) > 1 }
            ?.replaceFirstChar { it.titlecase() }
    }

    /** Whether one of [words] says that something is to be kept: "erinnere", "write", "zapisz". */
    internal fun keeps(words: List<String>): Boolean =
        words.any { word -> KEEPING.any(word::startsWith) || word in KEEPING_EXACT }

    /** Whether [word] is such a verb as it stands, and not only begins like one: "note", not "reminders". */
    internal fun isVerbOfKeeping(word: String): Boolean = word in KEEPING_EXACT

    /** Whether [word] is done to a person: "ruf", "schreib", "tell" - they are named or were a moment ago. */
    internal fun isSaidToSomebody(word: String): Boolean = PERSONAL.any(word::startsWith)

    /** Where "auf die Einkaufsliste" begins that ends with the word at [at] of [words] - or `null`. */
    internal fun placeEndingAt(words: List<String>, at: Int): Int? {
        val name = words.getOrNull(at) ?: return null
        if (name !in LISTS && name !in THINGS && name !in CALENDARS && THING_ENDINGS.none(name::endsWith)) return null
        return (at - 1 downTo maxOf(0, at - MOST_PLACE)).firstOrNull { words[it] in PLACES }
    }

    /** Whether [word] is a part of the day: "abend", "morning", "rano". */
    internal fun isDayPart(word: String): Boolean = word in DAY_PARTS

    /** One word of the sentence, where it stands and the way it is compared. */
    private class Word(val range: IntRange, val plain: String)

    private class Reading(val sentence: String, val keepsDates: Boolean, today: LocalDate) {

        val words: List<Word> = NOT_SPACE.findAll(sentence)
            .map { Word(it.range, AssistantEngine.normalize(it.value)) }
            .filter { it.plain.isNotEmpty() }.toList()
        private val dateWords = AssistantPeriods.words(sentence, today)

        /** The first and the last word still taken for content, both inclusive. */
        private var first = 0
        private var last = words.lastIndex

        /** A word that says something is to be kept was found. */
        private var isRequest = false

        /** Only a "put" or an "add" was found, which needs to say where: "Setz Milch auf die Liste". */
        private var isPut = false

        fun quoted(): String? = QUOTED.find(sentence)?.groupValues?.get(1)?.takeIf { asksToKeep(words) }

        /** "Notiz: Milch kaufen" - a colon says outright where the text begins. "8:30" is none. */
        fun behindColon(): String? {
            val colon = COLON.find(sentence)?.range?.first ?: return null
            if (!asksToKeep(words.filter { it.range.last <= colon })) return null
            first = words.indexOfFirst { it.range.first > colon }.takeIf { it >= 0 } ?: return null
            trimDates()
            return cut()
        }

        fun leftOver(): String? {
            takeRequest()
            var isClause = takeMark()
            takeRequestBehind()
            if (!isRequest) return null
            // "Schreib Anna, dass ich später komme": what stands before the clause is the receiver.
            if (!isClause && TELLING.any(words[0].plain::startsWith)) {
                (first..minOf(last, first + MOST_RECEIVER)).firstOrNull { words[it].plain in CLAUSES }?.let {
                    first = it + 1
                    isClause = true
                }
            }

            do {
                val before = first
                if (!keepsDates) first = behindDate(first)
                if (isClause) DUTY.firstOrNull(::startsWith)?.let { first += it.size } else takeLinks()
            } while (first != before && first <= last)
            val isMine = isClause && dropDutyBehind()
            trimDates()
            if (first > last || !isContent()) return null
            val content = cut() ?: return null
            return (if (isMine) toInfinitive(content) else infinitive(content)) + every?.let { ", $it" }.orEmpty()
        }

        /** The request came before the content, not behind it. */
        private var isLed = false
        private var isMarked = false

        /** The person says what they themselves have to do: "Ich muss zum Zahnarzt, erinnere mich". */
        private var isOwn = false

        /** "jeden Montag", said before the content. A flow for one day must not lose it silently. */
        private var every: String? = null

        private fun takeRequest() {
            while (first <= last) {
                val word = words[first].plain
                val isStarted = isRequest || isPut
                val behind = behindDate(first)
                val place = placeAt(first)
                when {
                    takeEvery() -> continue
                    behind > first && (!keepsDates || words.getOrNull(behind)?.plain in MARKS) -> first = behind - 1
                    place != null -> {
                        isRequest = true
                        first = place - 1
                    }
                    isStarted && word in MARKS -> break
                    isKeeping(word) || word in THINGS || isPut && word == "fest" -> isRequest = true
                    !isRequest && word in PUTTING -> isPut = true
                    isStarted && word in MAKING -> Unit
                    !isStarted && word.split(' ').all { it in OPENERS || it in FILLERS } ->
                        isOwn = isOwn || word.split(' ').any { it in OWN }
                    !isFiller(word) -> break
                }
                first++
            }
            isLed = isRequest || isPut
        }

        /** Takes "jeden Montag um 8" off the front. */
        private fun takeEvery(): Boolean {
            val at = if (words[first].plain in DATE_LINKS) first + 1 else first
            if (words.getOrNull(at)?.plain !in EVERY) return false
            val end = if (words[at].plain in DAILY) maxOf(at + 1, behindDate(at + 1)) else behindDate(at + 1)
            if (end == at + 1 && words[at].plain !in DAILY || end > last) return false
            every = sentence.substring(words[first].range.first, words[end - 1].range.last + 1).trim { it in EDGES }
            first = end
            return true
        }

        /** "daran, dass", "about", "o tym, że" - whether it was one that opens a clause. */
        private fun takeMark(): Boolean {
            var isClause = false
            while (first <= last) {
                val word = words[first].plain
                val place = placeAt(first)
                when {
                    // "Zapisz to na listę": the first of the two marks was none.
                    place != null -> first = place - 1
                    isMarked && word in PERSONS -> Unit
                    TITLED.any(::startsWith) -> first += 2
                    word !in MARKS -> return isClause
                    word in CLAUSES -> isClause = true
                }
                isMarked = true
                first++
            }
            return isClause
        }

        /** What still links the content to a request that is gone: "für mich", "die". */
        private fun takeLinks() {
            if (first < last && words[first].plain in MARKS) {
                isMarked = true
                first++
                if (first < last && words[first].plain in PERSONS) first++
            }
            if (first < last && words[first].plain in ARTICLES) first++
        }

        /** The same words behind the content: "... an den Müll erinnern", "..., erinnere mich daran". */
        private fun takeRequestBehind() {
            var isPlaced = false
            while (true) {
                trimDatesBehind()
                if (last < first) return
                val word = words[last].plain
                val isParticle = word in PARTICLES && (isLed || last > first && placeBefore(last - 1) != null)
                val place = placeBefore(last)
                val verb = verbBehind(isPlaced)
                when {
                    word in TAILS || isParticle -> last--
                    last > first && word in PERSONS && words[last - 1].plain in MARKS -> last -= 2
                    place != null && (isLed || isPut || verb == null) -> {
                        last = place - 1
                        isPlaced = true
                        isRequest = true
                    }
                    word in THINGS || isKeeping(word) || word in MAKING -> {
                        isRequest = isRequest || word !in MAKING
                        last--
                        while (last >= first && words[last].plain in BEFORE_REQUEST) last--
                    }
                    verb != null -> {
                        last = verb - 1
                        isRequest = true
                    }
                    else -> return
                }
            }
        }

        /** The word behind "auf die Einkaufsliste", "do listy zadań" where that begins at [at]. */
        private fun placeAt(at: Int): Int? {
            if (words[at].plain !in PLACES) return null
            var end = at + 1
            while (end <= last && words[end].plain in ARTICLES) end++
            if (end > last || !isPlaceName(end)) return null
            while (end <= last && isPlaceName(end)) end++
            return end
        }

        /** Where such a place begins when it ends at [at]. One word may name the list: "shopping". */
        private fun placeBefore(at: Int): Int? = (maxOf(first, at - MOST_PLACE)..at).firstOrNull { start ->
            placeAt(start) == at + 1 || words[at].plain in LISTS && words[start].plain in PLACES &&
                (start + 1 until at).count { words[it].plain !in ARTICLES && !isPlaceName(it) } == 1
        }

        private fun isPlaceName(at: Int) =
            words[at].plain.let { word -> word in THINGS || THING_ENDINGS.any(word::endsWith) }

        /** Where "erinnere mich bitte daran", or behind a place "add it", begins at the end. */
        private fun verbBehind(isPlaced: Boolean): Int? {
            var at = last
            while (at > first && (isFiller(words[at].plain) || words[at].plain in MARKS)) at--
            val word = words[at].plain
            return at.takeIf { it > first && (it < last && isKeeping(word) || isPlaced && word in PUTTING) }
        }

        /** "dass ich Milch kaufen muss" - "Milch kaufen". Whether a "Milch kaufe" was left. */
        private fun dropDutyBehind(): Boolean {
            if (first >= last || words[first].plain != "ich") return false
            if (words[last].plain in DUTY_BEHIND) {
                first++
                last--
                return false
            }
            if (keepsDates || !words[last].plain.endsWith('e')) return false
            first++
            return true
        }

        /** Whether what is left says something. "Notier das", "Merk dir folgendes" do not yet. */
        private fun isContent(): Boolean {
            val left = (first..last).map { words[it].plain }
            if (left.all { isFiller(it) || it in OPENERS || it in MARKS || it in VAGUE || it in LEFTOVERS }) return false
            // A second "note" in what is left means the sentence was no "note, and here it is".
            if (!isMarked && left.any { it in THINGS }) return false
            // With the request at the end the front may be anything: "Gib mir morgen eine ...".
            return isLed || isOwn || isMarked || left.none(::isFiller)
        }

        private fun trimDates() {
            if (keepsDates) return
            first = behindDate(first)
            trimDatesBehind()
        }

        private fun trimDatesBehind() {
            if (keepsDates || first > last) return
            val before = beforeDate(last)
            // "Müll rausbringen jeden Montag": half of that would be a lie.
            if (before < first || words[before].plain !in EVERY) last = before
        }

        private fun startsWith(wanted: List<String>): Boolean =
            first + wanted.size <= last && wanted.indices.all { words[first + it].plain == wanted[it] }

        private fun cut(): String? = if (first > last) null
        else sentence.substring(words[first].range.first, words[last].range.last + 1)

        /** The word behind the day and the time that begin at [at] - or [at] when none does. */
        private fun behindDate(at: Int): Int {
            var end = at
            var next = at
            var isDate = false
            while (next <= last && next >= 0 && (isDateWord(next) || words[next].plain in DATE_LINKS || isNumber(next))) {
                if (isDateWord(next)) isDate = true
                if (isDate && words[next].plain !in DATE_LINKS || isDateWord(next)) end = next + 1
                next++
            }
            return if (isDate) end else at
        }

        /** The word before the day and the time that end at [at] - or [at] when none does. */
        private fun beforeDate(at: Int): Int =
            ((first..at).firstOrNull { behindDate(it) == at + 1 } ?: return at) - 1

        private fun isNumber(at: Int) = words[at].plain.let { it.all(Char::isDigit) || AssistantTimes.isHour(it) }

        /** A word that says when by itself or by the word beside it: "8" does behind "um" only. */
        private fun isDateWord(at: Int): Boolean {
            val word = words[at].plain
            val before = words.getOrNull(at - 1)?.plain
            val behind = words.getOrNull(at + 1)?.plain
            return when {
                word.split(' ').all { it in dateWords } || word in DAY_PARTS -> true
                WRITTEN_TIME.matches(word) -> true
                word in OCLOCK || word in HALF_DAYS -> before != null && isNumber(at - 1)
                word in ONE -> before in AHEAD && behind in UNITS
                isNumber(at) -> before in CLOCK_LINKS || behind in OCLOCK || behind in HALF_DAYS || before == "halb" ||
                    behind in UNITS && before in AHEAD
                // "in 10 Minuten", "za godzinę" - and not "10 Minuten dehnen".
                word in UNITS -> before in AHEAD ||
                    before != null && (isNumber(at - 1) || before in ONE) && words.getOrNull(at - 2)?.plain in AHEAD
                word == "halb" -> behind != null && isNumber(at + 1)
                else -> false
            }
        }

        private fun asksToKeep(words: List<Word>) = words.any { isKeeping(it.plain) || it.plain in THINGS }

        private fun isFiller(word: String) = word.split(' ').all { it in FILLERS }

        private fun isKeeping(word: String) = KEEPING.any { word.startsWith(it) } || word in KEEPING_EXACT
    }

    /**
     * "Mama anzurufen" - "Mama anrufen", "Milch zu kaufen" - "Milch kaufen": the "zu" belonged to
     * the "erinnere mich daran" that is gone.
     */
    private fun infinitive(text: String): String =
        text.replace(SPLIT_INFINITIVE, "$1$2").replace(PLAIN_INFINITIVE, " $1")

    /** "die Bank anrufe" - "die Bank anrufen", once the "dass ich" before it is gone. */
    private fun toInfinitive(text: String): String = when {
        text.endsWith("ere") -> text.dropLast(2) + "rn"
        FIRST_PERSON_LE.containsMatchIn(text) -> text.dropLast(2) + "eln"
        else -> text + "n"
    }

    private fun words(list: String): Set<String> = list.split(' ', '\n').filter { it.isNotBlank() }.toSet()

    private val NOT_SPACE = Regex("""\S+""")
    private val COLON = Regex(""":(?=\s|\p{L})""")
    private val QUOTED = Regex("""[„“”"«»‚‘']([^„“”"«»]{2,})[“”"«»‘’'](?=\W|$)""")
    private val SPLIT_INFINITIVE = Regex(
        """\b(an|ab|auf|aus|ein|mit|nach|vor|zu|weg|rein|raus|runter|rauf|hin|her|zurück|um|los|fest|vorbei)zu(\p{L}+(?:en|ern|eln))$"""
    )
    private val FIRST_PERSON_LE = Regex("""[bdfgkmnpst]le$""")
    private val PLAIN_INFINITIVE = Regex("""\szu (\p{L}+(?:en|ern|eln))$""")

    /** What hangs on the content and is none of it. */
    private const val EDGES = ".,;:!?-–„“”\"«» "

    /** How many words the receiver of a message takes: "Schreib meiner Schwester Anna, dass". */
    private const val MOST_RECEIVER = 3

    /** How many words before its last a place takes: "to my shopping list". */
    private const val MOST_PLACE = 4

    /** What is done to a person, by the beginnings of the verbs. */
    private val PERSONAL = words(
        "ruf anruf anzuruf schreib schick send frag sag gratulier call phone ring text write message tell ask email " +
            "zadzwon dzwon napisz wyslij powiedz zapytaj spytaj zavol volej napis posli rekni zeptej"
    )

    /** Verbs that say by themselves that something is to be kept, by their beginnings. */
    private val KEEPING = words(
        "erinner notier schreib aufschreib aufzuschreib vormerk vermerk eintrag einzutrag vergess vergiss festhalt " +
            "remind przypomn przypomin zanotu zapisz zapisa zapomn zapamiet pripom poznamen zapis zapsa zapom " +
            "nezapom zapamat pamieta pamatova napisa napsa"
    )
    private val KEEPING_EXACT =
        words("merk merke merken denk denke trag trage note remember forget write jot ping nudge napisz napis")

    /** The verbs of telling somebody something, which name the receiver first. */
    private val TELLING = words("schreib schick sag tell write text napis")

    /** Verbs that put a thing somewhere; alone they may mean a lamp. */
    private val PUTTING = words(
        "mach mache leg lege stell stelle erstell erstelle setz setze pack packe nimm fueg fuege gib sag speicher " +
            "speichere sicher halt halte add make create put take set give schedule save store keep stick enter log " +
            "dodaj dopisz utworz stworz ustaw wpisz zrob daj pridej pripis vytvor udelej nastav uloz dej"
    )

    /** What is made, with the text following it: "Notiz Milch kaufen". */
    private val THINGS = words(
        "notiz notizen notizbuch merkzettel notizzettel memo erinnerung aufgabe aufgaben todo todos bescheid note " +
            "notes reminder task tasks notatke notatka notatki notatek notatkach przypomnienie przypomnienia zadanie " +
            "zadan znac poznamku poznamka poznamky poznamek poznamkach pripominku pripominka upominku ukol ukolu " +
            "ukoly vedet"
    ) + "to do" + "to dos"
    private val LISTS = setOf("list", "liste", "listy", "liscie", "seznam", "seznamu")

    /** Where an appointment is put: "in den Kalender", "to my calendar", "do kalendarza". */
    private val CALENDARS = words(
        "kalender terminkalender calendar diary agenda kalendarz kalendarza kalendarzu kalendar kalendare kalendari diare"
    )
    private val THING_ENDINGS = LISTS + "zettel"

    /** What an infinitive adds to a thing named before: "Neue Aufgabe anlegen". */
    private val MAKING = words(
        "anlegen erstellen hinzufuegen setzen packen speichern stellen starten einrichten machen erstellt angelegt " +
            "setzt gesetzt dodac dodal utworzyc pridat pridal vytvorit"
    )

    /** What a request says beside itself, wherever it stands. */
    private val FILLERS = words(
        "bitte mal doch noch schnell kurz kannst koenntest koennten kann du sie mich mir dir ich moechte will wuerde " +
            "gern gerne eine einen ein einer neue neuen neuer neues kurze hey hallo ok okay also aeh aehm nicht es " +
            "das die den auf da und dann please can could you would me i d t let like want to a an the new quick down " +
            "up not dont don it this self now and then again real prosze mi mnie czy mozesz chce nie nowe nowa " +
            "nowy krotka tego z ci si ti mne muzes chci nova novou novy kratkou toho prosim ne sobie"
    )

    /** What may stand before a request and would be content behind it. */
    private val OPENERS = words(
        "waere super toll nett wenn ich haette lass dich zebys abys gdybys byloby milo bylo fajn kdybys by bych " +
            "chcialbym chcialabym chtel chtela moglbys mohl bys great nice if be ll ve got s szybko szybka rychle " +
            "rychla pozwol nenech eintrag eintraege punkt wpis pozycja zaznam polozka item entry"
    ) + words(OWN_WORDS)

    /** The openers that begin what the person has to do. */
    private val OWN = words(OWN_WORDS)
    private const val OWN_WORDS =
        "muss soll darf habe hab brauche brauch have need must should musze mam potrzebuje musim potrebuju potrebuji"

    /** What stands between the request and the content. */
    private val MARKS = words(
        "an ans daran dran ueber fuer zum zur wegen dass about of for to that saying titled called o tym ze zeby " +
            "zebym abym aby abych na k"
    )
    private val CLAUSES = words("dass that ze zeby zebym abym aby abych")
    private val TITLED = listOf("mit dem titel", "with the title").map { it.split(' ') }
    private val PERSONS = words("mich mir dich dir uns me you us myself mnie ciebie mne tebe")

    private val ARTICLES = words(
        "der die das den dem ein eine einen einem einer mein meine meinen meinem meiner unser unsere unseren " +
            "the a an my our moj moja moje moim mojej muj mou"
    )

    /** "that I have to ..." - the having to is no part of the thing. */
    private val DUTY = listOf("i have to", "i need to", "i must", "i should", "musze", "musim", "mam").map { it.split(' ') }
    private val DUTY_BEHIND = words("muss soll sollte will moechte")

    /** Words for something that is still to be said. */
    private val VAGUE = words(
        "was etwas folgendes folgende idee gedanke gedanken sache diese diesen dieses bevor something anything " +
            "following idea thought thing before cos nastepujace mysl te pomysl rzecz zanim neco nasledujici " +
            "myslenku tu tuhle napad vec nez pozycje polozku bod podyktuje nadiktuju dictate"
    )

    /** What is no content either when nothing else is left. */
    private val LEFTOVERS by lazy { DATE_LINKS + MAKING + LISTS }

    /** What stands before the verb or the thing at the end: "zu erinnern", "meinen Notizen". */
    private val BEFORE_REQUEST = words("zu nicht mein meine meinen meiner")

    /** Politeness and leftovers at the end. */
    private val TAILS = words("bitte danke please thanks prosze prosim mal werden dziekuje diky und and")
    private val PARTICLES = words("auf ein an hinzu vor down")
    private val PLACES = words("auf in im ins zu zur zum als to on as do na jako w v")
    private val DAILY = words("taeglich woechentlich daily weekly codziennie denne")
    private val EVERY = words("jeden jede jedes every each kazdy kazda kazde kazdego") + DAILY

    /** Words of a day or a time only beside one: "am Montag um 8". */
    private val DATE_LINKS = words(
        "am um gegen ab bis von im in den dem der fuer nach vor at on by from the for o w we na v ve za do kolem okolo " +
            "godzinie godz spaetestens past quarter half viertel"
    )
    private val CLOCK_LINKS = words("um gegen ab bis at by o v ve na kolem okolo godzinie nach vor past")
    private val AHEAD = words("in za")
    private val OCLOCK = words("uhr oclock o\u00a0clock h hodin godzin") + "o clock"
    private val HALF_DAYS = words("am pm")
    private val UNITS = words(
        "minute minuten stunde stunden minutes hour hours minut minuty minute hodinu hodiny godzine godziny woche wochen week weeks"
    )
    private val DAY_PARTS = words(
        "frueh morgens vormittag vormittags mittag mittags nachmittag nachmittags abend abends nachts " +
            "morning afternoon evening night noon tonight midnight rano wieczorem poludnie poludniu " +
            "vecer odpoledne dopoledne poledne " +
            // Not said when, but no part of the thing either.
            "nachher spaeter later pozniej pozdeji"
    )
    private val ONE = words("einer eine einem an a dwie dve")

    /** "8:30", "8.30", "12.09.", "8pm" once their marks have become spaces. */
    private val WRITTEN_TIME = Regex("""\d{1,2} \d{2}(?: \d{2,4})?|\d{4} \d{2} \d{2}|\d{1,2} ?(?:am|pm|uhr)""")
}
