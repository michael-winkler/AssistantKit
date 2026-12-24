package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Takes back what somebody took back themselves while still speaking: "Trag Dienstag, nein, Mittwoch
 * um zehn Friseur ein", "Setz Milch, äh, ich meine Hafermilch auf die Liste", "at six, actually make
 * that seven".
 *
 * **What this is for.** Whoever dictates thinks while talking, and the recogniser writes all of it.
 * With both days in the sentence the assistant had two and could take neither, or it took the first
 * - the one that was wrong. So the sentence is written the way it was meant before anything reads
 * it: the host's flow, the content of a note and the matcher all get the corrected one.
 *
 * **When it does.** Only where it is plain what replaces what: a day a day, a time a time, a number a
 * number, a name or a thing the one just named. A "nein" that finds nothing of its kind before it
 * stays what it is.
 */
internal object AssistantSelfCorrection {

    /** [text] without its "äh" and with what was corrected in it put right. */
    fun settled(text: String, index: AssistantIndex, today: LocalDate): String {
        val said = WORD.findAll(text).map { Word(it.value) }.toList()
        val words = hesitant(said, index, today)
        val spoken = words.filterIndexed { at, word -> !isHesitation(words, at, word, index.language) }
        val hasPause = spoken.size < said.size
        if (spoken.isEmpty()) return text
        val sentence = Sentence(spoken, index, today)
        // More than twice nobody changes their mind in one breath.
        val settled = generateSequence(sentence) { it.corrected() }.take(MOST).last()
        return if (!hasPause && settled === sentence) text else settled.words.joinToString(" ") { it.text }
    }

    /** "Um acht, äh, neun": between two values of one kind an "äh" is the correction itself. */
    private fun hesitant(words: List<Word>, index: AssistantIndex, today: LocalDate): List<Word> {
        for (at in 1 until words.lastIndex) {
            if (words[at].plain in HESITATIONS) Sentence(words, index, today).replaced(at)?.let { return hesitant(it, index, today) }
        }
        return words
    }

    private class Word(val text: String) {
        val plain: String = AssistantEngine.normalize(text).trim()
        val isPaused: Boolean get() = text.last() in PAUSES
        val isNamed: Boolean get() = text.first { it.isLetterOrDigit() || it == text.last() }.isUpperCase()
        fun flowing() = if (isPaused) Word(text.trimEnd(*PAUSES)) else this
    }

    private fun isHesitation(words: List<Word>, at: Int, word: Word, language: String): Boolean =
        word.plain in HESITATIONS ||
            // "Um, put the dentist in" - and the German "um neun" is none.
            language == "en" && word.plain == "um" && words.getOrNull(at + 1)?.plain?.let { AssistantNumbers.of(it) } == null

    private enum class Kind {
        DAY, TIME, NUMBER;

        /** A bare number is a time where one stood before it: "um acht, äh, neun". */
        fun asBeside(other: Kind): Kind = if (this == NUMBER && other == TIME) TIME else this
    }

    /** A value in the sentence: from [start] with the word that leads to it, itself from [core]. */
    private class Value(val kind: Kind, val start: Int, val core: Int, val end: Int)

    private class Sentence(val words: List<Word>, val index: AssistantIndex, val today: LocalDate) {

        private val markers = MARKERS[index.language].orEmpty()
        private val bare = BARE[index.language].orEmpty()

        /** The sentence with its first correction carried out - or `null` when there is none. */
        fun corrected(): Sentence? {
            for (at in 1 until words.lastIndex) {
                val behind = behindMarker(at)
                if (behind == at || behind > words.lastIndex) continue
                // One "nein" alone corrects behind a pause, or a value by one of its kind.
                // "Kup chleb, **nie** mleko" is a "not": as a correction it has a pause of its own.
                val isPlain = behind - at > 1 || isBetweenThings(at) || words[at].plain !in bare || words[behind - 1].isPaused ||
                    words[at - 1].isPaused && words[at].plain !in NOT_AS_WELL
                (values(at, behind) ?: if (isPlain) thing(at, behind) else null)?.let { return Sentence(it, index, today) }
            }
            return null
        }

        /**
         * "Äpfel nein Birnen", the way a recogniser writes it: a "nein" between two things takes the
         * first one back. The English "no" says "without" there, except between two names; "nie" and
         * "ne" always do.
         */
        private fun isBetweenThings(at: Int): Boolean = when (words[at].plain) {
            "nein", "nee" -> true
            "no" -> words[at - 1].isNamed && words[at + 1].isNamed
            else -> false
        } && isThing(words[at - 1]) && isThing(words[at + 1])

