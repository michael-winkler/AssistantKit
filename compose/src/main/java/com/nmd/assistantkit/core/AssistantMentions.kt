package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * What a sentence leaves out because it was said a moment ago: "Such die Notiz über den Urlaub" -
 * "Lösch **sie**", "Ruf Anna an" - "und schick **ihr** eine Nachricht", "Setz Milch auf die Liste" -
 * "und Butter".
 *
 * **Put back in, not guessed at.** A person who hears "lösch sie" replaces the "sie" and then
 * understands "lösch die Notiz über den Urlaub". That is what happens here: the words of the last
 * request go where the short word stood, and the whole sentence is read like any other. So the
 * reading is as good as that of a sentence said in full - and the host gets a request that names
 * the note, the person and the thing instead of an "it" nobody can look up.
 *
 * Only the **last** request is looked at. What was said three turns ago is not what "it" means.
 */
internal object AssistantMentions {

    /**
     * What a sentence means with the words it points back at written out.
     *
     * @property requests the likeliest first.
     * @property isBare the sentence names nothing itself: "öffne sie". What it seems to say without
     * them is an accident of its verb.
     * @property isToPerson something is to be done to the person who was meant: "schreib ihm lieber".
     * @property isVerbAlone there is nothing but the order itself: "stopp", "lies vor".
     */
    class Resolved(
        val requests: List<String>,
        val isBare: Boolean,
        val isToPerson: Boolean = false,
        val isVerbAlone: Boolean = false
    )

    /**
     * [query] with the words it points back at written out - `null` where it points at nothing.
     *
     * @param said the last request.
     * @param topic what that was about.
     */
    fun resolved(
        query: String,
        said: String,
        topic: AssistantSkill,
        index: AssistantIndex,
        today: LocalDate
    ): Resolved? {
        // "Cancel that one" is "cancel that".
        val words = wordsOf(query).let { all -> all.filterIndexed { i, it -> it.plain !in ONE || all.getOrNull(i - 1)?.plain !in SHOWN } }
        if (words.isEmpty() || said.isBlank()) return null
        val earlier = Earlier(said, topic, index, today)
        // "Und erinnere mich eine Stunde vorher" - before what, was said last.
        val says = AssistantContents.named(query, today = today)?.let(::wordsOf).orEmpty()
        if (topic.writes && words.last().plain in BEFOREHAND &&
            words.any { it.plain in UNITS || AssistantContents.keeps(listOf(it.plain)) } &&
            says.all { isValue(it.plain) || it.plain in UNITS || it.plain in BEFOREHAND || it.plain in ARTICLES || it.plain in CLOCK_WORDS }
        ) {
            return earlier.occasion?.let { Resolved(listOf("$query ${OF.getValue(index.language)} $it"), isBare = false) }
        }
        val place = index.skills.firstOrNull { it.skill.module == topic.module && it.skill.ability == AssistantAbility.OPEN }
            ?.takeIf { topic.module != null }?.title
        if (place != null && asksWhatIsThere(words)) {
            return Resolved(listOf(SHOW.getValue(index.language) + " " + place), isBare = true)
        }
        val door = place?.takeIf { words.any { word -> isVerb(word, topic, index) || word.plain in READING } }
        // "Zeig mir alle": all of what the talk is about.
        val all = words.indexOfLast { it.plain in ALL }
        val at = words.indices.firstOrNull { pointsBack(words, it, index) }
        val isAll = all >= 0 && at == null && words.filterIndexed { i, _ -> i != all }
            .all { it.plain in index.stopWords || AssistantEngine.isVerb(it.plain, index) }
        if (door != null && isAll) {
            val named = words.take(all + 1).map { it.text } + door + words.drop(all + 1).map { it.text }
            return Resolved(listOf(named.joinToString(" ")), isBare = true)
        }
        if (at == null) return callsNobody(words, query, index, today)?.let { earlier.person }
            ?.let { Resolved(listOf("$it $query"), isBare = false) }
            ?: verbAlone(words, topic, index)?.let { verb ->
                val (order, rest) = words.take(verb + 1).map { it.text } to words.drop(verb + 1).map { it.text }
                Resolved(
                    listOfNotNull(earlier.thing, door).map { (order + it + rest).joinToString(" ") }, isBare = true, isVerbAlone = true
                )
            }

        val word = words[at].plain
        // "Mach daraus eine Aufgabe" names what is to become of it, and wants the words themselves.
        if (word in OUT_OF_IT) return (earlier.content ?: earlier.thing)?.let { mention ->
            val order = words.filterIndexed { i, it -> i != at && it.plain !in BREATHS }.joinToString(" ") { it.text }
            Resolved(listOf("$order: $mention"), isBare = false)
        }
        val preposition = JOINED[word]
        val isPersonal = words.any { AssistantContents.isSaidToSomebody(it.plain) }
        // "Leer sie", "lies sie vor": right in front of it at the beginning stands the verb.
        val rest = words.filterIndexed { i, _ -> i != at && !(at == 1 && i == 0) }
            .filterNot { isVerb(it, topic, index) || it.plain in ALL || it.plain in AGAIN || it === words.last() && it.plain in PARTICLES }
        val besides = AssistantSemantics.read(rest.joinToString(" ") { it.text }, index, today)
        val names = AssistantSemanticCategory.SUBJECT in besides
        val isBare = !names && AssistantSemanticCategory.UNKNOWN !in besides
        val things = (if (names) listOf(earlier.content, earlier.thing) else listOf(earlier.thing, earlier.content)) + door
        // "Only the open ones": the article is there already.
        if (word in ONES) return Resolved(things.filterNotNull().map { mention ->
            val bare = mention.split(' ').dropWhile { AssistantEngine.normalize(it) in ARTICLES || AssistantEngine.normalize(it) in OWNERS }
            words.map { it.text }.toMutableList().apply { this[at] = bare.joinToString(" ") }.joinToString(" ")
        }, isBare)
        val meant = when {
            word in THINGS[index.language].orEmpty() && word !in PEOPLE || preposition != null -> things
            word !in THINGS[index.language].orEmpty() -> listOf(earlier.person)
            isPersonal || earlier.isSaidToSomebody -> listOf(earlier.person) + things
            else -> things + earlier.person
        }
        return Resolved(meant.filterNotNull().distinct().map { mention ->
            val written = if (preposition == null) mention else "$preposition $mention"
            (words.take(at).map { it.text } + (written + words[at].mark) + words.drop(at + 1).map { it.text })
                .joinToString(" ")
        }, isBare, isToPerson = isPersonal && earlier.person != null && meant.first() == earlier.person)
    }

