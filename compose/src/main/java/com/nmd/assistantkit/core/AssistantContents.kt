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
        named(sentence, keepsDates, today)?.let { return it }
        return if (keepsDates) null else titled(Reading(sentence, keepsDates = false, today).announced())
    }

    /** [text] where something is asked to be written down, and not where a sentence only says what is on. */
    internal fun named(sentence: String, keepsDates: Boolean = false, today: LocalDate): String? =
        titled(asked(sentence, keepsDates, today) ?: AssistantNeeds.of(sentence, today))

    private fun titled(content: String?): String? = content?.trim { it.isWhitespace() || it in EDGES }
        ?.takeIf { it.count(Char::isLetter) > 1 }
        ?.replaceFirstChar { it.titlecase() }

    /** The same for what is asked to be written down, and not for what somebody only runs out of. */
    internal fun asked(sentence: String, keepsDates: Boolean = false, today: LocalDate): String? {
        val reading = Reading(sentence, keepsDates, today)
        // What is dictated stays whole, whatever it says: "New note: Netflix is too expensive, cancel it".
        (reading.quoted() ?: reading.behindColon())?.let { return it }
        if (!AssistantAims.opensNew(AssistantEngine.tokenize(sentence))) AssistantWithin.of(sentence, today)?.let { within ->
            // "Der Kaffee ist alle, setz den auf die Liste" - and "Der Türcode ist 4711, merk dir das".
            return within.thing ?: Reading(within.reason, keepsDates, today).stated()
        }
        return reading.told() ?: if (reading.isOnlyAddressed) null else reading.leftOver()
    }

    /**
     * What an answer says besides a day and a time: the "Zahnarzt" of "morgen um neun, Zahnarzt". `null`
     * where the rest is only how the day was said - "ich denke am Freitag", "Friday would be good".
     */
    internal fun besides(answer: String, today: LocalDate): String? = (clause(answer, today) ?: Reading(answer, keepsDates = false, today).besides())
        ?.trim { it.isWhitespace() || it in EDGES }?.takeIf { it.count(Char::isLetter) > 1 }?.replaceFirstChar { it.titlecase() }

    /**
     * An answer that begins in the middle of its sentence, the way it would be written: "dass ich später
     * komme", to the question what to write, is "ich komme später". `null` for any other.
     */
    internal fun clause(answer: String, today: LocalDate): String? {
        val said = answer.trim { it.isWhitespace() || it in EDGES }
        val first = said.substringBefore(' ')
        if (first == said || AssistantEngine.normalize(first).trim() !in SAID_AS_CLAUSE) return null
        return AssistantClause.asSaid(said.substringAfter(' ').trim(), today).replaceFirstChar { it.titlecase() }
    }
    private val SAID_AS_CLAUSE = setOf("dass", "that", "ze")

    /** Whether one of [words] says that something is to be kept: "erinnere", "write", "zapisz". */
    internal fun keeps(words: List<String>): Boolean =
        words.any { word -> KEEPING.any(word::startsWith) || word in KEEPING_EXACT }

    /** Whether [word] is such a verb as it stands, and not only begins like one: "note", not "reminders". */
    internal fun isVerbOfKeeping(word: String): Boolean = word in KEEPING_EXACT

    /** Whether [word] puts a thing somewhere, and needs to say where: "pack", "put", "dodaj". */
    internal fun isVerbOfPutting(word: String): Boolean = word in PUTTING

    /** Whether [word] is done to a person: "ruf", "schreib", "tell" - they are named or were a moment ago. */
    internal fun isSaidToSomebody(word: String): Boolean = PERSONAL.any(word::startsWith)

    /** Where "auf die Einkaufsliste" begins that ends with the word at [at] of [words] - or `null`. */
    internal fun placeEndingAt(words: List<String>, at: Int): Int? {
        val name = words.getOrNull(at) ?: return null
        if (name !in LISTS && name !in THINGS && name !in CALENDARS && THING_ENDINGS.none(name::endsWith)) return null
        return (at - 1 downTo maxOf(0, at - MOST_PLACE)).firstOrNull { words[it] in PLACES }
    }

    /** Whether [word] is a thing that is kept in an app itself: "Notiz", "reminder", "liste". */
    internal fun isKept(word: String): Boolean = word in THINGS || word in LISTS

    /**
     * How [sentence] begins that tells somebody something, without what they are told: the "Tell Mike"
     * of "Tell Mike I'm running ten minutes late" - and the plainest way to say as much. Empty where it
     * tells nobody anything.
     */
    internal fun beforeTold(sentence: String, language: String, today: LocalDate): List<String> =
        Reading(sentence, keepsDates = true, today).let { reading ->
            if (reading.told() == null) return emptyList()
            listOfNotNull(
                sentence.substring(0, reading.words[reading.toldFrom].range.first).trim(',', ' ', ':'),
                // "Frag Tom, ob ..." is a message to Tom, where no other way of asking him is known.
                tell(reading.toldTo, language)
            )
        }

    /**
     * Whether [sentence] is to reach somebody else, whatever else it sounds like: "Gib Lena Bescheid" is
     * no reminder as "Gib mir Bescheid" is, "schreib ihm, dass er zurückrufen soll" no note.
     */
    internal fun tellsAnother(sentence: String, today: LocalDate): String? = Reading(sentence, keepsDates = true, today).let { reading ->
        val told = reading.told()
        reading.toldTo.takeIf { it.isNotEmpty() && (reading.isGiven || told != null && reading.isToldInClause) }
    }

    /** Whether [sentence] is for somebody by name: every word of it may be what they are to be told. */
    internal fun tellsSomebody(sentence: String, today: LocalDate): Boolean = Reading(sentence, keepsDates = true, today).let { reading ->
        reading.told() != null || reading.isOnlyAddressed || reading.words.any { it.plain in MESSAGES }
    }

    /** [tellsAnother] and nothing more: "Schreib Lena eine Nachricht". */
    internal fun tell(receiver: String, language: String): String? = TELL[language]?.format(receiver)

    private val TELL = mapOf(
        "de" to "Schreib %s eine Nachricht", "en" to "Send %s a message", "pl" to "Napisz %s wiadomość", "cs" to "Napiš %s zprávu"
    )

    /** Whether [words] say where something is to be put: "auf den Einkaufszettel". */
    internal fun namesPlace(words: List<String>): Boolean = words.indices.any { placeEndingAt(words, it) != null }

    /** Whether [word] says more about the thing before it: "mit", "at", "u". */
    internal fun leadsOn(word: String): Boolean = word in OF_MADE

    /** Whether [word] says nothing about what an entry is about: "noch", "maybe", "das". */
    internal fun saysNothing(word: String): Boolean = word in FILLERS || word in VAGUE || word in LEFTOVERS || word in HEDGES

    /** Whether [word] is a part of the day: "abend", "morning", "rano". */
    internal fun isDayPart(word: String): Boolean = word in DAY_PARTS

    /** One word of the sentence, where it stands and the way it is compared. */
    private class Word(val range: IntRange, val plain: String)

    private class Reading(val sentence: String, val keepsDates: Boolean, val today: LocalDate) {

        val words: List<Word> = NOT_SPACE.findAll(sentence)
            .map { Word(it.range, AssistantEngine.normalize(it.value)) }
            .filter { it.plain.isNotEmpty() }.toList()
        private val dateWords = AssistantPeriods.words(sentence, today)

        /** The hour of "morgen **8** Zahnarzt". */
        private val bareHour by lazy(LazyThreadSafetyMode.NONE) { AssistantTimes.bareHour(sentence) }

        /** The first and the last word still taken for content, both inclusive. */
        private var first = 0
        private var last = words.lastIndex

        /** A word that says something is to be kept was found. */
        private var isRequest = false

        /** Only a "put" or an "add" was found, which needs to say where: "Setz Milch auf die Liste". */
        private var isPut = false

        /** What was found is a verb of planning: "Book lunch with Karen for Friday". */
        private var isPlanned = false

        /** A day or a time was taken off. */
        private var isDated = false

        fun besides(): String? {
            val left = withoutWhen()
            val said = left.dropWhile { it.isLoose() }.dropLastWhile { it.isLoose() || it.plain in ROUGHLY }
            // "An hour and a half": what is counted in time says when or how long, whatever else it says.
            val isTimed = said.any { it.plain in UNITS } || said.all { AssistantTimes.isHour(it.plain) || AssistantNumbers.of(it.plain) != null }
            if (said.isEmpty() || isTimed || said.any { it.plain in HEDGES } || said.all { isFiller(it.plain) }) return null
            val isWhole = said.last().range.last - said.first().range.first < said.sumOf { it.range.last - it.range.first + 2 }
            return if (isWhole) sentence.substring(said.first().range.first, said.last().range.last + 1)
            else said.joinToString(" ") { sentence.substring(it.range) }
        }

        /** The words from [first] to [last] that do not say when, wherever those stand. */
        private fun withoutWhen(): List<Word> {
            val left = mutableListOf<Word>()
            var at = first
            while (at <= last) {
                val behind = behindDate(at)
                if (behind <= at) {
                    left += words[at++]
                    continue
                }
                // "Every Saturday": the word in front belongs to the day.
                if (at > 0 && words[at - 1].plain in EVERY && left.lastOrNull() === words[at - 1]) left.removeAt(left.lastIndex)
                at = behind
            }
            return left
        }

        /** What is on, where the sentence says when and nothing asks for anything: "Elternabend Dienstag um sieben". */
        fun announced(): String? {
            if (sentence.trimEnd().endsWith('?') || words.isEmpty()) return null
            // "Neue Reise: Lissabon, 3. bis 7. Mai".
            val colon = COLON.find(sentence)?.range?.first
            val label = words.takeWhile { colon != null && it.range.last <= colon }
            val isLabelled = label.isNotEmpty() && label.size < words.size && label.size <= MOST_LABEL &&
                (AssistantAnnounced.isNew(label[0].plain) || label.all { AssistantAnnounced.isKind(it.plain) || it.plain in MADE })
            if (isLabelled) first = label.size
            val left = withoutWhen()
            if (isLabelled || left.size < words.size) return announced(left, isDayFirst = isLabelled || left.firstOrNull() !== words[0])
            // "Nudeln neun Minuten" - and "zehn Minuten dehnen" is as a whole what is to be done.
            return (withoutLength(left).takeIf { it.size < left.size } ?: behindLength(left))?.let { announced(it, isDayFirst = false, isDated = false) }
        }

        /** "**Eine halbe Stunde für** den Auflauf", "**ten minute** stretch, starting now": what is measured. */
        private fun behindLength(left: List<Word>): List<Word>? {
            val length = (minOf(left.lastIndex, MOST_LENGTH) downTo 1).firstOrNull { AssistantDurations.isLength(textOf(left.take(it))) } ?: return null
            val behind = left.drop(length)
            val isFor = behind.size > 1 && behind[0].plain in FOR
            // "Ten minutes stretching" is something to do, and "ten minute" says what kind of one it is.
            if (!isFor && (left[length - 1].plain !in ONE_OF_MANY || left[0].plain in ONE)) return null
            return (if (isFor) behind.drop(1) else behind).takeWhile { it.plain !in STARTING }.ifEmpty { null }
        }

        private fun textOf(words: List<Word>) =
            sentence.substring(words.first().range.first, words.last().range.last + 1).trimEnd { it in EDGES }

        private fun announced(left: List<Word>, isDayFirst: Boolean, isDated: Boolean = true): String? =
            AssistantAnnounced.of(withoutLength(left).map { sentence.substring(it.range) }, isDayFirst, isDated)

        /** "Training am Montag, dauert zwei Stunden" - without how long, where that stands at the end. */
        private fun withoutLength(left: List<Word>): List<Word> {
            val length = (1..left.lastIndex).firstOrNull { at ->
                val from = left[at]
                // Only words that stand beside each other can be one.
                left.last().range.last - from.range.first < left.drop(at).sumOf { it.range.last - it.range.first + 2 } &&
                    AssistantDurations.isLength(sentence.substring(from.range.first, left.last().range.last + 1).trimEnd { it in EDGES }.removeSuffix(" lang").removeSuffix(" long"))
            } ?: return left
            return left.take(length).dropLastWhile { it.plain.split(' ').all(LASTING::contains) }.ifEmpty { left }
        }


        /** A word that only leads to what is said or follows it: "beim Friseur", "..., bitte". */
        private fun Word.isLoose() = plain in LEADING || plain in TAILS || plain in ARTICLES || plain in MARKS || plain in DATE_LINKS ||
            plain in OPENERS || plain in FILLERS && plain !in HEDGES

        fun quoted(): String? = QUOTED.find(sentence)?.groupValues?.get(1)?.takeIf { asksToKeep(words) }

        /** "Notiz: Milch kaufen" - a colon says outright where the text begins. "8:30" is none. */
        fun behindColon(): String? {
            val colon = COLON.find(sentence)?.range?.first ?: return null
            // "Dodaj lek: Ibuprom": what is to be made has a name of its own there.
            val label = words.filter { it.range.last <= colon }
            if (!asksToKeep(label) && (label.size !in 2..MOST_LABEL || label[0].plain !in PUTTING)) return null
            first = words.indexOfFirst { it.range.first > colon }.takeIf { it >= 0 } ?: return null
            trimDates()
            return cut()
        }

        /** The first word of what is told. */
        var toldFrom = 0
            private set

        /** "Schreib Peter eine Nachricht": who is told is said, and not what. */
        var isOnlyAddressed = false
            private set

        /** "Gib Lena Bescheid", and "..., dass er zurückrufen soll". */
        var isGiven = false
            private set
        var isToldInClause = false
            private set

        /** Who is told, by the word they are called. */
        var toldTo = ""
            private set

        /**
         * "Schreib Lisa, dass ich später komme", "Tell Mike I'm running late": what is to be told, the
         * way it would be written to them, whole with its day. `null` where nobody is named.
         */
        fun told(): String? {
            var at = words.indexOfFirst { it.plain in GIVING || !isFiller(it.plain) && it.plain !in OPENERS }
            if (at < 0) return null
            val gives = words[at].plain in GIVING
            if (!gives && TELLING.none(words[at].plain::startsWith)) return null
            val isAsking = ASKING.any(words[at].plain::startsWith)
            at++
            // "Gib mir morgen Bescheid" is about the one who speaks.
            if (gives && words.getOrNull(at)?.plain in ONESELF) return null
            while (at < last && words[at].plain in FILLERS && words[at].plain !in ARTICLES) at++
            val isTheirs = words.getOrNull(at)?.plain in OF_MINE
            if (isTheirs) at++
            val receiver = words.getOrNull(at)?.plain ?: return null
            // "Let Mark know": whoever stands there is told, whatever else the word may be.
            val next = words.getOrNull(at + 1)?.plain
            val isNamed = receiver.length > 2 && sentence[words[at].range.first].isUpperCase()
            val isBetween = receiver !in ONESELF && !AssistantWhen.isWhen(receiver, today) && (gives && next in KNOWN ||
                !gives && isNamed && (next in CLAUSES || isAsking && next in WHETHER))
            if (!isTheirs && !isBetween && !AssistantNames.isName(receiver) && receiver !in PEOPLE) return null
            if (gives && next !in KNOWN) return null
            isGiven = gives
            toldTo = words[at].let { sentence.substring(it.range).trim { mark -> mark in EDGES } }
            at++
            // "eine Nachricht", "Bescheid", "a message".
            val message = if (words.getOrNull(at)?.plain in ARTICLES) at + 1 else at
            if (words.getOrNull(message)?.plain in MESSAGES) at = message + 1
            isOnlyAddressed = at > last
            val isClause = words.getOrNull(at)?.plain in CLAUSES
            if (isClause) at++
            // "Frag Tom, ob er Zeit hat": what is asked begins with it.
            if (!isClause && isAsking && words.getOrNull(at)?.plain !in WHETHER) return null
            isToldInClause = isClause || isAsking
            if (at >= last && !isClause || at > last || words[last].plain == "auf") return null
            // "a message saying ...", "mit dem Text ...".
            if (words[at].plain in SAYING && at < last) at++
            first = at
            toldFrom = at
            if ((first..last).all { isFiller(words[it].plain) }) return null
            return cut()?.let { if (isClause) AssistantClause.asSaid(it, today) else it }
        }

        /** What a sentence says that is wanted written down as it is: "Die Heizung muss entlüftet werden". */
        fun stated(): String? {
            // "Ich muss noch die Steuer machen" is about the tax, and not about who has to do it.
            HAVING_TO.find(sentence)?.let { duty ->
                first = words.indexOfFirst { it.range.first > duty.range.last }.takeIf { it >= 0 } ?: return null
                trimDates()
                // "Ich muss morgen **zum** Zahnarzt" - with no verb behind it, that is only the way there.
                if (first < last && words[first].plain in (if (words[last].plain.endsWith("en")) ARTICLES else ARTICLES + THERE)) first++
                return cut()?.replace(STILL, " ")
            }
            val from = first
            trimDates()
            val content = cut() ?: return null
            if (first > from) return AssistantClause.withoutDay(content)
            // "Also am zehnten ist die Übergabe": the day stands in the middle of it.
            return (if (keepsDates) null else Reading(sentence, keepsDates = false, today).announced()) ?: content
        }

        fun leftOver(): String? {
            takeRequest()
            var isClause = takeMark()
            takeRequestBehind()
            // "Schedule the workshop for Friday", "Put dinner in for tonight": the day says where.
            if (!isRequest && (isPlanned || isPut) && last >= first && words[last].plain !in AWAY) {
                trimDates()
                isRequest = isDated
                // "... in the calendar for Friday".
                takeRequestBehind()
            }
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
            if (first > last) return null
            // "Kino mit den Kindern am Freitag, trag das ein": what stands before the request says what is on.
            if (!isContent()) return if (isLed || isMarked || keepsDates) null else announced(withoutWhen(), isDayFirst = behindDate(0) > 0)
            val content = cut() ?: return null
            return (if (isMine) toInfinitive(content) else infinitive(content)).trimEnd { it in EDGES } + every?.let { ", $it" }.orEmpty()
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
                    first == 0 && listNameAt(0) != null -> {
                        isRequest = true
                        first = listNameAt(0)!! - 1
                    }
                    behind > first && (!keepsDates || words.getOrNull(behind)?.plain in MARKS) -> {
                        isDated = true
                        first = behind - 1
                    }
                    place != null -> {
                        isRequest = true
                        first = place - 1
                    }
                    // "Block out an hour for the car service".
                    !keepsDates && isPlanned && lengthAt(first) != null -> first = lengthAt(first)!! - 1
                    isStarted && word in MARKS -> break
                    isKeeping(word) || word in THINGS || isPut && word == "fest" -> isRequest = true
                    !isRequest && (word in PUTTING || word in PLANNING) && !(word == "book" && words.getOrNull(first + 1)?.plain in OF_BOOKS) -> {
                        isPut = true
                        isPlanned = word in PLANNING
                    }
                    isStarted && word in MAKING || first == 1 && word in SPOKEN_FILLERS || first == 1 && word in AWAY && words[0].plain in BLOCKING -> Unit
                    isStarted && isMade(first) -> isRequest = true
                    !isStarted && word.split(' ').all { it in OPENERS || it in FILLERS } ->
                        isOwn = isOwn || word.split(' ').any { it in OWN }
                    !isFiller(word) -> break
                }
                first++
            }
            isLed = isRequest || isPut
        }

        /** The word behind the length that begins at [at], and behind the "for" that follows it: "an hour for ...". */
        private fun lengthAt(at: Int): Int? = (minOf(last - 1, at + MOST_LENGTH) downTo at).firstOrNull { end -> AssistantDurations.isLength(textOf(words.subList(at, end + 1))) }
            ?.let { end -> if (words[end + 1].plain in FOR && end + 1 < last) end + 2 else end + 1 }

        /**
         * "Trag einen Termin ein" is about nothing yet, and "Add an appointment tomorrow, dentist" about
         * the dentist. "Trag den Termin mit Peter ein" says itself what it is.
         */
        private fun isMade(at: Int): Boolean = words[at].plain in MADE &&
            (at == last || words[at + 1].plain in PARTICLES || behindDate(at + 1) > at + 1 || words[at + 1].plain !in OF_MADE)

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
                    TITLED.any(::startsWith) -> first += TITLED.first(::startsWith).size - 1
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
            if (end > last || !isPlaceName(end) && !isPutThere(at, end)) return null
            while (end <= last && (isPlaceName(end) || isPutThere(at, end))) end++
            return end
        }

        /** "Dopisz **do zakupów** ryż", "add mopping the floor **to my jobs**": a list by what is on it, where something is put there. */
        private fun isPutThere(at: Int, end: Int): Boolean = (isPut || isRequest) && words[end].plain in ON_LISTS && words[at].plain !in PURPOSE

        /** Where such a place begins when it ends at [at]. One word may name the list: "shopping". */
        private fun placeBefore(at: Int): Int? = (maxOf(first, at - MOST_PLACE)..at).firstOrNull { start ->
            placeAt(start) == at + 1 || words[at].plain in LISTS && words[start].plain in PLACES &&
                (start + 1 until at).count { words[it].plain !in ARTICLES && !isPlaceName(it) } == 1
        }

        /** The word behind the name of a list that begins at [at], and has something following it: "Einkaufsliste Salz und Öl". */
        private fun listNameAt(at: Int): Int? {
            val word = words.getOrNull(at)?.plain ?: return null
            val next = words.getOrNull(at + 1)?.plain ?: return null
            val end = when {
                LIST_NAMES.any { it == word || word.length >= LONG_NAME && AssistantDayTypos.isSlip(word, it) } -> at + 1
                next in LISTS && word in BEFORE_LIST || word in LISTS && next in OF_LISTS || word == "lista" && next in OF_LISTS -> at + 2
                else -> return null
            }
            // "Einkaufsliste leeren" is about the list.
            return end.takeIf { it <= last && (it..last).none { left -> AssistantAnnounced.isOrder(words[left].plain) } }
        }

        private fun isPlaceName(at: Int) =
            words[at].plain.let { word -> word in THINGS || word in CALENDARS || THING_ENDINGS.any(word::endsWith) || word in OF_LISTS && words[at - 1].plain in LISTS }

        /** Where "erinnere mich bitte daran", or behind a place "add it", begins at the end. */
        private fun verbBehind(isPlaced: Boolean): Int? {
            var at = last
            while (at > first && (isFiller(words[at].plain) || words[at].plain in MARKS)) at--
            val word = words[at].plain
            // "Kino mit Ola am Freitag, dodaj": behind its own comma it asks by itself.
            val isApart = at > first && sentence[words[at - 1].range.last] == ','
            return at.takeIf { it > first && (it < last && isKeeping(word) || (isPlaced || isApart) && word in PUTTING) }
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
            if (left.all { isFiller(it) || it in OPENERS || it in MARKS || it in VAGUE || it in LEFTOVERS || it in HEDGES }) return false
            // A second "note" in what is left means the sentence was no "note, and here it is".
            if (!isMarked && left.any { it in THINGS }) return false
            // With the request at the end the front may be anything: "Gib mir morgen eine ...".
            return isLed || isOwn || isMarked || left.none(::isFiller)
        }

        private fun trimDates() {
            if (keepsDates) return
            behindDate(first).let {
                isDated = isDated || it > first
                first = it
            }
            trimDatesBehind()
        }

        private fun trimDatesBehind() {
            if (keepsDates || first > last) return
            val before = beforeDate(last)
            // "Müll rausbringen jeden Montag": half of that would be a lie.
            if (before < first || words[before].plain !in EVERY) {
                isDated = isDated || before < last
                last = before
            }
        }

        private fun startsWith(wanted: List<String>): Boolean =
            first + wanted.size <= last && wanted.indices.all { words[first + it].plain == wanted[it] }

        private fun cut(): String? = if (first > last) null
        else sentence.substring(words[first].range.first, words[last].range.last + 1)

        /** The word behind the day and the time that begin at [at] - or [at] when none does. */
        private fun behindDate(at: Int): Int {
            if (at !in 0..last) return at
            // As much as says when and nothing else: "in einer halben Stunde", "am letzten Freitag im Monat".
            (minOf(last, at + MOST_WHEN) downTo at).firstOrNull { end ->
                val part = sentence.substring(words[at].range.first, words[end].range.last + 1).trimEnd { it in EDGES }
                // "I **am so** tired": what these few words take for the short name of a day has to be one in the sentence.
                AssistantWhen.isWhen(part, today) && AssistantShortDays.of(part).all { it.word in dateWords } && !isSpokenOf(end)
            }?.let { return it + 1 }
            var end = at
            var next = at
            var isDate = false
            while (next <= last && next >= 0 && (isDateWord(next) || words[next].plain in DATE_LINKS || isNumber(next))) {
                // "Pay **the** gardener the day after tomorrow": the first of them is none of the day.
                isDate = isDate || isDateWord(next) && words[next].plain !in ARTICLES
                if (isDate && (words[next].plain !in DATE_LINKS || isDateWord(next))) end = next + 1
                next++
            }
            return if (isDate) end else at
        }

        /** The word before the day and the time that end at [at] - or [at] when none does. */
        private fun beforeDate(at: Int): Int =
            ((maxOf(first, at - MOST_BEFORE)..at).firstOrNull { behindDate(it) == at + 1 } ?: return at) - 1

        private fun isNumber(at: Int) = words[at].plain.let {
            // "Trag Sport um acht **ein**".
            it.all(Char::isDigit) || AssistantTimes.isHour(it) && (it != "ein" || words.getOrNull(at + 1)?.plain in OCLOCK)
        }

        /** A word that says when by itself or by the word beside it: "8" does behind "um" only. */
        private fun isDateWord(at: Int): Boolean {
            val word = words[at].plain
            val before = words.getOrNull(at - 1)?.plain
            val behind = words.getOrNull(at + 1)?.plain
            return when {
                isName(at) -> false
                word.split(' ').all { it in dateWords } || word in DAY_PARTS -> true
                WRITTEN_TIME.matches(word) -> true
                word in OCLOCK || word in HALF_DAYS -> before != null && isNumber(at - 1)
                word in ONE -> before in AHEAD && behind in UNITS
                isNumber(at) -> before in CLOCK_LINKS && !isSpokenOf(at) || behind in OCLOCK || behind in HALF_DAYS || before == "halb" ||
                    behind in UNITS && before in AHEAD || before in dateWords && word.toIntOrNull()?.let { it == bareHour } == true
                // "in 10 Minuten", "za godzinę" - and not "10 Minuten dehnen".
                word in UNITS -> before in AHEAD ||
                    before != null && (isNumber(at - 1) || before in ONE) && words.getOrNull(at - 2)?.plain in AHEAD
                word == "halb" -> behind != null && isNumber(at + 1)
                else -> false
            }
        }

        /** "O **3** paczkach" is about three parcels. */
        private fun isSpokenOf(at: Int): Boolean = AssistantTimes.isSpokenOf(words.getOrNull(at - 1)?.plain, words.getOrNull(at + 1)?.plain) && isNumber(at)

        /** "The girls' night", "morning run", "wieczór gier": there the part of the day says what it is, and not when. */
        private fun isName(at: Int): Boolean {
            if (words[at].plain !in NAMING_PARTS) return false
            val before = words.getOrNull(at - 1)
            if (before != null && (before.plain in dateWords || before.plain in BEFORE_PART)) return false
            // "Quiz night" is one wherever it stands, "the parents' evening" by who has it.
            val isOwned = before != null && (words[at].plain == "night" && before.plain !in DATE_LINKS && !isNumber(at - 1) && before.plain !in FILLERS ||
                sentence.substring(before.range).trimEnd('s').lastOrNull().let { it == '\'' || it == '’' })
            val behind = words.getOrNull(at + 1)?.plain
            return isOwned || behind != null && behind !in DATE_LINKS && behind !in dateWords && !isNumber(at + 1) && sentence[words[at].range.last] != ','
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
    internal fun toInfinitive(text: String): String = when {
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

    /** What says how long something takes: "dauert zwei Stunden", "for an hour". */
    private val LASTING = words(
        "dauert dauern geht fuer etwa ungefaehr circa ca cca zirka approx approximately und es das for takes lasts take last will it about around and roughly potrwa trwa zajmie na okolo jakies i to " +
            "potrva trva bude trvat asi zhruba a braucht brauchen noch needs need another still potrzebuje jeszcze potrebuje jeste"
    )

    /** How many words stand before the colon of "Neue Reise: Lissabon". */
    private const val MOST_LABEL = 3

    /** Parts of the day that are a noun as well: "games night". */
    private val NAMING_PARTS = words("evening morning afternoon night wieczor")
    private val BEFORE_PART = words("in the this that every each at by tomorrow yesterday last all late good w ten kazdy dobry na")
    private val OF_BOOKS = words("club fair launch signing reading group shop shelf swap report review sale festival")

    /** What a list is called in one word, and what stands before the word for it. */
    private val LIST_NAMES = words(
        "einkaufsliste einkaufszettel aufgabenliste packliste wunschliste merkliste merkzettel todoliste besorgungsliste"
    )
    private val BEFORE_LIST = words("shopping grocery groceries packing task todo wish nakupni")
    private const val LONG_NAME = 8

    /** How many words the receiver of a message takes: "Schreib meiner Schwester Anna, dass". */
    private const val MOST_RECEIVER = 3

    /** Who has to do it, said before what is to be done: "Ich muss noch", "I still have to". */
    private val HAVING_TO = Regex(
        """^(?:(?:ich|wir)\s+(?:muss|müssen|soll|sollte|sollten|sollen)|(?:i|we)\s+(?:still\s+|really\s+|also\s+)*(?:have to|need to|must|should|gotta|have got to)|""" +
            """(?:jeszcze\s+)?(?:muszę|musimy|powinnam|powinienem)|(?:ještě\s+)?(?:musím|musíme|měl bych|měla bych))\s+""" +
            """(?:(?:noch|mal|unbedingt|dringend|auch|jeszcze|ještě|still|remember to|not forget to)\s+)*""", RegexOption.IGNORE_CASE
    )
    private val THERE = setOf("zu", "zum", "zur", "ins")
    private val STILL = Regex("""\s+(?:noch|unbedingt|dringend)\s+""")

    /** How many words before the end of a sentence the day it ends with may begin. */
    private const val MOST_BEFORE = 14

    /** How many words more than its first a day with its time takes: "am letzten Freitag im Monat um halb acht". */
    private const val MOST_WHEN = 8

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
            "remind notif alert przypomn przypomin powiadom zanotu zapisz zapisa zapomn zapamiet pripom upozorn poznamen zapis zapsa zapom " +
            "nezapom zapamat pamieta pamatova napisa napsa"
    )
    private val KEEPING_EXACT =
        words("merk merke merken denk denke trag trage note remember forget write jot ping nudge napisz napis")

    /** The verbs of telling somebody something, which name the receiver first. */
    private val TELLING = words("schreib schick send sag tell write text message napis wyslij powiedz posli rekni frag ask zapytaj spytaj zeptej")
    private val ASKING = words("frag ask zapytaj spytaj zeptej")
    private val WHETHER = words("ob if whether czy jestli zda wann wo was wie when where what how kiedy gdzie co jak kdy kde")

    /** "Gib Lisa Bescheid", "let my boss know", "daj mamie znać". */
    private val GIVING = words("gib let daj dej")
    private val KNOWN = words("bescheid know znac vedet")
    private val ONESELF = words("mir mich uns me us mi nam mne")

    /** Who they are when they have no name: "Schreib Mama", "tell my boss", "napiš jí". */
    private val PEOPLE = words(
        "mama mami mutti papa papi vati oma opa omi opi tante onkel chef chefin ihr ihm ihnen " +
            "mum mom mommy dad daddy grandma grandpa boss her him them everyone " +
            "mamie tacie babci dziadkowi szefowi szefowej jej jemu mu im mame tate babicce dedovi sefovi sefove ji jim"
    )
    private val OF_MINE = words("mein meine meinen meinem meiner unser unsere unserem unserer my our mojej mojemu moje memu me nasemu nasi")
    private val SAYING = words("saying says")
    private val MESSAGES = words("nachricht sms mail bescheid message text note word wiadomosc zprave zpravu znac know vedet")

    /** Verbs that put something on a day: with one beside them they need no list to put it on. */
    private val PLANNING = words("schedule book plan plane buch buche put pencil block reserve reservier reserviere blockier blockiere zaplanuj umow zarezerwuj naplanuj objednej rezervuj")

    /** "Put the bins out tomorrow" plans nothing. */
    private val AWAY = words("out off on away weg aus raus")

    /** Verbs that put a thing somewhere; alone they may mean a lamp. */
    private val PUTTING = words(
        "mach mache leg lege stell stelle erstell erstelle setz setze pack packe nimm fueg fuege gib sag speicher " +
            "speichere sicher halt halte add make create put take set give schedule save store keep stick enter log " +
            "dodaj dopisz utworz stworz ustaw wpisz wrzuc zrob daj pridej pripis vytvor udelej nastav uloz dej hod schmeiss hau pop chuck stick"
    )

    /** What is made, with the text following it: "Notiz Milch kaufen". */
    private val THINGS = words(
        "notiz notizen notizbuch merkzettel notizzettel memo erinnerung aufgabe aufgaben todo todos bescheid note " +
            "notes reminder task tasks notatke notatka notatki notatek notatkach przypomnienie przypomnienia zadanie " +
            "zadan znac poznamku poznamka poznamky poznamek poznamkach pripominku pripominka upominku ukol ukolu " +
            "ukoly vedet"
    ) + "to do" + "to dos"

    /** What is made as well, and is the content where more is said of it: "Termin beim Zahnarzt". */
    private val MADE = words(
        "termin nachricht appointment event message spotkanie wizyte wydarzenie wiadomosc schuzku udalost zpravu"
    )
    private val OF_MADE = words(
        "mit bei beim zum zur fuer wegen von vom im in am an ans bezueglich with at for about to on of z ze u w we na do o s se v ve k ke"
    )
    private val LISTS = setOf("list", "liste", "listy", "liscie", "seznam", "seznamu")

    /** Where an appointment is put: "in den Kalender", "to my calendar", "do kalendarza". */
    private val CALENDARS = words(
        "kalender terminkalender calendar diary agenda kalendarz kalendarza kalendarzu kalendar kalendare kalendari diare"
    )

    /** What a Slavic list is of: "do listy zakupów". */
    private val OF_LISTS = words("zakupow sprawunkow nakupu nakupy")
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
    private val TITLED = listOf("mit dem titel", "with the title", "to self", "to myself", "an mich selbst").map { it.split(' ') }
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

    /** What leads from the day to the thing: "am Freitag und zwar beim Friseur". */
    private val LEADING = words("so und zwar beim bei zum zur zwecks thema and it s its at with u do i to a je")

    /** Behind a time it says that it is not meant to the minute: "so um halb sechs rum". */
    private val ROUGHLY = words("rum herum ish or so")

    /** Who says this says how sure they are of the day, and not what it is about. */
    private val HEDGES = words(
        "ich denke denk glaube glaub schaetze waere wuerde gut passt geht ginge kann koennte vielleicht eventuell etwa ungefaehr circa besten egal weiss " +
            "keine ahnung sagen sag erst schon nur wir das ist wohl nehmen nimm lieber eher mir oder wenn moeglich spaetestens irgendwann " +
            "i think guess maybe perhaps probably would be good works fine best suits about roughly let say don know not sure if possible or " +
            "mysle chyba moze bedzie dobrze pasuje najlepiej nie wiem lub albo myslim asi mozna bude dobre nejlepe nevim nebo hodi"
    )

    /** Politeness and leftovers at the end. */
    private val TAILS = words("bitte danke please thanks prosze prosim mal werden dziekuje diky und and")
    private val PARTICLES = words("auf ein an hinzu vor down")
    private val PLACES = words("auf in im ins zu zur zum als to on as do na jako w v")

    /** What a list is called after what is on it. */
    private val ON_LISTS = words(
        "einkauf einkaeufen einkaeufe warenkorb besorgungen todos shopping groceries basket cart jobs chores errands zakupow zakupy sprawunkow koszyka obowiazkow nakup nakupu nakupy kosiku"
    )
    private val PURPOSE = words("als as jako")

    /** Said between the verb and the thing in some places: "trag ma für Freitag ...". */
    private val SPOKEN_FILLERS = words("ma amal mol moi halt eben grad gschwind flott")
    private val BLOCKING = words("block reserve blocke blockier blockiere")
    private val FOR = words("fuer for na pro dla")
    private val ONE_OF_MANY = words("minute hour")
    private val STARTING = words("starting ab od")
    private const val MOST_LENGTH = 5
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
