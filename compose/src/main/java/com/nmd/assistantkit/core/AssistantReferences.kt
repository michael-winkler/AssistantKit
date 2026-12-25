package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantReferences.normalized


/** Closed conversational references. Unknown words leave the sentence to normal understanding. */
object AssistantReferences {

    /** The whole input asks to see the last answer again ("nochmal", "repeat that"). */
    fun repeats(text: String): Boolean = normalized(text) in REPEAT

    /**
     * The whole input asks to take back what was done: "mach das rückgängig", "nimm das wieder zurück",
     * "undo that", "cofnij to", "vrať to". Whoever asks whether that can be done, or not to do it, does not.
     *
     * @param named the words that name what was done, normalised: "mach **die Notiz** rückgängig".
     */
    internal fun undoes(text: String, named: Set<String> = emptySet()): Boolean = AssistantEngine.tokenize(text).let { said ->
        val around = AROUND_UNDO + named
        !NOT_UNDOING.containsMatchIn(said.joinToString(" ")) &&
            (said.any { it in UNDOING } && said.all { it in UNDOING || it in around } || isMadeOf(said, UNDOING_PAIRS, around))
    }

    /**
     * The whole input regrets what was done a moment ago: "ach nee, doch nicht", "das war ein Versehen", "lösch
     * das wieder", "scratch that". Said any later, that is about something else.
     *
     * @param made the words that name what was made, normalised: "lösch **die Notiz** wieder". `null` where nothing
     * was: after a deletion, deleting is not what takes it back.
     */
    internal fun regrets(text: String, made: Set<String>? = emptySet()): Boolean = AssistantEngine.tokenize(text).let { said ->
        isRefusal(said) && said.indices.any { from -> (from + 1..said.size).any { said.subList(from, it).joinToString(" ") in REGRETTING } } ||
            made != null && isMadeOf(said, DELETING, AROUND_UNDO + made)
    }

    /** Whether [said] is one of [pairs], in any order, with nothing but [around] beside it. */
    private fun isMadeOf(said: List<String>, pairs: List<Set<String>>, around: Set<String>): Boolean =
        pairs.any { pair -> said.containsAll(pair) && said.all { it in pair || it in around } }

    /** The whole input asks for one step back ("zurück", "go back"). */
    fun goesBack(text: String): Boolean = normalized(text) in BACK

    /**
     * The whole input is an agreement ("ja", "passt", "yes please") - a complete phrase, never a
     * sentence that merely begins with "ja".
     */
    fun confirms(text: String): Boolean = normalized(text) in CONFIRM

    /**
     * The same in whatever words: "ja, passt so", "jo, mach das", "looks good", "ano, ulož to". Only
     * for a question that waits for a yes - anywhere else "super, danke" agrees to nothing.
     *
     * A friendly no stays one, however kind its words are: "schon gut", "no, all good", "nein, passt so".
     * After it nothing may be deleted.
     */
    internal fun agrees(text: String): Boolean = YES_SIGNS.matches(text) || confirms(text) || !refuses(text) && !declines(text) && AssistantEngine.tokenize(text).let { said ->
        // "No jasne" and "no jo" are a yes, and "no, okay" may be either.
        said.any { it in AGREEING } && said.all { it in AGREEING || it in AROUND_YES } && (said.first() != "no" || said.any { it in SLAVIC_YES })
    }

    /** "Alles gut", "passt schon": nothing has to be done. Only where a yes or a no is waited for - it may be a text as well. */
    internal fun declines(text: String): Boolean = AssistantEngine.tokenize(text).joinToString(" ") in DECLINING