    /**
     * The last request once more with another thing in it: "Setz Milch auf die Einkaufsliste" - "und
     * Butter", "Wann hat Anna Geburtstag" - "und Peter?", "Ruf Peter an" - "nein, Lisa". `null` where
     * [query] is no such thing: it has to be joined to what was said or take it back, and bring a
     * name or a noun and nothing else.
     */
    fun more(query: String, said: String, topic: AssistantSkill, index: AssistantIndex, today: LocalDate): String? {
        val words = wordsOf(query)
        // "Schreib noch Hecke schneiden dazu".
        if (topic.writes && words.any { it.plain in ADDED }) return AssistantContents
            .text(words.filterNot { it.plain in ADDED }.joinToString(" ") { it.text }, today = today)
            ?.let { instead(Earlier(said, topic, index, today).content, it, said) }

        fun joins(word: Word) =
            word.plain in AND[index.language].orEmpty() || word.plain in TOO || word.plain in THEN || word.plain in INSTEAD

        val isJoined = words.firstOrNull()?.let(::joins) == true || words.lastOrNull()?.plain in TOO
        // What is to be written down is never asked for: "und das Wetter?" is another question.
        if (!isJoined || said.isBlank() || topic.writes && '?' in query) return null
        val left = words.dropWhile(::joins).dropLastWhile { it.plain in TOO || it.plain in PLEASE }
        val dates = AssistantPeriods.words(query, today)
        val meaning = AssistantSemantics.read(left.joinToString(" ") { it.text }, index, today).categories
        // "Und lösch die Notiz" is an order of its own.
        if (meaning.any { it in ORDERS || it.isCreating }) return null
        val asks = AssistantEngine.asksQuestion(left.joinToString(" ") { it.text }.trimEnd('?'), index.language)
        if (left.isEmpty() || left.size > MOST_WORDS || asks || left.any {
                it.plain in dates || it.plain.any(Char::isDigit) || AssistantEngine.isVerb(it.plain, index) ||
                    AssistantSemantics.isNegation(it.plain, index) || AssistantContents.keeps(listOf(it.plain)) ||
                    it.plain in THINGS[index.language].orEmpty() && it.plain !in ARTICLES
            }
        ) return null

        val earlier = Earlier(said, topic, index, today)
        val linked = left.takeWhile { it.plain in LINKS }
        val rest = left.drop(linked.size).dropWhile { it.plain in SOME }
        val hasArticle = rest.firstOrNull()?.plain in ARTICLES
        val noun = (if (hasArticle) rest.drop(1) else rest).joinToString(" ") { it.text }.trim(*MARKS).replace(OWNED, "")
        // "Und das Wetter" after the shopping list is as little for it as it was before.
        if (noun.isBlank() || index.scopeModel.outside(noun) > SURELY_OUTSIDE) return null
        // "Wie ist die Nummer von Anna" - "und das Wetter": a name has no article.
        // Only "nein, die Lisa" has one, where somebody was called and it is somebody else.
        val isCorrected = earlier.isSaidToSomebody && words.first().plain in INSTEAD
        val person = earlier.person
            ?.takeIf { !hasArticle || isCorrected || linked.isNotEmpty() && linked.last().plain == earlier.before(it) }
        val content = earlier.content?.takeIf { topic.writes }
        // "Schreib Peter, dass ich später komme" - "und Lisa auch": another person, not another message.
        val old = (if (earlier.isSaidToSomebody) person ?: content else content ?: person) ?: return null
        return instead(old, noun, said)
    }

    /**
     * The last request with what was wrong in it put right: "nicht Fritz, Franz", "Franz, nicht Fritz", "not flour but
     * sugar". What is said no to has to stand in there word for word - "nicht heute, bitte" puts nothing right.
     */
    fun replaced(query: String, said: String): String? {
        val words = wordsOf(query)
        val no = words.indices.singleOrNull { words[it].plain in NOT } ?: return null
        val before = wordsOf(said).map { it.plain }
        fun isSaid(range: IntRange) = before.windowed(range.last - range.first + 1).any { it == range.map { at -> words[at].plain } }
        // "Nicht **an** Fritz, **an** Franz": the last request may have done without the small word.
        val from = (no + 1..minOf(no + 2, words.lastIndex)).firstOrNull { isSaid(it..it) } ?: return null
        val small = words.subList(no + 1, from).map { it.plain }
        val behind = (from..words.lastIndex).last { isSaid(from..it) }
        // "Nein, auf sieben": that there was an "auf" before says nothing.
        if (small.any { it !in SMALL && it !in RATHER } || (from..behind).all { words[it].plain in SMALL }) return null
        // The right one stands behind the wrong one, or else in front of the "no".
        val new = words.drop(behind + 1).ifEmpty { words.take(no) }.filter { it.plain !in RATHER }.dropWhile { it.plain in small }
        if (new.isEmpty() || new.size > MOST_NEW || new.all { it.plain in before } || new.any { it.plain in before && it.plain !in SMALL }) return null
        // As a word of its own: whoever wants no "Eis" may still want the "Reis".
        val old = Regex.escape(words.subList(from, behind + 1).joinToString(" ") { it.text.trim(*MARKS) })
        return Regex("(?<![\\p{L}\\d])$old(?![\\p{L}\\d])", RegexOption.IGNORE_CASE).find(said)
            ?.let { said.replaceRange(it.range, new.joinToString(" ") { word -> word.text.trim(*MARKS) }) }
    }

