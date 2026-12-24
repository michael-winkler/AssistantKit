package com.nmd.assistantkit.core

/**
 * The short names of the days: "Fr 14 Uhr Zahnarzt", "sat 10am car wash", "dentysta w pt o 15", "ve čt v 17:30".
 *
 * **Why the words around it decide.** Nearly each of them is a word of its own in one of the four languages: "do" is a
 * Thursday, an order and "until", "so" a Sunday, a Saturday and "so", "tue" and "sat" are what somebody does, and "mi" is
 * "me". So one is a day only where a time stands behind it, a word in front of it that days are said with, or another
 * short name beside it. "Sun cream" and "Mon Chéri" are bought, and "I am so tired" is no Sunday.
 */
internal object AssistantShortDays {

    /**
     * @property range where it stands.
     * @property word the short name as [AssistantDates.normalize] writes it.
     * @property day the whole name, written the same way.
     */
    class Found(val range: IntRange, val word: String, val day: String, internal val language: Language)

    /** [text] with the whole names in the place of the short ones: "Mo-Fr um 7" - "montag bis freitag um 7". */
    fun spelledOut(text: String): String {
        val found = of(text)
        return found.indices.reversed().fold(text) { left, at ->
            val (day, next) = found[at] to found.getOrNull(at + 1)
            val dash = next?.let { DASH.matchEntire(text.substring(day.range.last + 1, it.range.first)) } ?: return@fold left.replaceRange(day.range, day.day)
            left.replaceRange(day.range.first..day.range.last + dash.value.length, "${day.day} ${day.language.until} ")
        }
    }

    /** Whether [text] is one word that may be the short name of a day, and nothing says whether it is. */
    fun isOnlyOne(text: String): Boolean = ANY.matchEntire(text.trim().trimEnd('.')) != null

    fun of(text: String): List<Found> {
        val words = ANY.findAll(text).map { Word(it.range, AssistantDates.normalize(it.value), it.value, text) }.toList()
        if (words.isEmpty()) return emptyList()
        val sure = words.associateWith { word -> LANGUAGES.firstOrNull { word.plain in it.days && it.isDay(word) } }.toMutableMap()
        // "Mo, Mi und Fr um sieben", "tue/thu", "po–pá": one says of the next what it is.
        repeat(words.size) {
            words.zipWithNext().forEach { (first, second) ->
                val language = LANGUAGES.firstOrNull { it.joins(first, second, sure[first] == it || sure[second] == it) } ?: return@forEach
                sure[first] = language
                sure[second] = language
            }
        }
        return words.mapNotNull { word -> sure[word]?.let { Found(word.range, word.plain, it.days.getValue(word.plain), it) } }
    }

    /** A word that may be the short name of a day, and the sentence it stands in. */
    internal class Word(val range: IntRange, val plain: String, val written: String, val text: String) {
        val before = text.substring(0, range.first)
        val isCapital get() = written[0].isUpperCase() && written.drop(1).none(Char::isUpperCase)
        fun leads(shape: Regex) = shape.containsMatchIn(before)
        fun isBefore(shape: Regex) = shape.matchesAt(text, range.last + 1)
    }

    /**
     * How a language writes its days in short.
     *
     * @property days the short names and the whole ones.
     * @property until the word between the first day of a stretch and its last.
     * @property joining what stands between two of them.
     * @property isDay whether a word is one by what stands around it.
     */
    internal class Language(val days: Map<String, String>, val until: String, private val joining: Regex, val isDay: (Word) -> Boolean) {

        /** Whether [first] and [second] are two days of it that are said together. */
        fun joins(first: Word, second: Word, isSure: Boolean): Boolean {
            if (first.plain !in days || second.plain !in days || days[first.plain] == days[second.plain]) return false
            val between = first.text.substring(first.range.last + 1, second.range.first)
            // A comma alone joins only what is a day anyway: "so, do it".
            return joining.matches(between) || isSure && COMMA.matches(between)
        }
    }