    /** What a yes is followed by: "ja und zeig mir die Kontakte" - "zeig mir die Kontakte". */
    internal fun behindYes(text: String): String? = YES_AND.find(text)
        ?.takeIf { agrees(it.groupValues[1]) }?.groupValues?.get(2)?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * What is wanted instead of going on: "vergiss es, zeig mir die Kontakte" - "zeig mir die Kontakte".
     * A mere "nein" in front calls nothing off, it may be about the answer before.
     */
    internal fun behindRefusal(text: String): String? {
        val words = text.trim().split(SPACE)
        return (MOST_REFUSAL downTo 1).firstNotNullOfOrNull { size ->
            val plain = words.take(size).map { normalized(it) }
            words.drop(size).joinToString(" ").takeIf {
                it.isNotBlank() && plain.any { word -> word !in TAKING_BACK } && isRefusal(plain.flatMap { word -> word.split(' ') }.filter(String::isNotEmpty))
            }
        }?.let { rest -> rest.split(SPACE).dropWhile { normalized(it) in OR_RATHER }.filter { normalized(it) !in RATHER }.joinToString(" ") }?.takeIf { it.isNotBlank() }
    }

    /**
     * The other kind of thing somebody wanted: the "Erinnerung" of "nein, als Erinnerung", "ich wollte
     * doch eine Erinnerung", "mach lieber eine Erinnerung draus" - or `null` where more is said than that.
     */
    internal fun otherKind(text: String): String? {
        val words = AssistantEngine.tokenize(text)
        if (words.none { it in TURNING }) return null
        return words.filter { it !in TURNING && it !in AROUND_KIND && it !in TAKING_BACK }.singleOrNull()
    }

    /**
     * What is said in place of something before: the "Freitag" of "nein, lieber Freitag" and of "ja,
     * aber Freitag" - or `null` where nothing is taken back.
     */
    internal fun instead(text: String): String? {
        val words = text.trim().split(SPACE)
        val plain = words.map { normalized(it) }
        val yes = plain.takeWhile { it !in BUT && (it in AGREEING || it in AROUND_YES) }.size
        val from = if (yes > 0 && plain.getOrNull(yes) in BUT && plain.take(yes).any { it in AGREEING }) yes + 1 else 0
        val behind = from + plain.drop(from).takeWhile { it in TAKING_BACK }.size
        if (behind == 0) return correction(text)
        return words.drop(behind).joinToString(" ").takeIf { it.isNotBlank() }
            // "Ich meine", "I meant" behind the "no".
            ?.let { correction(it) ?: it }
    }

    /** The whole input is a refusal ("nein", "abbrechen", "never mind"), or several ("ach nein, vergiss es"). */
    fun cancels(text: String): Boolean {
        if (normalized(text) in CANCEL) return true
        val parts = text.split(',', '.', '!').map { normalized(it) }.filter { it.isNotEmpty() }
        val said = parts.filter { "$it " !in SIGHS }.map { SIGHS.fold(it, String::removePrefix) }
        // "Oh nein!" is a shock, and "oh, vergiss es" is none.
        return parts.size > 1 && said.all { it in CANCEL || it in PLAIN_NO } && (said.size > 1 || said.any { it !in PLAIN_NO })
    }

    /** Whether [text] says that there is nothing more to come: "das war's", "that's all". */
    internal fun isEnough(text: String): Boolean = AssistantEngine.tokenize(text).filter { it !in AROUND_NO }.joinToString(" ") in ENOUGH

    /**
     * The same in whatever words: "ach nee, doch nicht", "lass gut sein, danke", "brauch ich nicht mehr".
     * Only where something waits for an answer - a timer that is told "stopp" calls nothing off.
     */
    internal fun refuses(text: String): Boolean = NO_SIGNS.matches(text) || cancels(text) || AssistantEngine.tokenize(text).let { isRefusal(it) || isKindNo(it) }

    /** Whether [words] are refusals from one end to the other, with nothing but [AROUND_NO] between them. */
    private fun isRefusal(words: List<String>, isRefused: Boolean = false): Boolean {
        if (words.isEmpty()) return isRefused
        return (minOf(MOST_REFUSAL, words.size) downTo 1).any { size ->
            words.take(size).joinToString(" ").let { it in CANCEL || it in REFUSING } && isRefusal(words.drop(size), isRefused = true)
        } || words.first() in AROUND_NO && isRefusal(words.drop(1), isRefused)
    }

    /** Refers only to a place offered by the last visible answer. */
    fun asksLocation(text: String): Boolean = AssistantEngine.tokenize(text).let { said ->
        (if (said.firstOrNull() in AND) said.drop(1) else said).dropLastWhile { it in IN_PASSING }.joinToString(" ") in LOCATION
    }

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