    /** Whether [query] is a no and a single name, "nein, Lisa": the last one was the wrong one. */
    fun isAnotherName(query: String): Boolean = wordsOf(query).let { words ->
        words.size == 2 && words[0].plain in INSTEAD && words[1].text.first().isUpperCase()
    }

    private fun instead(old: String?, new: String, said: String): String? {
        val place = said.indexOf(old ?: return null, ignoreCase = true).takeIf { it >= 0 } ?: return null
        return said.replaceRange(place, place + old.length, new)
    }

    /**
     * The last request the other way round: "Mach dunkel" - "doch lieber wieder hell", "Schalte den Ton
     * aus" - "und jetzt wieder an". `null` where [query] says more than that or the opposite was not said.
     */
    fun opposite(query: String, said: String): String? {
        val word = wordsOf(query).filter { it.plain !in CHANGING }.singleOrNull() ?: return null
        val other = wordsOf(said).firstOrNull { it.plain in OPPOSITES[word.plain].orEmpty() } ?: return null
        return instead(other.text.trim(*MARKS), word.text.trim(*MARKS), said)
    }

    /** How much of what was just written down: "Setz Milch auf die Einkaufsliste" - "zwei Liter". */
    fun amount(query: String, said: String, topic: AssistantSkill, index: AssistantIndex, today: LocalDate): String? {
        val words = wordsOf(query).filter { it.plain !in PLEASE && it.plain !in OF_IT }
        if (!topic.writes || words.size !in 2..MOST_WORDS || words.last().plain !in QUANTITIES || !isValue(words.first().plain)) return null
        if (words.any { !isValue(it.plain) && it.plain !in QUANTITIES }) return null
        val content = Earlier(said, topic, index, today).content?.takeIf { it.none(Char::isDigit) } ?: return null
        return instead(content, words.joinToString(" ") { it.text.trim(*MARKS) } + " " + content, said)
    }

    /** The thing [said] was about without what was to be done with it: "Aufgabe Fenster putzen". */
    fun thing(said: String, topic: AssistantSkill, index: AssistantIndex, today: LocalDate): String? =
        Earlier(said, topic, index, today).thing

    /**
     * The last request with another number or time in it: "Stell einen Wecker auf sieben" - "lieber
     * halb acht", "Timer auf 10 Minuten" - "mach 15 draus", "Set an alarm for seven" - "make it
     * eight". `null` where [query] says anything else, or where there was no number to change.
     *
     * What else was said stays: "nein, um acht" after "Erinnere mich um sieben an den Müll" is
     * still about the bins.
     */
    fun changed(query: String, said: String, today: LocalDate): String? {
        shifted(query, said)?.let { return changed(it, said, today) }
        quartered(query, said)?.let { return changed(it, said, today) }
        val all = wordsOf(query)
        // "Am Samstag aber erst um neun" changes the day and the time.
        val days = AssistantPeriods.words(query, today)
        val (day, time) = all.withIndex().partition { (i, it) -> it.plain in days || it.plain in DAY_LINKS && all.getOrNull(i + 1)?.plain in days }
        if (day.isNotEmpty() && time.any { isValue(it.value.plain) }) {
            val timed = changed(time.joinToString(" ") { it.value.text }, said, today)?.let(::wordsOf) ?: return null
            // The "am" of "am Freitag" goes with the day it stood for.
            val old = AssistantPeriods.words(said, today)
            val bare = timed.filterIndexed { i, it -> it.plain !in DAY_LINKS || timed.getOrNull(i + 1)?.plain !in old }.joinToString(" ") { it.text }
            return AssistantContextResolver.followUpQuery(AssistantContext(query = bare), day.joinToString(" ") { it.value.text }, today)
        }
        val from = all.indexOfFirst { isValue(it.plain) }.takeIf { it >= 0 } ?: return changedDay(all, query, said, today)
        val to = all.indexOfLast { isValue(it.plain) }
        val first = (from downTo 1).firstOrNull { !isClock(all, it - 1) && all[it - 1].plain !in CLOCK_LINKS } ?: 0
        val last = (to until all.lastIndex).firstOrNull { !isClock(all, it + 1) && all[it + 1].plain !in UNITS } ?: all.lastIndex
        if ((all.take(first) + all.drop(last + 1)).any { it.plain !in CHANGING }) return null
        if ((from..to).any { !isValue(all[it].plain) && !isClock(all, it) && all[it].plain !in UNITS }) return null

        val dates = AssistantPeriods.words(said, today)
        val words = wordsOf(said)
        fun isOld(at: Int) = words[at].plain.let { isValue(it) && it !in dates } || isClock(words, at)
        val start = words.indices.firstOrNull { at ->
            isOld(at) && isValue(words[at].plain) && (at > 0 && (words[at - 1].plain in CLOCK_LINKS || isClock(words, at - 1)) ||
                words.getOrNull(at + 1)?.plain.let { it in UNITS || it in CLOCK_WORDS })
        }
        // "Remind me to water the plants" - "actually at six": there was no time yet.
        if (start == null) return (said.trim() + " " + all.subList(first, last + 1).joinToString(" ") { it.text })
            .takeIf { all[first].plain in CLOCK_LINKS && words.none { isValue(it.plain) } }
        val oldFirst = (start downTo 1).firstOrNull { !isClock(words, it - 1) } ?: 0
        var oldLast = (start until words.lastIndex).firstOrNull { !isOld(it + 1) } ?: words.lastIndex
        val new = all.subList(first, last + 1).dropWhile { it.plain in CLOCK_LINKS }
        if (new.any { it.plain in UNITS } && words.getOrNull(oldLast + 1)?.plain in UNITS) oldLast++
        return (words.take(oldFirst).map { it.text } + new.map { it.text.trim(*MARKS) } + words.drop(oldLast + 1).map { it.text })
            .joinToString(" ")
    }