        /** The sentence with the value behind the "äh" at [at] in place of the one right before it. */
        fun replaced(at: Int): List<Word>? = values(at, at + 1, isBeside = true)

        /** Where the words of correcting that begin at [at] end: "ach nee, ich meine". */
        private fun behindMarker(at: Int): Int {
            var end = at
            while (end < words.size) {
                val marker = markers.firstOrNull { it.indices.all { word -> words.getOrNull(end + word)?.plain == it[word] } } ?: break
                end += marker.size
            }
            return end
        }

        /** Puts each value behind the marker where the one of its kind stood before. */
        private fun values(marker: Int, behind: Int, isBeside: Boolean = false): List<Word>? {
            var before = words.take(marker)
            var next = behind
            while (true) {
                val said = valueAt(words, next, words.size) ?: break
                val old = lastOf(said, before)?.takeIf { !isBeside || it.end == before.size && it.kind == said.kind.asBeside(it.kind) } ?: break
                val isLed = said.core > said.start && old.core > old.start
                val new = words.subList(if (isLed || old.core == old.start) said.start else said.core, said.end).toMutableList()
                val isEnd = before[old.end - 1].isPaused && old.end < before.size
                new[new.lastIndex] = new.last().flowing().let { if (isEnd) Word(it.text + ",") else it }
                before = before.take(if (isLed) old.start else old.core) + new + before.drop(old.end)
                next = said.end
            }
            if (next == behind) return null
            return joined(before, words.drop(next))
        }

        private fun joined(before: List<Word>, rest: List<Word>): List<Word> =
            if (before.isEmpty()) rest else before.dropLast(1) + before.last().flowing() + rest

        /** The value that begins at [at], the longest there is. */
        private fun valueAt(words: List<Word>, at: Int, end: Int): Value? {
            var core = at
            while (core < end && core < at + MOST_LINKS && words[core].plain in LINKS) core++
            if (core >= end) return null
            for (size in minOf(MOST_VALUE, end - core) downTo 1) {
                val part = words.subList(core, core + size)
                if (part.dropLast(1).any { it.isPaused && it.plain.none(Char::isDigit) }) continue
                kindOf(part)?.let { return Value(it, at, core, core + size) }
            }
            return null
        }

        private fun kindOf(part: List<Word>): Kind? {
            val text = part.joinToString(" ") { it.text }.trimEnd(',', ';', '!', '?', '-', '–')
            return when {
                part.any { it.plain in LINKS } && AssistantNumbers.of(part[0].plain) == null && part[0].plain !in LEADS -> null
                AssistantWhen.isDay(text, today) -> Kind.DAY
                part.size == 1 && AssistantNumbers.of(part[0].plain) != null -> Kind.NUMBER
                AssistantTimes.isTime(text) -> Kind.TIME
                part.size == 2 && AssistantNumbers.of(part[0].plain) != null && AssistantDurations.isLength(text) -> Kind.NUMBER
                AssistantDurations.isLength(text) -> Kind.NUMBER
                else -> null
            }
        }

        /** The last value of the kind of [said] in [before]; a number alone replaces a time as well. */
        private fun lastOf(said: Value, before: List<Word>): Value? {
            val isAlone = said.kind == Kind.NUMBER && said.end - said.core == 1
            for (core in before.lastIndex downTo 1) {
                val found = (1..MOST_VALUE).mapNotNull { size ->
                    if (core + size > before.size) null else kindOf(before.subList(core, core + size))?.let { it to size }
                }.filter { (kind, _) -> kind == said.kind || said.kind == Kind.NUMBER && kind == Kind.TIME || said.kind == Kind.TIME && kind == Kind.NUMBER }
                // "Zehn Minuten, nein, zwanzig" changes the number and leaves what is counted.
                val (kind, size) = (if (isAlone && found.none { it.first == Kind.TIME }) found.firstOrNull() else found.lastOrNull()) ?: continue
                // The longest one that ends here: "halb acht" and not only "acht".
                val first = (1..MOST_VALUE).lastOrNull { back ->
                    core - back >= 1 && kindOf(before.subList(core - back, core + size)) == kind
                }?.let { core - it } ?: core
                var start = first
                while (start > 1 && first - start < MOST_LINKS && before[start - 1].plain in LINKS) start--
                return Value(kind, start, first, core + size)
            }
            return null
        }