    /** What refuses only as an answer - see [refuses]. */
    private val REFUSING = setOf(
        "nee", "noe", "nope", "abbruch", "brich ab", "hat sich erledigt", "das hat sich erledigt", "lieber nicht", "lass das", "lass sein",
        "lass es sein", "gut sein lassen", "nicht speichern", "nicht eintragen", "nicht senden", "mach das nicht", "brauch ich nicht",
        "brauch ich nicht mehr", "brauch ich doch nicht", "brauche ich nicht", "brauche ich nicht mehr", "brauche ich doch nicht", "ist egal",
        "lass mal gut sein", "nicht noetig", "nicht mehr noetig", "kein bedarf", "vergiss das", "vergiss es einfach", "hoer auf", "war ein versehen",
        "das war ein versehen", "brich das ab", "brich es ab", "habs mir anders ueberlegt", "ich habs mir anders ueberlegt",
        "ich habe es mir anders ueberlegt", "ich hab es mir anders ueberlegt", "changed my mind", "i changed my mind", "i ve changed my mind", "call it off",
        "cancel this", "rozmyslilem sie", "rozmyslilam sie", "rozmyslel jsem si to", "rozmyslela jsem si to", "forget about it", "forget that", "scratch that", "drop it", "not needed", "no need", "zapomnij", "zapomen",
        "stopp", "don t", "dont", "don t do it", "do not", "cancel that", "cancel it", "not now", "nie trzeba", "jednak nie", "to nic", "zostaw to",
        "radsi ne", "radeji ne", "neni treba", "zrus to"
    ).normalizedWords()
    /** What says by itself that something is to be as it was ... */
    private val UNDOING = (
        "rueckgaengig ungeschehen widerrufen widerrufe widerruf ruecknehmen zuruecknehmen zuruecknimmst wiederherstellen undo undone revert unsend " +
            "restore cofnij cofnac cofniesz cofnijcie wycofaj wycofac odkrec przywroc przywrocic vrat vratit vratis odvolej obnov obnovit"
        ).split(' ').toSet()

    /** ... what does so only together ... */
    private val UNDOING_PAIRS = pairs(
        "nimm zurueck, nimmst zurueck, nehmen zurueck, nehme zurueck, hol zurueck, stell her, stelle her, take back, put back, bring back, " +
            "vezmi zpet, vzit zpet, dej zpatky, vezmi zpatky"
    )

    /** ... and what does so only right after it was done: later "lösch das" may be about anything. */
    private val DELETING = pairs(
        "mach weg, tu weg, nimm raus, loesch wieder, loesche wieder, streich wieder, entferne wieder, loesch das, loesche das, loesch ihn, loesch sie, loesch es, " +
            "delete that, delete it, delete this, remove that, remove it, remove this, scrap that, " +
            "usun to, usun ja, usun go, skasuj to, skasuj ja, skasuj go, wyrzuc to, smaz to, smaz ho, smaz ji, vymaz to, vymaz ho, vymaz ji, odstran to"
    )

    private fun pairs(list: String): List<Set<String>> = list.split(", ").map { it.split(' ').toSet() }

    /** ... and what is said around it. */
    private val AROUND_UNDO = (
        "das es ihn sie den die dies dieses der wieder bitte mal doch ach och oh nein nee noe ne ups hoppla sorry ich habe hab mich kannst koenntest du mach machen mache " +
            "gleich schnell sofort jetzt war falsch ein eine fehler versehen aus noch letzte letzten letztes aktion eintrag eingabe aenderung schritt eben gerade und so nochmal " +
            "wollte nicht gar was moment halt stopp alles auch davor " +
            "that this it them the last action one please can could you would oops no wait actually my mistake just was a an i didn t mean to do did what again thing entry change step wrong " +
            "all everything too as well before " +
            "to ostatnia ostatnie ostatni akcje wpis zmiane prosze nie jednak czekaj moj moja blad pomylka mozesz bylo byla przez ja chce chcialem chcialam chwila wszystko tez " +
            "zase zpet zpatky prosim posledni akci zaznam zmenu pockej omyl omylem byl muzes jeste chci chtel chtela spatne vsechno taky"
        ).split(' ').toSet()