    /**
     * [query] with what it leaves out of the last request, for a host that sees only this one: the "zehn Minuten" of
     * "fürs Gemüse genauso lang", the thing that is "längst gemacht".
     *
     * @param meant what the sentence turned out to be for, after [said] was for [topic].
     */
    fun completed(query: String, said: String, topic: AssistantSkill, meant: AssistantSkill, index: AssistantIndex, today: LocalDate): String {
        val isSame = meant.id == topic.id
        val missing = if (isSame) newest(said, today).takeIf { newest(query, today) == null }
            // What brings a word of its own says itself what it is about.
            else thing(said, topic, index, today).takeIf {
                AssistantAims.isDone(AssistantEngine.tokenize(query)) || AssistantSemantics.read(query, index, today).tokens.none { it.category == AssistantSemanticCategory.UNKNOWN }
            }
        return if (missing.isNullOrBlank()) query else "$missing $query"
    }

    /**
     * The day and the time [query] ends up with, and nothing else of it: the "Dienstag um elf" of "Montag klappt es
     * doch nicht, sagen wir Dienstag um elf". For a sentence that is known to change what was said before and
     * says why as well. A value it says no to is not the new one, wherever it stands: "lieber um neun, nicht um acht".
     * `null` where it names neither.
     */
    fun newest(query: String, today: LocalDate): String? {
        val words = wordsOf(query)
        val days = AssistantPeriods.words(query, today)
        fun isDay(at: Int) = words[at].plain in days || words[at].plain in DAY_LINKS && words.getOrNull(at + 1)?.plain in days
        fun isTime(at: Int): Boolean = !isDay(at) && (isValue(words[at].plain) || isClock(words, at) ||
            words[at].plain in UNITS && at > 0 && isValue(words[at - 1].plain) ||
            words[at].plain in CLOCK_LINKS && words.getOrNull(at + 1)?.plain.let { it != null && (isValue(it) || it in CLOCK_WORDS) })
        val isRefused = words.any(::isNo)
        // "Friday, 3 March" is one day, and in "make it Monday, Friday doesn't work" there are two.
        fun isOn(at: Int, isIn: (Int) -> Boolean) = at > 0 && isIn(at - 1) && !(isRefused && words[at - 1].mark.isNotEmpty())
        fun runsOf(isIn: (Int) -> Boolean): List<IntRange> = words.indices.filter { isIn(it) && !isOn(it, isIn) }
            .map { from -> from..((from until words.lastIndex).firstOrNull { !isIn(it + 1) || !isOn(it + 1, isIn) } ?: words.lastIndex) }
        val runs = runsOf(::isDay) to runsOf(::isTime).filter { run -> run.any { isValue(words[it].plain) } }
        val refused = refused(words, (runs.first + runs.second).sortedBy { it.first })
        // "An hour is too much, take twenty minutes": what is said of the old value stands in front of the new one.
        return listOfNotNull(runs.first.lastOrNull { it !in refused }, runs.second.lastOrNull { it !in refused }).ifEmpty { return null }
            .sortedBy { it.first }.joinToString(" ") { run -> run.joinToString(" ") { words[it].text.trim(*MARKS) } }
    }

    /**
     * Those of the [values] a sentence says no to: the one right behind the "no" - "**nicht um acht**, um neun" - or
     * else the one it is said of, "**Montag** klappt es doch **nicht**". Only within a clause.
     */
    private fun refused(words: List<Word>, values: List<IntRange>): Set<IntRange> {
        val clause = words.runningFold(0) { sum, word -> if (word.mark.isEmpty()) sum else sum + 1 }
        return words.indices.filter { isNo(words[it]) }.mapNotNull { no ->
            val here = values.filter { clause[it.first] == clause[no] }
            val before = here.lastOrNull { it.last < no }
            val behind = here.firstOrNull { it.first > no }
            if (behind != null && (before == null || behind.first == no + 1 && before.last == no - 1)) behind else before
        }.toSet()
    }

    /**
     * The new value where [query] only says how far it is from the old one: "zehn Minuten früher"
     * after "Stell den Wecker auf halb sieben" is "um 06:20", "verlänger um fünf" after ten minutes
     * "15 Minuten". `null` where it says something else or there is nothing to move.
     */
    private fun shifted(query: String, said: String): String? {
        val words = wordsOf(query)
        val signs = words.mapNotNull { SHIFTS[it.plain] }.distinct()
        val sign = signs.singleOrNull() ?: return null
        val isLater = words.any { it.plain in ON_THE_CLOCK }
        val known = wordsOf(said).map { it.plain }
        val by = AssistantDurations.targetRanges(query).firstOrNull()?.let { query.substring(it) }
        val counted = by?.let(::wordsOf).orEmpty().map { it.plain }
        val isOnlyThat = words.all { word ->
            val plain = word.plain
            plain in counted || plain in SHIFTS || plain in CHANGING || plain in UNITS || plain in SHIFT_LINKS ||
                isValue(plain) || plain in known
        }
        if (!isOnlyThat) return null
        val time = AssistantTimes.times(said).ifEmpty {
            // "Stell den Wecker auf sieben": an hour alone, and it is a time because it is one of an alarm.
            wordsOf(said).zipWithNext().filter { (link, hour) -> link.plain in CLOCK_LINKS && AssistantTimes.isHour(hour.plain) }
                .flatMap { (_, hour) -> AssistantTimes.times("um ${hour.plain}") }
        }.singleOrNull()
        val length = AssistantDurations.targetRanges(said).takeIf { it.isNotEmpty() }?.let { AssistantDurations.target(said) }
        val minutes = by?.let(AssistantDurations::target)
            // "Noch fünf dazu": minutes, as the length it belongs to was counted in them.
            ?: words.mapNotNull { AssistantNumbers.of(it.plain) }.singleOrNull()?.takeIf { length != null && !isLater } ?: return null
        return when {
            isLater && time != null -> java.time.LocalTime.parse(time).plusMinutes(sign * minutes.toLong()).let { "um $it" }
            !isLater && length != null -> (length + sign * minutes).takeIf { it > 0 }?.let {
                "$it " + (MINUTES_AS_SAID.find(query) ?: MINUTES_AS_SAID.find(said))?.value.orEmpty().ifEmpty { "Minuten" }
            }
            else -> null
        }
    }