        /** "Ruf Anna, nein, Lisa an": the thing just named, by the one named now. */
        private fun thing(marker: Int, behind: Int): List<Word>? {
            val lead = generateSequence(behind) { it + 1 }.takeWhile { it < words.size && words[it].plain in ARTICLES }.count()
            val first = behind + lead
            if (first >= words.size || !isThing(words[first])) return null
            val isBounded = (first..minOf(first + 2, words.lastIndex)).firstOrNull { words[it].isPaused || it == words.lastIndex }
            val end = when {
                isBounded != null && (first..isBounded).all { isThing(words[it]) } -> isBounded + 1
                words[first].isNamed -> (first until words.size).takeWhile { words[it].isNamed && isThing(words[it]) }.last() + 1
                else -> first + 1
            }

            var last = marker - 1
            if (last > 1 && words[last].plain in PARTICLES) last--
            AssistantContents.placeEndingAt(words.map { it.plain }, last)?.takeIf { it > 1 }?.let { last = it - 1 }
            if (last < 1 || !isThing(words[last])) return null
            val most = end - first
            var from = last
            while (last - from + 1 < most && from > 1 && isThing(words[from - 1]) && words[from - 1].isNamed == words[last].isNamed) from--
            if (lead > 0) while (from > 1 && words[from - 1].plain in ARTICLES) from--

            val new = words.subList(behind, end).toMutableList()
            new[new.lastIndex] = new.last().flowing()
            return joined(words.take(from) + new + words.subList(last + 1, marker), words.drop(end))
        }

        /** Whether [word] can be a thing or a name: no verb, nothing that only holds a sentence together. */
        private fun isThing(word: Word): Boolean = word.plain.length > 2 && word.plain !in index.stopWords && word.plain !in LINKS &&
            word.plain !in ARTICLES && word.plain !in NO_THINGS && !AssistantEngine.isVerb(word.plain, index) &&
            !AssistantContents.keeps(listOf(word.plain)) && !AssistantContents.isSaidToSomebody(word.plain)
    }

    private fun words(list: String): Set<String> = list.split(' ').toSet()
    private fun phrases(list: String): List<List<String>> = list.split(',').map { it.trim().split(' ') }.sortedByDescending { it.size }

    private val WORD = Regex("""\S+""")
    private val PAUSES = charArrayOf(',', ';', '.', '!', '?', '-', '–')
    private const val MOST = 3
    private const val MOST_LINKS = 2

    /** How many words a value takes: "fünf nach halb acht", "der erste April". */
    private const val MOST_VALUE = 4

    private val HESITATIONS = words("aeh aehm oeh oehm hm hmm mhm uh uhm uhh erm ehm eh yyy eee")

    /** What takes back the word before it. */
    private val MARKERS: Map<String, List<List<String>>> = mapOf(
        "de" to phrases(
            "nein, nee, ach nee, ach nein, ach ne, ach quatsch, quatsch, ich meine, ich mein, ich meinte, besser gesagt, vielmehr, " +
                "oder nein, oder nee, oder besser, halt nein, warte, moment, sorry, entschuldigung, falsch, doch lieber, korrektur"
        ),
        "en" to phrases(
            "no, nope, no wait, wait, wait no, i mean, i meant, sorry, actually, actually make that, make that, make it, scratch that, " +
                "or rather, rather, or better, correction, oops, oh no"
        ),
        "pl" to phrases("nie, to znaczy, znaczy, albo nie, a nie, czekaj, przepraszam, raczej, albo raczej, chcialem powiedziec, chcialam powiedziec"),
        "cs" to phrases("ne, teda, vlastne, respektive, pardon, pockej, nebo ne, chci rict, myslim, radsi, promin")
    )

    private val NOT_AS_WELL = words("nie ne")

    /** Those of them that say something else as well and need a pause beside them. */
    private val BARE: Map<String, Set<String>> = mapOf(
        "de" to words("nein nee warte moment sorry falsch entschuldigung"),
        "en" to words("no nope wait sorry actually rather"),
        "pl" to words("nie znaczy czekaj przepraszam raczej"),
        "cs" to words("ne teda vlastne pockej myslim radsi pardon promin")
    )

    /** What leads to a value and may be said again with it: "um sechs, nein, um sieben". */
    private val LINKS = words(
        "am um auf an fuer den dem der die das bis ab gegen von zum at on for to the by from until o w we na v ve do od za kolem okolo"
    )
    private val LEADS = words("viertel halb half quarter kwadrans wpol pul dreiviertel")
    private val ARTICLES = words("der die das den dem ein eine einen einem einer mein meine meinen the a an my moj moja moje muj")
    private val PARTICLES = words("an ab auf aus ein mit vor zu hinzu dazu drauf up in down off")
    private val NO_THINGS = words(
        "nicht doch auch noch bitte danke mal ich du er sie es wir ihr man mir mich dir dich uns dass wenn weil und oder aber " +
            "not please thanks you he she they that this and but or nie tak prosze dziekuje ale ano prosim diky"
    )
}