    /** "Mach das nicht rückgängig", "can I undo that?". */
    private val NOT_UNDOING = Regex("""\bnicht (?:wieder |mehr |noch |gleich )?(?:rueckgaengig|ungeschehen|widerruf\w*|\w*zurueck\w*)\b|\b(?:can|could|do|did) i\b""")

    /** The refusals that make sense after it is done: "nein" and "schon gut" are not among them. */
    private val REGRETTING = setOf(
        "doch nicht", "lieber nicht", "vergiss es", "vergiss das", "vergiss es einfach", "abbrechen", "abbruch", "brich ab", "brich das ab", "brich es ab", "brauch ich doch nicht",
        "brauche ich doch nicht", "habs mir anders ueberlegt", "ich habs mir anders ueberlegt", "ich habe es mir anders ueberlegt", "ich hab es mir anders ueberlegt",
        "war ein versehen", "das war ein versehen", "never mind", "nevermind", "forget it", "forget that", "forget about it", "scratch that", "call it off", "drop it",
        "cancel", "cancel this", "cancel that", "cancel it", "changed my mind", "i changed my mind", "i ve changed my mind", "anuluj", "jednak nie", "zapomnij", "zapomnij o tym",
        "rozmyslilem sie", "rozmyslilam sie", "zrusit", "zrus to", "zapomen", "zapomen na to", "radsi ne", "radeji ne", "rozmyslel jsem si to", "rozmyslela jsem si to"
    ).normalizedWords()
    private val RATHER = setOf("lieber", "stattdessen", "rather", "instead", "raczej", "radsi", "radeji")
    private val OR_RATHER = RATHER + setOf("und", "sondern", "dann", "and", "then", "i", "a", "potem", "pak")

    /** What says that something is to become something else ... */
    private val TURNING = (
        "als wollte wollten meine meinte lieber eher sondern stattdessen draus daraus as wanted meant rather instead into " +
            "jako chcialem chcialam raczej zamiast chtel chtela radsi radeji misto"
        ).split(' ').toSet()

    /** ... and what stands beside it without saying what. */
    private val AROUND_KIND = (
        "ich wir mir mich es das den die der ein eine einen einer mach mache machen bitte aber nur kein keine keinen " +
            "da dafuer schreib schreibe trag trage leg lege erstelle erstell an i it that a an the make turn please but not just me my to ja mi z tego zrob prosze ale nie bylo to z toho udelej prosim chci"
        ).split(' ').toSet()
    private val ENOUGH = setOf(
        "das wars", "das war s", "das war alles", "das ist alles", "mehr nicht", "sonst nichts", "nichts weiter", "that s all", "thats all", "that s it", "thats it",
        "that is all", "that ll be all", "nothing else", "wszystko", "to wszystko", "nic wiecej", "to je vsechno", "je vsechno", "to je vse", "nic vic", "nic dalsiho"
    )
    private val SIGHS = listOf("ach ", "och ", "oh ", "na ")
    private val PLAIN_NO = setOf("nein", "nee", "noe", "ne", "no", "nope", "nie")
    private val SPACE = Regex("""\s+""")

    /** How many words the longest refusal takes: "ich hab es mir anders überlegt". */
    private const val MOST_REFUSAL = 6

    /** What is said beside a refusal and refuses nothing itself. */
    private val AROUND_NO = setOf(
        "ach", "och", "oh", "ah", "hm", "na", "danke", "bitte", "dann", "jetzt", "einfach", "lieber", "wieder", "sorry", "thanks", "thank", "you", "please",
        "well", "ok", "okay", "doch", "eigentlich", "actually", "dzieki", "dziekuje", "prosze", "to", "diky", "dekuji", "prosim", "tak"
    )

    private val DECLINING = setOf("alles gut", "passt schon", "schon ok", "schon okay", "ist schon gut", "ist schon ok", "ist schon okay", "all good", "it s all good")