    /** "Mach **viertel nach** draus": the hour that was said before, "halb sieben" and "sieben" alike. `null` where one is said now. */
    private fun quartered(query: String, said: String): String? {
        val words = wordsOf(query)
        val at = words.indexOfFirst { it.plain in CLOCK_WORDS && it.plain != "uhr" }.takeIf { it >= 0 && words.getOrNull(it + 1)?.plain in CLOCK_JOINTS } ?: return null
        if (words.any { isValue(it.plain) }) return null
        val hour = wordsOf(said).lastOrNull { AssistantTimes.isHour(it.plain) }?.text?.trim(*MARKS) ?: return null
        return (words.take(at + 2).map { it.text } + hour + words.drop(at + 2).map { it.text }).joinToString(" ")
    }

    /** The same for a day: "Erinnere mich heute Abend an die Tabletten" - "mach morgen draus", "und morgen Abend auch". */
    private fun changedDay(all: List<Word>, query: String, said: String, today: LocalDate): String? {
        // "Wie viel habe ich diesen Monat ausgegeben" - "und letzten?"
        val which = all.filter { it.plain !in CHANGING && it.plain !in DAY_LINKS }.singleOrNull()?.takeIf { word -> WHICH.any(word.plain::startsWith) }
        if (which != null) {
            val span = wordsOf(said).lastOrNull { it.plain in SPANS } ?: return null
            val new = which.text.trim(*MARKS) + " " + span.text.trim(*MARKS)
            return AssistantContextResolver.followUpQuery(AssistantContext(query = said), new, today)
        }
        val days = AssistantPeriods.words(query, today)
        if (days.isEmpty() || all.none { it.plain in MAKE || it.plain in TOO || AssistantContents.isDayPart(it.plain) }) return null
        val isOnly = all.all { it.plain in days || it.plain in CHANGING || it.plain in DAY_LINKS || AssistantContents.isDayPart(it.plain) }
        if (!isOnly) return null
        val new = all.filter { it.plain !in CHANGING }.joinToString(" ") { it.text }
        return AssistantContextResolver.followUpQuery(AssistantContext(query = said), new, today)
    }

    /** Whether the word at [at] is said around a time: the "halb" of "halb acht", the "quarter to" of "quarter to seven". */
    private fun isClock(words: List<Word>, at: Int): Boolean = words[at].plain in CLOCK_WORDS ||
        words[at].plain in CLOCK_JOINTS && at > 0 && (words[at - 1].plain in CLOCK_WORDS || isValue(words[at - 1].plain))

    /** Whether [word] is a number or a time: "15", "7:30", "acht". */
    private fun isValue(word: String) =
        word.firstOrNull()?.isDigit() == true || AssistantTimes.isHour(word) || word in NUMBERS || AssistantNumbers.isNumber(word) && word !in ARTICLES

    /** One word of a sentence, the way it was written, the way it is compared and the mark behind it. */
    private class Word(val text: String, val plain: String) {
        val mark: String get() = text.takeLastWhile { it in MARKS }
    }

    private fun wordsOf(text: String): List<Word> = text.trim().split(SPACE)
        .map { Word(it, AssistantEngine.normalize(it.replace(OWNED, "$1")).trim()) }.filter { it.plain.isNotEmpty() }

    private fun isVerb(word: Word, topic: AssistantSkill, index: AssistantIndex) =
        AssistantEngine.isVerb(word.plain, index) || AssistantEngine.isCalledWith(word.plain, topic, index)

    /**
     * Whether the word at [at] stands for something said before: "lösch **das**", and neither "das
     * Licht aus" nor "erinnere mich **daran**, dass ...", which says itself what it is.
     */
    private fun pointsBack(words: List<Word>, at: Int, index: AssistantIndex): Boolean {
        val word = words[at].plain
        val behind = words.drop(at + 1)
        val isLast = behind.firstOrNull()?.plain
            ?.let {
                it in index.stopWords || it in TOO || it in ALL || it in AGAIN || AssistantEngine.isVerb(it, index) ||
                    behind.size == 1 && it in PARTICLES
            } ?: true
        return when {
            word in OUT_OF_IT -> true
            // "Wie spät ist es", "gibt es", "what time is it": nobody and nothing is meant.
            word in NOTHING && (words.getOrNull(at - 1)?.plain in SAID_OF_NOTHING || behind.firstOrNull()?.plain in SAID_OF_NOTHING) -> false
            word in JOINED -> words[at].mark.isEmpty() && behind.all { it.plain in index.stopWords }
            words.take(at).any { it.plain in CLAUSES || it.mark.isNotEmpty() } -> false
            word in ARTICLES -> word in THINGS[index.language].orEmpty() && isLast
            // "Können Sie mir die Aufgaben zeigen", "Öffnen Sie die Liste".
            word == "sie" && words.getOrNull(at - 1)?.plain?.endsWith("en") == true -> false
            else -> word in THINGS[index.language].orEmpty() || word in PERSONS[index.language].orEmpty()
        }
    }

    /** "Was steht da jetzt alles drauf", "what's on it now": the list the last thing went to. */
    private fun asksWhatIsThere(words: List<Word>): Boolean = words.first().plain in WHAT && words.indices.any { at ->
        words[at].plain in THEREIN && (at == words.lastIndex || words[at + 1].plain !in THINGS_OF_IT) ||
            words[at].plain in THINGS_OF_IT && words[at - 1].plain in ON
    }

