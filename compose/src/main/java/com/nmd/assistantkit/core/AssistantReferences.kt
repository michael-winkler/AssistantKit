package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantReferences.normalized


/** Closed conversational references. Unknown words leave the sentence to normal understanding. */
object AssistantReferences {

    /** The whole input asks to see the last answer again ("nochmal", "repeat that"). */
    fun repeats(text: String): Boolean = normalized(text) in REPEAT

    /** The whole input asks for one step back ("zurück", "go back"). */
    fun goesBack(text: String): Boolean = normalized(text) in BACK

    /**
     * The whole input is an agreement ("ja", "passt", "yes please") - a complete phrase, never a
     * sentence that merely begins with "ja".
     */
    fun confirms(text: String): Boolean = normalized(text) in CONFIRM

    /** The whole input is a refusal ("nein", "abbrechen", "never mind"), or several ("ach nein, vergiss es"). */
    fun cancels(text: String): Boolean = normalized(text) in CANCEL ||
        text.split(',', '.', '!').map { normalized(it) }.filter { it.isNotEmpty() }
            .let { said -> said.size > 1 && said.all { it.removePrefix(SIGH) in CANCEL } }

    /** Refers only to a place offered by the last visible answer. */
    fun asksLocation(text: String): Boolean = normalized(text) in LOCATION

    /** Requests only an explicit open action shown in the last visible answer. */
    fun opensReference(text: String): Boolean = normalized(text) in OPEN_REFERENCE

    /** `-1` for "den davor", `1` for "den danach" - a step from the row shown last; else `null`. */
    fun offset(text: String): Int? = when (normalized(text)) {
        "den davor", "das davor", "und den davor", "the previous one", "poprzedni", "predchozi", "předchozí" -> -1
        "den danach", "das danach", "und den danach", "the next one", "nastepny", "następny", "dalsi", "další" -> 1
        else -> null
    }

    /**
     * How many steps on a continuation asks for - "Und danach?" one, "und danach und danach" two.
     *
     * Read by an answer that lists things in order (the next holiday): the follow-up keeps the
     * earlier sentence and adds its own words, so each further "danach" is one more step.
     */
    fun later(text: String): Int = AssistantEngine.tokenize(text).count { it in LATER }

    /** Whether the word is one of the continuation words of [later]. */
    internal fun isLater(word: String): Boolean = word in LATER

    /** The replacement after an explicit correction marker, without treating bare no as a value. */
    fun correction(text: String): String? {
        val words = text.trim().split(Regex("\\s+"))
        val prefix = CORRECTIONS.firstOrNull { marker ->
            words.take(marker.size).map { normalized(it) } == marker.map { normalized(it) }
        } ?: return null
        return words.drop(prefix.size).joinToString(" ").takeIf { it.isNotBlank() }
    }

    /** Zero-based position in exactly the list shown, never a backend id or an arbitrary action. */
    fun position(text: String, size: Int): Int? {
        if (size <= 0) return null
        if (Regex("(^|\\s)[−-]\\s*\\d").containsMatchIn(text)) return null
        val selector = selector(text) ?: return null
        val position = when {
            selector in LAST -> size - 1
            else -> ORDINALS.indexOfFirst { selector in it }.takeIf { it >= 0 }
                ?: selector.toIntOrNull()?.minus(1)
        }
        return position?.takeIf { it in 0 until size }
    }

    /**
     * The one row a reference names by what it says - "den vom Montag", "den offenen", "die mit
     * Gleitzeit" - or `null` when the input is no such reference.
     *
     * **Only a reference, never a sentence.** It has to begin with an article or a correction
     * ("den", "die", "the one", "nein, den …") and keep at most [MAX_ATTRIBUTES] words besides;
     * "Urlaub vom Montag" with a list on screen is a request and goes on to the matcher.
     *
     * **Every word has to be in the row.** A weekday is in a row that names it or carries a date
     * that falls on it; any other word is in a row that has it - or the same word with another
     * ending ("offenen", "offen"). Exactly one row has to match: with two it is [AMBIGUOUS], and
     * the conversation says it cannot tell rather than choosing.
     *
     * @param rows the visible text of each row (label, value, note), in shown order.
     * @return the zero-based row, [AMBIGUOUS], [NONE] when it names something no row carries, or
     * `null` when the input is no attribute reference at all.
     */
    fun attribute(text: String, rows: List<String>, today: java.time.LocalDate): Int? {
        val matching = attributeMatches(text, rows, today) ?: return null
        return when (matching.size) {
            0 -> NONE
            1 -> matching.single()
            else -> AMBIGUOUS
        }
    }