    /** A no with something kind behind it: "nein, alles gut", "no, that's fine", "nie, wszystko dobrze". */
    private fun isKindNo(words: List<String>): Boolean {
        val behind = words.dropWhile { it in AROUND_NO }
        if (behind.firstOrNull() !in NO || behind.drop(1).none { it in KIND } || behind.drop(1).any { it !in KIND && it !in AROUND_YES }) return false
        // The Polish and the Czech "no" is what "na" is in German.
        return behind.first() != "no" || behind.none { it in SLAVIC_YES } && behind.any { it in ENGLISH }
    }

    private val NO = setOf("nein", "nee", "noe", "no", "nope", "nie", "ne")
    private val KIND = "gut passt super prima ok okay oke ordnung fine good great cool right thanks danke dobrze dobra dobre dobry fajn swietnie dzieki diky".split(' ').toSet()
    private val ENGLISH = "it that this s is all thanks thank good fine great right".split(' ').toSet()

    /** What agrees by itself: a yes, a word of praise, an order to go on. */
    private val AGREEING = (
        "ja jo jep jepp jap jup jawohl jawoll jou jaja einverstanden ordnung klar genau passt perfekt super prima top gut okay ok oke richtig stimmt korrekt exakt absolut unbedingt gerne " +
            "gern sicher bestaetige bestaetigt fertig mach machs trag speicher speichere speichern sichern senden sende schick abschicken absenden eintragen anlegen erstelle " +
            "erstell los weiter " +
            "yes yeah yep yup sure correct right perfect great fine good cool confirm confirmed exactly absolutely save send submit do go proceed " +
            "tak jasne pewnie dobrze dobra zgadza zapisz wyslij dodaj zrob potwierdzam swietnie idealnie " +
            "ano jo jasne dobre spravne presne souhlasi plati uloz posli pridej udelej potvrzuji skvele"
        ).split(' ').toSet()
    private val SLAVIC_YES = "tak jasne pewnie dobrze dobra zgadza zapisz wyslij dodaj zrob swietnie idealnie ano jo dobre spravne presne plati uloz posli pridej udelej".split(' ').toSet()

    /** What stands around it. */
    private val AROUND_YES = (
        "das es ihn sie so wir machen in bitte danke mal dann ein ab an auf ist sieht aus alles na aber doch ruhig jetzt nun sehr ganz schon mir fuer mich dir hoert sich klingt " +
            "it that this one s is looks look sounds sound all please thanks thank you now ahead me for just way the so ll be " +
            "jest to wszystko prosze dzieki sie teraz no " +
            "je ono vsechno prosim diky tedy ted"
        ).split(' ').toSet()

    /** An answer that is only a sign, as often as somebody likes and in whatever colour of skin: 👍, ✅, 👎. */
    private val YES_SIGNS = signs("👍 👌 🆗 ✅ ✔ ☑ 💯")
    private val NO_SIGNS = signs("👎 ❌ ✖ 🚫 ⛔ 🙅")
    private fun signs(all: String) = Regex("""\s*(?:(?:${all.replace(' ', '|')})(?:\uFE0F|[\x{1F3FB}-\x{1F3FF}]|\u200D[♂♀])*\s*)+""")
    private val BUT = setOf("aber", "allerdings", "nur", "bloss", "but", "only", "just", "except", "ale", "tylko", "jen", "akorat")

    /** What begins another answer than the one before: "nee, doch lieber ...", "actually, no, ...". */
    private val TAKING_BACK = (
        "ach och oh nein nee noe ne no nope nie jednak raczej vlastne radsi radeji lieber eher doch eigentlich quatsch sorry moment warte halt besser " +
            "wait actually rather instead czekaj pockej lepiej"
        ).split(' ').toSet()
    private val YES_AND = Regex(
        """^\s*(.+?)[,.]?\s+(?:und dann|und danach|und|and then|and|a potem|i potem|i|a pak|a)\s+(.+)$""", RegexOption.IGNORE_CASE
    )
    private val AND = setOf("und", "and", "i", "a")
    private val IN_PASSING = setOf("eigentlich", "denn", "genau", "nochmal", "exactly", "again", "dokladnie", "presne")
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