    /** Where in [words] the order stands, if there is nothing else: "stopp", "lies mal vor". */
    private fun verbAlone(words: List<Word>, topic: AssistantSkill, index: AssistantIndex): Int? {
        val verbs = words.indices.filter { isVerb(words[it], topic, index) || words[it].plain in READING }
        val isAlone = words.indices.all { it in verbs || words[it].plain in index.stopWords || words[it].plain in PARTICLES || words[it].plain in PLEASE || words[it].plain in AGAIN }
        // "Cancel" may be a no to anything; "stop" with nothing asked stops what was started.
        val isRefusal = AssistantReferences.cancels(words.joinToString(" ") { it.text }) &&
            AssistantVocabulary.groups(index.language)[AssistantWordGroup.STOP].orEmpty().none { it == words.first().plain }
        return verbs.firstOrNull()?.takeIf { isAlone && !isRefusal }
    }

    /** "Doch lieber anrufen" - whom, was said before. The sentence itself where it names nobody. */
    private fun callsNobody(words: List<Word>, query: String, index: AssistantIndex, today: LocalDate): String? =
        query.takeIf {
            words.size <= MOST_WORDS && words.any { AssistantContents.isSaidToSomebody(it.plain) } &&
                AssistantSemantics.read(query, index, today).tokens.none {
                    it.category == AssistantSemanticCategory.UNKNOWN && it.rawValue !in ADVERBS
                } && AssistantContents.named(query, today = today) == null
        }

    /** What the last request was about, by its own words. */
    private class Earlier(val said: String, val topic: AssistantSkill, val index: AssistantIndex, val today: LocalDate) {

        private val words = wordsOf(said)
        private val meaning = AssistantSemantics.read(said, index, today)
        private val dates = AssistantPeriods.words(said, today)
        private val strange = meaning.tokens.filter { it.category == AssistantSemanticCategory.UNKNOWN }.map { it.rawValue }.toSet()
        private val known = meaning.tokens.filter { it.category == AssistantSemanticCategory.SUBJECT }.map { it.rawValue }.toSet()

        /** Whether something was done to a person: called, written to, told. */
        val isSaidToSomebody: Boolean = words.any { AssistantContents.isSaidToSomebody(it.plain) }

        /** What was to be written down: the "Milch" of "Setz Milch auf die Einkaufsliste". A question writes nothing down. */
        val content: String? = AssistantContents.named(said, today = today)
            ?.takeIf { it.isNotBlank() && !AssistantEngine.asksQuestion(said, index.language) }

        /** What was put down and when: "Zahnarzt Freitag um zehn". */
        val occasion: String?
            get() = (content ?: thing)?.let { what ->
                val time = words.filterIndexed { at, it ->
                    it.plain in dates || isValue(it.plain) && it.plain !in PARTICLES || isClock(words, at) || it.plain in CLOCK_LINKS &&
                        words.getOrNull(at + 1)?.let { next -> isValue(next.plain) || next.plain in CLOCK_WORDS } == true
                }
                (listOf(what) + time.map { it.text }).joinToString(" ")
            }

        /** Whom it was about: the "Anna" of "Ruf Anna an", the "meine Schwester" of "Schreib meiner Schwester". */
        val person: String? = run {
            val end = words.indexOfFirst { it.plain in CLAUSES || ':' in it.mark }.let { if (it < 0) words.size else it }
            // A name is one wherever it stands: "Hast du die Nummer von Peter".
            val named = (0 until end).firstOrNull {
                // ... and so is what one calls somebody: "Wann hat **Mama** Geburtstag".
                AssistantNames.isName(words[it].plain) && isStrange(words[it]) || AssistantKinds.of(words[it].plain, index.language) == AssistantKinds.Kind.RELATIVE
            }
            val start = named?.let { at ->
                (at downTo 1).firstOrNull { !isStrange(words[it - 1]) || !words[it - 1].text.first().isUpperCase() } ?: 0
            } ?: (0 until end).firstOrNull { at ->
                isStrange(words[at]) && (at == 0 || words[at - 1].plain !in ABOUT && words.getOrNull(at - 2)?.plain !in ABOUT)
            } ?: return@run null
            val last = (start until end).takeWhile { isStrange(words[it]) }.lastOrNull() ?: start
            val first = if (start > 0 && words[start - 1].plain in OWNERS) start - 1 else start
            words.subList(first, last + 1).joinToString(" ") { it.text }.replace(OWNED, "$1").trim(*MARKS)
        }

        /** The thing itself without what was to be done with it: "die Notiz über den Urlaub". */
        val thing: String? = run {
            fun isNoun(word: Word) = !isVerb(word, topic, index) && word.plain !in AUXILIARY && word.plain !in NEW && word.plain !in ASKED &&
                !AssistantEngine.asksQuestion(word.plain, index.language) && (word.plain in known || isStrange(word))
            val start = words.indexOfFirst(::isNoun).takeIf { it >= 0 } ?: return@run null
            val end = words.indexOfLast { isNoun(it) || it.plain in dates }
            // "Mein nächster Termin", "das letzte Foto": which one it is belongs to it - and which ones somebody
            // asked for, "Hab ich **ungelesene** Nachrichten". "Open tasks" may as well be an order.
            val which = (start downTo 1).firstOrNull { !isWhich(words[it - 1]) && !(isSome(words[it - 1]) && (it > 1 || !AssistantEngine.isVerb(words[0].plain, index))) } ?: 0
            val first = if (which > 0 && words[which - 1].plain.let { it in ARTICLES || it in OWNERS }) which - 1 else which
            words.subList(first, maxOf(start, end) + 1).filterNot { it.plain in AUXILIARY }
                .joinToString(" ") { it.text }.trim(*MARKS)
        }

        private fun isWhich(word: Word) = WHICH.any(word.plain::startsWith)
        private fun isSome(word: Word) = !topic.writes && SOME_OF_THEM.any(word.plain::startsWith)

        /** The word in front of [part]. */
        fun before(part: String): String? =
            wordsOf(said.substringBefore(part)).lastOrNull { it.plain !in ARTICLES }?.plain

        private fun isStrange(word: Word) = word.plain in strange && word.plain !in AUXILIARY && word.plain !in ASKED &&
            !isVerb(word, topic, index) && !AssistantEngine.asksQuestion(word.plain, index.language)
    }

    private fun words(list: String): Set<String> = list.split(' ').toSet()