    /**
     * Every row an attribute reference fits, in shown order - so that two fitting rows can be
     * offered to choose from instead of only being refused.
     *
     * @return the zero-based rows (empty when none fits), or `null` when the input is no attribute
     * reference at all - the same rules as [attribute].
     */
    fun attributeMatches(text: String, rows: List<String>, today: java.time.LocalDate): List<Int>? {
        val all = AssistantEngine.tokenize(correction(text) ?: text)
        if (all.isEmpty() || all.first() !in ARTICLES && correction(text) == null) return null
        val words = all.filterNot { it in FILLER || it in ARTICLES || it in LINKS }
        if (words.isEmpty() || words.size > MAX_ATTRIBUTES) return null
        if (words.any { it.all(Char::isDigit) || it in LAST || ORDINALS.any { o -> it in o } }) return null

        return rows.indices.filter { index ->
            val tokens = AssistantEngine.tokenize(rows[index])
            words.all { word -> carries(word, tokens, rows[index], today) }
        }
    }

    /** "Den anderen" - the other of two. */
    fun other(text: String): Boolean = AssistantEngine.tokenize(correction(text) ?: text)
        .filterNot { it in FILLER || it in ARTICLES }.singleOrNull() in OTHER

    private fun carries(word: String, tokens: List<String>, row: String, today: java.time.LocalDate): Boolean {
        WEEKDAYS[word]?.let { day ->
            return tokens.any { WEEKDAYS[it] == day || ABBREVIATIONS[it] == day } ||
                    DATE.findAll(row).any { match ->
                        val (d, m, y) = match.destructured
                        val year = y.takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
                            ?: today.year
                        runCatching { java.time.LocalDate.of(year, m.toInt(), d.toInt()).dayOfWeek }
                            .getOrNull() == day
                    }
        }
        return tokens.any { token ->
            token == word || minOf(token.length, word.length) >= MIN_STEM &&
                    token.commonPrefixWith(word).length >= maxOf(token.length, word.length) - ENDING
        }
    }

    /** No row carries what the reference names. */
    const val NONE = -1

    /** More than one row carries it. */
    const val AMBIGUOUS = -2

    private const val MAX_ATTRIBUTES = 3
    private const val MIN_STEM = 4

    /** The longest ending two forms of one word differ by - "offen", "offenen". */
    private const val ENDING = 3

