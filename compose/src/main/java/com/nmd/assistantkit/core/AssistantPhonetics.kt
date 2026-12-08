package com.nmd.assistantkit.core

/**
 * What a word **sounds** like, as a number.
 *
 * **Why a phonetic code and not another spelling rule.** The matcher already forgives one wrong
 * letter ([AssistantEngine] `isTypo`), and that catches a thumb slipping. It does not catch the
 * other half of the problem: speech recognition in a hall with a mixer running does not drop a
 * letter, it hears a **different** one - and always the same ones. D for T, B for P, F for V, K for
 * C, S for Z. "Fierabend", "Krankmeldunk", "Gleidzeit", "Reisekosden": every one of those is one
 * word to an ear and two to a string comparison, and several of them are two edits apart, which is
 * one more than the typo rule allows.
 *
 * **Kölner Phonetik, not Soundex.** Soundex was built for English names and gets German wrong -
 * umlauts, "sch", "tz", the initial "C". The Cologne process (Postel, 1969) is the German
 * counterpart and is what German record linkage has used ever since: every letter becomes a digit
 * from 0 to 8, with at most one neighbouring letter as context, and identical-sounding words come
 * out with the same number.
 *
 * ```text
 * fuehrerschein -> 37387           fuererschain -> 37387
 * gleitzeit     -> 45828           gleidzeit    -> 45828
 * ```
 *
 * **What it is deliberately not allowed to do.** It is the **weakest** evidence the matcher has -
 * weaker than a misspelling, weaker than a shared beginning - and the engine treats it accordingly
 * (see `AssistantEngine.match`). Two words that merely sound alike are not the same word, and a
 * rule this generous must never be the thing that starts something.
 */
object AssistantPhonetics {

    /**
     * The phonetic code of one word - empty when there is nothing to encode.
     *
     * The three steps of the published procedure: encode every letter with at most one neighbour
     * as context, drop a digit that repeats, then drop every zero except a leading one.
     */
    fun code(word: String): String {
        val letters = word.lowercase().filter { it.isLetter() }
        if (letters.isEmpty()) return ""

        val digits = StringBuilder()

        letters.forEachIndexed { at, letter ->
            val previous = letters.getOrNull(at - 1)
            val next = letters.getOrNull(at + 1)

            digits.append(digit(letter, previous, next, at == 0))
        }

        val once = digits.filterIndexed { at, digit -> at == 0 || digit != digits[at - 1] }

        return once.filterIndexed { at, digit -> at == 0 || digit != ZERO }.toString()
    }

    /** Whether two words are one sound in two spellings. */
    fun sameSound(word: String, other: String): Boolean {
        val code = code(word)

        return code.isNotEmpty() && code == code(other)
    }

    /**
     * One letter as its digit.
     *
     * The table of the published procedure, in the order the rules have to be asked in: the
     * exceptions stand before the rule they are an exception to. An empty answer means the letter
     * contributes nothing at all - which is what "h" between two other letters does.
     */
    private fun digit(letter: Char, previous: Char?, next: Char?, isFirst: Boolean): String =
        when (letter) {
            in VOWELS -> "0"

            'h' -> ""

            'b' -> "1"
            'p' -> if (next == 'h') "3" else "1"

            'd', 't' -> if (next in SIBILANTS) "8" else "2"

            'f', 'v', 'w' -> "3"

            'g', 'k', 'q' -> "4"

            // The awkward one, and the reason Soundex cannot do German: "c" is a k in "Computer"
            // and an s in "Cäsar", and which one depends on both neighbours.
            'c' -> when {
                previous in AFTER_S_SOUND -> "8"
                isFirst && next in C_AS_K_INITIAL -> "4"
                !isFirst && next in C_AS_K -> "4"
                else -> "8"
            }

            'x' -> if (previous in BEFORE_X) "8" else "48"

            'l' -> "5"
            'm', 'n' -> "6"
            'r' -> "7"
            's', 'z' -> "8"

            else -> ""
        }

    /** Umlauts are spelled out before this ever runs, so the plain vowels are enough. */
    private val VOWELS = setOf('a', 'e', 'i', 'j', 'o', 'u', 'y')

    /** After these, a "c" is an s. */
    private val AFTER_S_SOUND = setOf('s', 'z')

    /** At the start, a "c" is a k before these. */
    private val C_AS_K_INITIAL = setOf('a', 'h', 'k', 'l', 'o', 'q', 'r', 'u', 'x')

    /** And inside a word, before these. */
    private val C_AS_K = setOf('a', 'h', 'k', 'o', 'q', 'u', 'x')

    /** After these an "x" has already had its k sound counted. */
    private val BEFORE_X = setOf('c', 'k', 'q')

    /** A "d" or "t" before one of these is an s sound: "Stadt" against "Stats". */
    private val SIBILANTS = setOf('c', 's', 'z')

    private const val ZERO = '0'
}