    private val SPACE = Regex("""\s+""")

    /** "Peter's number" is about Peter. */
    private val OWNED = Regex("""['’]s\b(\W*)$""")
    private val MARKS = charArrayOf(',', ';', '.', ':', '!', '?')

    /** From here a word is one nobody asks this app about. */
    private const val SURELY_OUTSIDE = 0.95

    /** How many words such a short sentence has at most. */
    private const val MOST_WORDS = 5

    /** What stands for a thing ... */
    private val THINGS = mapOf(
        "de" to words("es das sie ihn die den"), "en" to words("it them this that those these ones"),
        "pl" to words("to ja je go"), "cs" to words("to ji je ho")
    )

    /** ... and what for a person. */
    private val PERSONS = mapOf(
        "de" to words("ihr ihm ihnen ihn sie er ihre ihren ihrer seine seinen seiner"),
        "en" to words("her him them she he his"),
        "pl" to words("jej jemu mu go ja jego niej niego nia nim"), "cs" to words("ji jemu mu ho jeho jeji ni nej nemu")
    )

    /** Those that may stand for either. */
    private val PEOPLE = words("sie ihn them ja go ji ho")

    private val ORDERS = setOf(
        AssistantSemanticCategory.SHOW, AssistantSemanticCategory.OPEN, AssistantSemanticCategory.SEARCH, AssistantSemanticCategory.CANCEL
    )

    /** A preposition and the thing in one word. */
    private val JOINED = mapOf(
        "daran" to "an", "dran" to "an", "darauf" to "auf", "drauf" to "auf", "damit" to "mit", "darueber" to "über",
        "dafuer" to "für", "davon" to "von"
    )
    private val ADDED = words("dazu hinzu")

    /** The other half of a German verb: "wirf die **weg**", "hak das **ab**". */
    private val PARTICLES = words("weg raus runter fort ab an aus auf vor ein zurueck")

    private val AND = mapOf("de" to words("und"), "en" to words("and"), "pl" to words("i oraz a"), "cs" to words("a i"))
    private val TOO = words("auch noch ausserdem too also as well tez takze jeszcze taky take jeste")

    private val ONES = words("ones")
    private val OUT_OF_IT = words("daraus draus")
    private val ONE = words("one ones")
    private val SHOWN = words("this that these those")

    private val BEFOREHAND = words("vorher davor before beforehand earlier wczesniej przedtem predtim predem")
    private val OF = mapOf("de" to "an", "en" to "about", "pl" to "o", "cs" to "na")

    /** What is said in passing: "mach **da lieber** eine Aufgabe draus". */
    private val BREATHS = words("da lieber doch eher besser mal")

    /** The words for looking at a list, and for what is on it. */
    private val SHOW = mapOf("de" to "zeig", "en" to "show", "pl" to "pokaż", "cs" to "ukaž")
    private val READING = words("lies lese read przeczytaj czytaj precti cti")
    private val WHAT = words("was what whats co")
    private val THEREIN = words("drauf drin darauf darin")
    private val ON = words("on in na w v")
    private val THINGS_OF_IT = words("it there niej nim ni nem")

    /** The "it" that stands for nothing and what it stands beside: "es ist", "gibt es", "is it". */
    private val NOTHING = words("es it to")
    private val SAID_OF_NOTHING = words("ist sind war gibt geht wird regnet spaet is was jest je")

    /** Which of several: "der nächste", "das letzte", by their beginnings. */
    private val WHICH = words("naechst letzt vorig next last latest previous nastepn najbliz ostatni zeszl ubiegl poprzedni przyszl dalsi pristi nejbliz posledni minul predchozi")

    /** Which of them: "ungelesene Nachrichten", "offene Aufgaben", by their beginnings. */
    private val SOME_OF_THEM = words("ungelesen neu offen unread new open nieprzeczytan nowe nowych otwart neprecten nove novych otevren")

    /** What asks for things, and is no part of what they are called. */
    private val ASKED = words(
        "welche welcher welches welchen irgendwelche which any some czy jakie jaki jaka jakies ktore ktory ktora jestli zda nejake jake jaky jaka ktere"
    )

    /** What a change of mind, or one more of the same, is said with beside the new value. */
    private val CHANGING = words(
        "verschieb verschiebe verleg verlege move shift reschedule przeloz przesun presun preloz " +
            "nein nee ne ach quatsch sorry moment warte doch aber jetzt lieber eher besser und noch auch ein einen eine eins mach stell setz " +
            "das es ihn sie draus daraus bitte erst nochmal wieder sagen sag wir " +
            "no wait actually but now back rather instead make change set it that to and another one again too please let s lets say " +
            "nie raczej lepiej jednak zmien zrob ustaw to i jeszcze jeden jedna znowu tez prosze " +
            "radsi radeji vlastne zmen udelej nastav a jeste jednu znovu taky prosim"
    )

    /** What is the other way round of what. */
    private val OPPOSITES: Map<String, Set<String>> = listOf(
        "dunkel|dark|ciemny ciemno|tmavy tmavo" to "hell|light bright|jasny jasno|svetly svetlo", "an ein" to "aus", "on" to "off",
        "laut|loud|glosno|nahlas" to "leise|quiet|cicho|potichu", "wlacz" to "wylacz", "zapni" to "vypni"
    ).flatMap { (one, other) -> one.split('|').zip(other.split('|')).flatMap { (a, b) -> pairs(words(a), words(b)) + pairs(words(b), words(a)) } }
        .toMap()

    private fun pairs(some: Set<String>, others: Set<String>) = some.map { it to others }

    /** Which way a value goes, for a time of day ... */
    private val CLOCK_SHIFTS = mapOf(
        -1 to "frueher eher earlier sooner wczesniej driv drive", 1 to "spaeter later pozniej pozdeji"
    )