    private fun named(names: String): Map<String, String> = names.split(' ').associate { it.substringBefore('=') to it.substringAfter('=') }
    private fun shape(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    /** The end of a word. "\b" does not know every letter of the four languages everywhere. */
    private const val END = """(?![\p{L}\d])"""
    private const val START = """(?:^|[^\p{L}\d])"""
    private val COMMA = Regex("""\.?\s*,\s*""")
    private val DASH = Regex("""\.?\s*[-–]\s*""")

    private val ANY = shape(
        """(?<![\p{L}\d])(?:mo|di|mi|do|fr|sa|so|mon|tues?|weds?|thu(?:rs?)?|fri|sat|sun|pon|pn|wt|[śs]r|czw|cz|pt|sob|niedz|ndz|nd|po|[úu]t|st|[čc]t|p[áa]|ne)$END"""
    )

    /** "8:30", "14.15" - and a day like "13.3.", which the short name only repeats. */
    private const val WRITTEN = """(?:\d{1,2}[:.]\d{2}(?!\d)|\d{1,2}\.\s?(?:\d{1,2}\.|(?:jan|feb|m[äa]r|apr|mai|jun|jul|aug|sep|okt|nov|dez)\p{L}*))"""

    // --- German ---

    private val GERMAN_CLOCK = shape("""\.?,?\s+(?:(?:um|ab|gegen|von)\s+)?\d{1,2}(?:[:.]\d{2})?(?:\s*(?:-|–|bis)\s*\d{1,2}(?:[:.]\d{2})?)?\s*uhr$END(?!\s+(?:rum|herum|etwa|ungef))""")
    private val GERMAN_TIME = shape("""\.?,?\s+(?:(?:um|ab|gegen)\s+[\p{L}\d]|(?:abends?|nachmittags?|vormittags?|mittags?|morgens|fr(?:ü|ue)h|nachts?)$END)""")
    private val WRITTEN_BEHIND = shape("""\.?,?\s+(?:(?:um|ab|gegen|von|den|der)\s+)?$WRITTEN""")
    private val MARKED_BEHIND = shape("""[.,]\s*(?:(?:um|ab|gegen|von|den|der)\s+)?$WRITTEN""")
    private val GERMAN_LEAD = shape(
        """(?:$START(?:bis|vom|zum|seit|ab|n(?:ä|ae|a)chste[nr]?|diese[nr]?|kommende[nr]?|jede[nr]?|letzte[nr]?|jeweils)|(?:^|[^\p{L}\d\s]\s*|(?<!${START}i)(?<!\d)\s)am)\s+$"""
    )
    private val SUNDAY_LEAD = shape("""(?:$START(?:n(?:ä|ae|a)chsten|diesen|kommenden|jeden|letzten)|(?:^|[^\p{L}\d\s]\s*|(?<!${START}i)(?<!\d)\s)am)\s+$""")
    private val SUNDAY_END = Regex("""\s*(?:$|[,.!?\d]|(?:um|ab|gegen|von)\s|[A-ZÄÖÜ])""")
    private val INSIDE = Regex("""[\p{L}\d,.!?]\s+$""")
    private val ALONE = Regex("""^\s*$""")
    private val NOTHING_BEHIND = Regex("""\.?\s*[!?]?\s*$""")
    private val OPENING = Regex("""(?:^|[.,;!?]\s+)$""")

    private fun isGerman(word: Word): Boolean = when (word.plain) {
        // "So 10 Uhr Brunch" is a day, "ruf so 10 Uhr rum an" is none.
        "so" -> word.leads(SUNDAY_LEAD) && word.isBefore(SUNDAY_END) || word.leads(OPENING) && word.isBefore(GERMAN_CLOCK) || word.isCapital && word.leads(INSIDE) && word.isBefore(GERMAN_CLOCK)
        // Written as a name inside the sentence they are one: "Zahnarzt Do 8:30". "Do 8:30" may be Polish for "until".
        "mi", "do" -> word.leads(GERMAN_LEAD) || word.isBefore(GERMAN_CLOCK) || word.isBefore(GERMAN_TIME) || word.isBefore(MARKED_BEHIND) ||
            word.isCapital && word.leads(INSIDE) && word.isBefore(WRITTEN_BEHIND) || word.leads(ALONE) && word.isBefore(NOTHING_BEHIND)
        else -> word.leads(GERMAN_LEAD) || word.isBefore(GERMAN_CLOCK) || word.isBefore(GERMAN_TIME) || word.isBefore(WRITTEN_BEHIND) || word.leads(ALONE) && word.isBefore(NOTHING_BEHIND)
    }

    // --- English ---

    private val ENGLISH_TIME = shape(
        """\.?,?\s+(?:(?:at|from|around|by|@)\s*)?(?:\d{1,2}(?:[:.]\d{2})?\s*(?:[ap]\.?m$END|o'?clock|(?:-|–|to|till)\s*\d)|\d{1,2}[:.]\d{2}(?!\d)|noon$END|midday$END)|\.?,?\s+at\s+\d|""" +
            """\.?\s+(?:morning|afternoon|evening|night|lunchtime|lunch|eve)$END"""
    )
    private val ENGLISH_LEAD = shape("""$START(?:on|next|this|every|each|by|until|till|til|last|since|coming)\s+$""")
    private val ENGLISH_FROM = shape("""$START(?:from|for)\s+$""")

    /** "On sun cream" is about the cream. */
    private val ENGLISH_END = shape("""\.?\s*(?:$|[,!?\d@]|(?:at|from|to|till|until|and|or|w/|with|we|i|the)(?![\p{L}])|(?:morning|afternoon|evening|night|noon|lunch))""")
    private val FRENCH = shape("""\s+(?:ch[eé]ri|ami|amour|dieu)$END""")

    /** The ministry a Polish sentence may mean: "Spotkanie w MON". */
    private val POLISH_PLACE = shape("""$START(?:w|do|z|od|dla)\s+$""")

    private fun isEnglish(word: Word): Boolean = when (word.plain) {
        "tues", "weds", "thu", "thur", "thurs", "fri" -> true
        "mon" -> !word.isBefore(FRENCH) && !word.leads(POLISH_PLACE)
        "sun" -> word.leads(ENGLISH_LEAD) && word.isBefore(ENGLISH_END) || word.isBefore(ENGLISH_TIME) || word.leads(ALONE) && word.isBefore(NOTHING_BEHIND)
        else -> word.leads(ENGLISH_LEAD) || word.leads(ENGLISH_FROM) && word.isBefore(ENGLISH_END) || word.isBefore(ENGLISH_TIME) || word.leads(ALONE) && word.isBefore(NOTHING_BEHIND)
    }

    // --- Polish ---

    private val POLISH_TIME = shape(
        """\.?,?\s+(?:(?:(?:o|od|ok\.?|godz\.?)\s+)?\d{1,2}[:.]\d{2}(?!\d)|(?:o|od|godz\.?)\s+[\p{L}\d]|(?:rano|wiecz[óo]r(?:em)?|po\s+po[łl]udniu|przed\s+po[łl]udniem|w\s+nocy)$END)"""
    )
    private val POLISH_LEAD = shape(
        """$START(?:w|we|od|do|na|co|ten|t[ęea]|ka[żz]d[yąea]|najbli[żz]sz[yąa]|przysz[łl][yąa]|nast[ęe]pn[yąa]|zesz[łl][yąa])\s+$"""
    )

    private fun isPolish(word: Word): Boolean = word.plain in SURELY_POLISH || word.written.startsWith('ś', ignoreCase = true) ||
        word.leads(POLISH_LEAD) || word.isBefore(POLISH_TIME) || word.leads(ALONE) && word.isBefore(NOTHING_BEHIND)

    private val SURELY_POLISH = setOf("pon", "pn", "wt", "czw", "niedz", "ndz")

    // --- Czech ---

    private val CZECH_TIME = shape("""\.?,?\s+(?:(?:(?:v|ve|od)\s+)?\d{1,2}[:.]\d{2}(?!\d)|(?:v|ve|od)\s+\d|(?:r[áa]no|ve[čc]er|odpoledne|dopoledne|v\s+noci)$END)""")
    private val CZECH_PART = shape("""\.?\s+(?:r[áa]no|ve[čc]er|odpoledne|dopoledne|v\s+noci)$END""")
    private val CZECH_IN = shape("""$START(?:v|ve)\s+$""")
    private val CZECH_LEAD = shape("""$START(?:v|ve|od|do|na|p[řr][íi][šs]t[íi]|tento|tuhle|tuto|ka[žz]d(?:ý|y|ou|é|e)|minul(?:ý|y|ou))\s+$""")

    private fun isCzech(word: Word): Boolean = when (word.plain) {
        "po", "so" -> word.leads(CZECH_IN) || word.isBefore(CZECH_PART)
        // "Ne ráno" says no.
        "ne" -> word.leads(CZECH_IN)
        // "Pořad na ČT" is on television.
        "ct" -> word.isBefore(CZECH_TIME) || word.leads(CZECH_LEAD) && !word.written.all(Char::isUpperCase)
        "st" -> word.leads(CZECH_LEAD) || word.isBefore(CZECH_PART)
        else -> word.leads(CZECH_LEAD) || word.isBefore(CZECH_TIME)
    }

    private val LANGUAGES = listOf(
        Language(
            named("po=pondeli ut=utery st=streda ct=ctvrtek pa=patek so=sobota ne=nedele"), "az", shape("""\.?(?:\s*(?:-|–|/|\+|&)\s*|\s+(?:a|a[žz]|do|i|nebo)\s+)"""), ::isCzech
        ),
        Language(
            named("mo=montag di=dienstag mi=mittwoch do=donnerstag fr=freitag sa=samstag so=sonntag"), "bis", shape("""\.?(?:\s*(?:-|–|/|\+|&)\s*|\s+(?:bis|und|oder|u\.)\s+)"""), ::isGerman
        ),
        Language(
            named("mon=monday tue=tuesday tues=tuesday wed=wednesday weds=wednesday thu=thursday thur=thursday thurs=thursday fri=friday sat=saturday sun=sunday"),
            "to", shape("""\.?(?:\s*(?:-|–|/|\+|&)\s*|\s+(?:to|till|until|through|thru|and|or)\s+)"""), ::isEnglish
        ),
        Language(
            named("pn=poniedzialek pon=poniedzialek wt=wtorek sr=sroda czw=czwartek cz=czwartek pt=piatek sob=sobota nd=niedziela ndz=niedziela niedz=niedziela"),
            "do", shape("""\.?(?:\s*(?:-|–|/|\+|&)\s*|\s+(?:i|do|oraz|lub|a)\s+)"""), ::isPolish
        )
    )
}