    private val DATE = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{2,4})?""")

    /** Whether the input names a position at all (number, ordinal, "letzte"), in range or not. */
    fun isPosition(text: String): Boolean = selector(text)?.let { token ->
        token.all(Char::isDigit) || token in LAST || ORDINALS.any { token in it }
    } == true

    private fun selector(text: String): String? = AssistantEngine.tokenize(correction(text) ?: text)
        .filterNot { it in FILLER }.singleOrNull()

    private fun normalized(text: String) = AssistantEngine.tokenize(text).joinToString(" ")

    /** The list as the input is compared: accents dropped, umlauts spelled out (see [normalized]). */
    private fun Set<String>.normalizedWords(): Set<String> = map { normalized(it) }.toSet()

    private val LATER = setOf(
        "danach", "darauf", "anschliessend", "uebernaechste", "uebernaechster",
        "afterwards", "after that", "potem", "nastepnie", "pak", "potom"
    ).normalizedWords()
    private val REPEAT = setOf(
        "nochmal", "noch einmal", "wiederhole das", "wiederhole die antwort", "zeig das nochmal",
        "repeat", "repeat that", "show that again", "powtorz", "powtórz", "pokaz ponownie",
        "zopakuj", "znovu"
    ).normalizedWords()
    private val BACK =
        setOf("zurueck", "einen schritt zurueck", "back", "go back", "wstecz", "zpet", "zpět")
            .normalizedWords()
    private val CONFIRM = setOf(
        "ja",
        "ja bitte",
        "doch",
        "ok",
        "okay",
        "passt",
        "genau",
        "speichern",
        "senden",
        "yes",
        "yes please",
        "confirm",
        "tak",
        "tak prosze",
        "tak proszę",
        "ano",
        "ano prosim",
        "ano prosím"
    ).normalizedWords()
    private val CANCEL = setOf(
        "nein",
        "abbrechen",
        "doch nicht",
        "vergiss es",
        "lass es",
        "lass mal",
        "lass gut sein",
        "schon gut",
        "never mind",
        "nevermind",
        "forget it",
        "leave it",
        "zapomnij o tym",
        "niewazne",
        "daj spokoj",
        "zapomen na to",
        "nech to byt",
        "nevadi",
        "stop",
        "no",
        "cancel",
        "nie",
        "anuluj",
        "ne",
        "zrusit",
        "zrušit"
    ).normalizedWords()
    private const val SIGH = "ach "
    private val LOCATION = setOf(
        "wo finde ich das", "wo finde ich es", "wo ist das", "wo kann ich das finden",
        "where can i find that", "where do i find it", "where is that",
        "gdzie to znajde", "gdzie to znajdę", "gdzie to jest",
        "kde to najdu", "kde to je"
    ).normalizedWords()
    private val OPEN_REFERENCE = setOf(
        "oeffne das", "oeffne es", "mach das auf", "oeffne den bereich",
        "open that", "open it", "open this",
        "otworz to", "otwórz to", "otworz ten obszar", "otwórz ten obszar",
        "otevri to", "otevři to", "otevri tuto oblast", "otevři tuto oblast"
    ).normalizedWords()
    private val CORRECTIONS = listOf(
        listOf("nein", "ich", "meinte"),
        listOf("nein", "ich", "meine"),
        listOf("ich", "meinte"),
        listOf("ich", "meine"),
        listOf("nein"),
        listOf("no", "i", "meant"),
        listOf("no", "i", "mean"),
        listOf("i", "meant"),
        listOf("i", "mean"),
        listOf("no"),
        listOf("nie", "chodziło", "mi", "o"),
        listOf("chodziło", "mi", "o"),
        listOf("nie", "chodzi", "o"),
        listOf("nie"),
        listOf("ne", "měl", "jsem", "na", "mysli"),
        listOf("ne", "měla", "jsem", "na", "mysli"),
        listOf("měl", "jsem", "na", "mysli"),
        listOf("měla", "jsem", "na", "mysli"),
        listOf("ne", "myslim"),
        listOf("ne", "myslím"),
        listOf("ne")
    )
    private val FILLER = setOf(
        "der", "die", "das", "den", "dem", "bitte", "eintrag", "ergebnis", "option", "vorschlag",
        "zeige", "zeig", "mir", "oeffne", "nummer", "nr", "nehme", "nimm", "ich", "meine",
        "the", "one", "please", "show", "me", "open", "entry", "result", "number",
        "ten", "ta", "to", "prosze", "proszę", "pozycja", "numer",
        "prosim", "prosím", "polozka", "položka", "cislo", "číslo"
    ).normalizedWords()
    private val ARTICLES = setOf(
        "der", "die", "das", "den", "dem", "the", "that", "ten", "ta", "to", "tamten", "tamta",
        "tu", "tento", "tuto"
    ).normalizedWords()

    /** The small words between article and attribute: "den **vom** Montag", "die **mit** …". */
    private val LINKS = setOf(
        "vom", "von", "mit", "am", "fuer", "für", "one", "from", "with", "on", "for", "of",
        "z", "ze", "od", "w", "we", "s", "se", "na", "v", "ve", "pro", "dla"
    ).normalizedWords()

    private val OTHER = setOf(
        "anderen", "andere", "anderes", "other", "inny", "inna", "inne", "jiny", "jiný", "jinou", "druhy"
    ).normalizedWords()

    private val WEEKDAYS: Map<String, java.time.DayOfWeek> = listOf(
        listOf("montag", "monday", "poniedzialek", "poniedziałek", "pondeli", "pondělí"),
        listOf("dienstag", "tuesday", "wtorek", "utery", "úterý"),
        listOf("mittwoch", "wednesday", "sroda", "środa", "streda", "středa"),
        listOf("donnerstag", "thursday", "czwartek", "ctvrtek", "čtvrtek"),
        listOf("freitag", "friday", "piatek", "piątek", "patek", "pátek"),
        listOf("samstag", "sonnabend", "saturday", "sobota"),
        listOf("sonntag", "sunday", "niedziela", "nedele", "neděle")
    ).flatMapIndexed { at, names ->
        names.map { normalized(it) to java.time.DayOfWeek.of(at + 1) }
    }.toMap()

    /** How a weekday is written in a row - "Mo, 14.09.". */
    private val ABBREVIATIONS: Map<String, java.time.DayOfWeek> = listOf(
        listOf("mo", "mon", "pon", "po"), listOf("di", "tue", "wt", "ut"), listOf("mi", "wed", "sr", "st"),
        listOf("do", "thu", "czw", "ct"), listOf("fr", "fri", "pt", "pa"), listOf("sa", "sat", "sob"),
        listOf("so", "su", "sun", "nd", "ne")
    ).flatMapIndexed { at, names -> names.map { it to java.time.DayOfWeek.of(at + 1) } }
        .groupBy({ it.first }, { it.second }).filterValues { it.size == 1 }.mapValues { it.value.single() }

    private val LAST =
        setOf("letzte", "letzten", "letztes", "last", "ostatni", "ostatnia", "posledni", "poslední")
            .normalizedWords()
    private val ORDINALS = listOf(
        setOf("erste", "ersten", "erstes", "first", "pierwszy", "pierwsza", "prvni", "první"),
        setOf("zweite", "zweiten", "zweites", "second", "drugi", "druga", "druhy", "druhý"),
        setOf("dritte", "dritten", "drittes", "third", "trzeci", "trzecia", "treti", "třetí"),
        setOf("vierte", "vierten", "viertes", "fourth", "czwarty", "ctvrty", "čtvrtý"),
        setOf("fuenfte", "fuenften", "fuenftes", "fifth", "piaty", "piąty", "paty", "pátý")
    ).map { it.normalizedWords() }
}