    /** ... and for a length of time. */
    private val LENGTH_SHIFTS = mapOf(
        1 to "laenger mehr dazu drauf verlaenger verlaengere longer more extra extend add dluzej wiecej dodaj przedluz dele vic prodluz pridej",
        -1 to "kuerzer weniger verkuerz verkuerze shorter less shorten krocej mniej skroc kratsi min zkrat"
    )
    private val ON_THE_CLOCK = words(CLOCK_SHIFTS.values.joinToString(" "))
    private val SHIFTS: Map<String, Int> =
        (CLOCK_SHIFTS.entries + LENGTH_SHIFTS.entries).flatMap { (sign, list) -> words(list).map { it to sign } }.toMap()
    private val SHIFT_LINKS = words("um by o za the den die der noch jeszcze jeste ihn sie it")
    private val MINUTES_AS_SAID = Regex("""\b(?:minutes?|minut[ay]?|minuten)\b""", RegexOption.IGNORE_CASE)
    private val CLOCK_LINKS = words("um auf gegen at for o na v ve in za")
    private val CLOCK_WORDS = words("halb viertel dreiviertel uhr half quarter oclock o'clock am pm wpol pul godzinie hodin")
    private val CLOCK_JOINTS = words("to past nach vor do po na")

    /** What a number counts: "10 Minuten", "20 Euro", "78 Kilo". */
    private val UNITS = words(
        "minute minuten stunde stunden sekunden min minutes hour hours seconds minut minuty godzin godziny sekund hodiny hodinu " +
            "tage tagen days dni dnu wochen weeks euro eur cent dollar dollars pound pounds quid zloty zlotych zl korun kc " +
            "kilo kg gramm liter litre litres litry litru km kilometer meter stueck mal times"
    )

    /** What there can be some of, beside [UNITS]. */
    private val QUANTITIES = words(
        "liter litre litres l kilo kg gramm gram grams g pfund stueck packung packungen paeckchen flasche flaschen dose dosen kiste kisten " +
            "becher glas glaeser beutel pack packs packet packets bottle bottles can cans box boxes piece pieces dozen dutzend " +
            "litry litr butelka butelki paczka paczki sztuk sztuki lahev lahve kus kusy baleni"
    )
    private val SOME = words("some more any etwas bisschen troche trochu")
    private val OF_IT = words("davon of it them tego toho")

    /** Numbers above the hours of a clock, as they are said. */
    private val NUMBERS = words(
        "dreizehn vierzehn fuenfzehn sechzehn siebzehn achtzehn neunzehn zwanzig fuenfundzwanzig dreissig fuenfunddreissig vierzig " +
            "fuenfundvierzig fuenfzig sechzig neunzig hundert fifteen twenty thirty forty fifty sixty ninety hundred " +
            "dwa trzy cztery piec szesc siedem osiem dziewiec dziesiec dve tri ctyri pet sest sedm osm devet deset " +
            "pietnascie dwadziescia trzydziesci czterdziesci piecdziesiat szescdziesiat patnact dvacet tricet ctyricet padesat sedesat"
    )

    /** The lengths of time that follow one another: "diesen **Monat**" - "und letzten". */
    private val SPANS = words(
        "woche monat jahr quartal week month year quarter tydzien tygodniu miesiac miesiacu rok roku kwartal tyden tydnu mesic mesici ctvrtleti"
    )

    private val MAKE = words("mach draus daraus change make zmien zrob zmen udelej")
    private val DAY_LINKS = words("am den der die on for in the w na v o")

    /** What stands around the right one where the wrong one is refused - see [replaced]. */
    private val RATHER = words(
        "nein nee ach quatsch sorry moment warte halt ich meine meinte natuerlich sondern lieber eher erst schon " +
            "no wait oops i mean meant but rather nie czekaj chodzilo mi o lecz tylko raczej ne pockej myslim ale nybrz radsi az dopiero juz uz"
    )
    private val NOT = words("nicht not nie ne")
    private const val MOST_NEW = 4

    /** "Nie do Adama, **do** Ewy": what may stand in front of the wrong one and of the right one alike. */
    private val SMALL = words(
        "an am auf um im in zu zum zur fuer mit von vom bei bis der die das den dem ein eine einen at on to for with by the a my na o w we do dla z ze u v ve k ke s se pro po"
    )

    /** What says no to a day or a time: "**nicht** um acht", "on Friday I **can't**". */
    private fun isNo(word: Word): Boolean = word.plain in NO || word.plain.endsWith("n t")
    private val NO = words("nicht nie niemals kein keine keinen not never dont cant nigdy ne nikdy nemuzu nejde nehodi nestiham nechci")
    private val PLEASE = words("bitte please prosze prosim")
    private val AGAIN = words("wieder nochmal nochmals sofort gleich again znowu znow ponownie zase znovu")

    /** What takes back the name that was said: "nein, Lisa". */
    private val INSTEAD = words("nein nee ne no nie nope quatsch falsch ach oh sorry lieber eher actually rather raczej radsi radeji")
    private val THEN = words("then dann danach potem pak potom")
    private val ALL = words("alle alles beide all both wszystkie vsechny")

    /** What a noun is linked to its sentence with. */
    private val LINKS = words("an fuer von mit zu nach bei about for of from with to o do dla od na pro")
    private val ABOUT = words("ueber wegen thema about o")

    private val ARTICLES = words("der die das den dem ein eine einen einem einer the a an this that to")
    private val OWNERS = words("mein meine meinen meinem meiner unser unsere unseren my our moj moja moje mojej muj mou")

    /** What a question or a statement is built with and what is no part of the thing. */
    private val AUXILIARY = words(
        "ist sind war habe hab hast hat haben kennst weisst ich du wir mir mich gibt es do does i we me have has is are was there " +
            "mam jest sa mi mnie je jsou jsem mne"
    )
    private val NEW = words("neue neuen neuer neues neu new nowa nowy nowe nova novy nove novou")

    /** Where the person who is told something ends and what they are told begins. */
    private val CLAUSES = words("dass that ob ze zeby aby if whether")

    /** What a change of mind is said with. */
    private val ADVERBS = words("lieber doch eher besser actually rather instead raczej jednak radsi radeji vlastne")
}
