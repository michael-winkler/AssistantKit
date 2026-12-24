package com.nmd.assistantkit.core

/**
 * The name of a day with one slip in it: "Donerstag", "tomorow", "wendesday", "czwartk".
 *
 * **Why only these slips.** A letter left out, one typed twice and two in the wrong order are what fingers do. Another
 * letter in its place is as often another word: "borgen" is no "morgen", "robota" no "sobota". Those that are a word
 * of their own after such a slip are left alone as well.
 */
internal object AssistantDayTypos {

    /** The day that was meant by [word], spelled as [AssistantDates.normalize] does - or `null` for any other word. */
    fun repaired(word: String): String? {
        KNOWN[word]?.let { return it }
        if (word.length !in SHORTEST..LONGEST) return null
        val near = BY_LETTER[word[0]] ?: return null
        if (word in DAYS || word in WORDS) return null
        return near.firstOrNull { isSlip(word, it) }
    }

    /** [text], normalised as an input is, with every such day put right. */
    fun repairedIn(text: String): String = text.replace(WORD) { match -> repaired(match.value) ?: match.value }
    private val WORD = Regex("""[a-z\d]{3,}""")

    /** Whether [typed] is [meant] with one letter missing, typed twice or swapped with the next. */
    fun isSlip(typed: String, meant: String): Boolean {
        val same = typed.zip(meant).takeWhile { (a, b) -> a == b }.size
        return when (typed.length - meant.length) {
            -1 -> typed.substring(same) == meant.substring(same + 1)
            // Only the letter beside it, once more: "Freittag".
            1 -> same > 0 && typed.substring(same + 1) == meant.substring(same) && typed[same] == typed[same - 1]
            0 -> same + 1 < typed.length && typed[same] == meant[same + 1] && typed[same + 1] == meant[same] &&
                typed.substring(same + 2) == meant.substring(same + 2)
            else -> false
        }
    }

    private const val SHORTEST = 5
    private const val LONGEST = 14

    private val DAYS: Set<String> = (
        "montag dienstag mittwoch donnerstag freitag samstag sonnabend sonntag morgen uebermorgen heute wochenende monday tuesday wednesday thursday " +
            "friday saturday sunday tomorrow tonight today weekend poniedzialek wtorek sroda srode czwartek piatek sobota sobote niedziela niedziele " +
            "niedzieli jutro pojutrze dzisiaj pondeli uterek streda stredu ctvrtek patek sobotu nedele nedeli zitra pozitri"
        ).split(' ').toSet()
    private val BY_LETTER: Map<Char, List<String>> = DAYS.groupBy { it[0] }

    /** Words of their own that a slip in a day would be as well. */
    private val WORDS = "huete worek stred stredy nedel niedziel czwarte piate ctvrte frida toady sunay sobot sobotou".split(' ').toSet()

    /** Two slips at once that are made so often that they are the usual ones, and the way days are written in a hurry. */
    private val KNOWN = mapOf(
        "tommorow" to "tomorrow", "tomorro" to "tomorrow", "wensday" to "wednesday", "wendsday" to "wednesday", "saterday" to "saturday", "thursdy" to "thursday",
        "tuesdsay" to "tuesday", "donerstg" to "donnerstag", "uebermogen" to "uebermorgen",
        "tmrw" to "tomorrow", "tmrrw" to "tomorrow", "tmr" to "tomorrow", "tmw" to "tomorrow", "2moro" to "tomorrow", "2morrow" to "tomorrow", "2mrw" to "tomorrow",
        "2nite" to "tonight", "2night" to "tonight", "tonite" to "tonight", "2day" to "today", "wknd" to "weekend", "mrgn" to "morgen", "zejtra" to "zitra",
        "pozejtri" to "pozitri"
    )
}
