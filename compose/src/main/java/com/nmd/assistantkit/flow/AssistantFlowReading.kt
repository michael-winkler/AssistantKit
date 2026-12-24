package com.nmd.assistantkit.flow

import com.nmd.assistantkit.core.AssistantContents
import com.nmd.assistantkit.core.AssistantDates
import com.nmd.assistantkit.core.AssistantDurations
import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantNumbers
import com.nmd.assistantkit.core.AssistantReferences
import com.nmd.assistantkit.core.AssistantRepeats
import com.nmd.assistantkit.core.AssistantSelfCorrection
import com.nmd.assistantkit.core.AssistantSemanticCategory
import com.nmd.assistantkit.core.AssistantSemantics
import com.nmd.assistantkit.core.AssistantTimes
import com.nmd.assistantkit.core.AssistantWhen
import java.time.LocalDate
import java.time.LocalTime

/**
 * What a line says to a running operation: the value that was asked for, and everything else that
 * is in it.
 *
 * **Why not only the value.** Asked for the day, people say "tomorrow at nine, dentist". An
 * assistant that keeps the day and then asks for the time was not listening. The same with the
 * summary on screen: "at ten", "an hour later", "yes, but on Friday" say plainly what is to be
 * another way. So each value goes to the question it belongs to - the open one first, then those
 * that are still to come, then those that were answered before.
 *
 * **What is never done.** Nothing is sent: whatever changes, the summary asks about it once more.
 * And a free text is only replaced where that was said outright ("no, hairdresser"), as any words
 * at all would fit into one.
 *
 * Only computes, and only reads the draft (see [AssistantFlow]).
 */
internal class AssistantFlowReading(
    private val flow: AssistantFlow,
    /** The open question, `null` with the summary on screen. */
    private val step: AssistantStep?,
    private val values: Map<String, String>,
    private val answered: List<String>,
    private val index: AssistantIndex,
    private val today: LocalDate,
    /** What the operation was begun with and what it is called. */
    private val began: String = ""
) {

    /**
     * @property taken values of questions that were not answered yet, by their slot.
     * @property changed other values for questions that were.
     * @property again the question that is to be asked once more: "the time is wrong" - or because of what changed.
     */
    class Said(
        val taken: Map<String, String> = emptyMap(),
        val changed: List<Pair<AssistantStep, String>> = emptyList(),
        val again: AssistantStep? = null
    )

    private val repeating = AssistantFlowRepeating(flow, values, today)

    fun read(text: String): Said? {
        val said = said(text) ?: return null
        if (said.again != null) return said
        val following = repeating.following(said.taken + said.changed.associate { (step, value) -> step.slot to value })
        return Said(said.taken, said.changed + following.changes, following.again)
    }

    private fun said(text: String): Said? {
        val settled = AssistantSelfCorrection.settled(text, index, today)
        val line = when {
            step?.kind == AssistantSlotKind.TEXT -> AssistantContents.clause(settled, today) ?: settled
            // "Um fünf", said to an alarm clock, is in the morning.
            AssistantTimes.isAboutWaking(began) && AssistantTimes.times("$settled $IN_THE_MORNING").size == 1 -> "$settled $IN_THE_MORNING"
            else -> settled
        }
        once(line)?.let { return it }
        exchanged(line)?.let { return it }
        val instead = if (step?.kind == AssistantSlotKind.TEXT) AssistantReferences.correction(line) else AssistantReferences.instead(line)
        // A "no" is about what was said before and never the answer to the next question. "Rather at
        // ten" may be either, so the open question has it first.
        if (instead != null && (step == null || AssistantReferences.correction(line) != null || isRefused(line))) {
            return replaced(instead)
        }
        if (step != null) answered(step, line)?.let { return it }
        if (instead != null) replaced(instead)?.let { return it }
        moved(line)?.let { return it }
        named(line)?.let { return it }
        // "Schreib lieber Reifenwechsel" says as plainly as a "no" that something else is to stand there.
        REWRITTEN.find(line)?.groupValues?.get(1)?.let { new -> changedBy(new, isExplicit = true)?.let { return it } }
        // With the summary on screen a value alone is another one for what stands there. Among other
        // words it may be about anything: "set a timer for ten minutes".
        val value = if (step == null) AssistantWhen.among(line, today) ?: line.takeIf(::isOnlyRepeated) ?: return null else line
        return changedBy(value, isExplicit = false)
    }

    /** "Every other week", and nothing else. */
    private fun isOnlyRepeated(line: String): Boolean =
        AssistantRepeats.of(line, today) != null && AssistantContents.besides(AssistantRepeats.without(line, today), today).isNullOrBlank()

    /** "Nur einmal", "don't repeat it": what was to come back does not, and the day and the time beside it are heard. */
    private fun once(line: String): Said? {
        if (step?.kind == AssistantSlotKind.TEXT) return null
        val plain = AssistantDates.normalize(line)
        val found = ONCE.find(plain) ?: return null
        val asked = step?.takeIf { it.kind == AssistantSlotKind.CHOICE && it.optional && flow.parse(it, line) == null }
        val often = asked ?: answeredSteps().firstOrNull(repeating::isRepetition)
            // With the summary on screen it is no other text for the entry either.
            ?: return if (step == null) Said() else null
        if (!often.optional) return Said(again = often)
        val rest = plain.removeRange(found.range).split(',').firstNotNullOfOrNull { AssistantWhen.among(it.replace(REFUSAL, "").trim(*EDGES), today) }
        val more = rest?.let { changedBy(it, isExplicit = false) }?.changed.orEmpty()
        return if (asked != null) Said(mapOf(asked.slot to ""), more) else Said(changed = more + (often to ""))
    }

    /** What was said behind a "no". "Twelve" alone is a time where the last value of that kind was one. */
    private fun replaced(said: String): Said? {
        val isTimed = answeredSteps().firstOrNull { it.kind != AssistantSlotKind.TEXT && !repeating.isRepetition(it) }?.kind in TIMED
        val value = if (isTimed) AssistantWhen.among(said, today) ?: said else said
        return moved(value) ?: named(value) ?: changedBy(value, isExplicit = true)
    }

    private fun isRefused(line: String): Boolean =
        AssistantEngine.tokenize(line).firstOrNull { it !in SIGHS }?.let(AssistantReferences::refuses) == true

    // ------------------------------------------------------------------- the open question

    private fun answered(step: AssistantStep, line: String): Said? {
        val left = Left(line)
        val own = left.valueOf(step) ?: return null
        val taken = linkedMapOf(step.slot to own)
        left.without(step, own)
        left.fill(taken)
        if (step.kind == AssistantSlotKind.TEXT) return Said(taken)
        // "Saturday at eight", asked for the time after a Friday: the day is another one now.
        val (changed, new) = left.chosen().filter { it.first.slot !in taken }.partition { it.first.slot in values }
        return Said(taken + new.map { it.first.slot to it.second }, left.change(answeredSteps()) + changed)
    }

    /** What a line still has to say, once what was understood is taken out of it. */
    private inner class Left(private val line: String) {

        private val days = AssistantDates.days(line, today).ifEmpty { listOfNotNull(AssistantDates.day(line, today)) }.toMutableList()
        private val times = AssistantTimes.times(line).toMutableList()
        private val prefilled by lazy { flow.prefill(line) }
        private var rest: String? = line

        val isEmpty: Boolean get() = days.isEmpty() && times.isEmpty()

        /** The value of the open question: what the operation reads itself, and the first of several. */
        fun valueOf(step: AssistantStep): String? = flow.parse(step, line)
            ?: prefilled[step.slot].takeIf { step.kind != AssistantSlotKind.TEXT }
            ?: when (step.kind) {
                AssistantSlotKind.CHOICE -> AssistantReferences.position(line, step.options.size)?.let { step.options[it].value }
                AssistantSlotKind.DATE -> days.firstOrNull()?.takeIf { days.size > 1 }?.let { flow.parse(step, it.toString()) }
                AssistantSlotKind.TIME -> times.firstOrNull()?.takeIf { times.size > 1 }?.let { flow.parse(step, it) }
                else -> null
            }

        fun without(step: AssistantStep, value: String) {
            when (step.kind) {
                AssistantSlotKind.DATE -> if (days.none { it.toString() == value }) days.removeFirstOrNull() else days.removeIf { it.toString() == value }
                AssistantSlotKind.TIME -> if (value !in times) times.removeFirstOrNull() else times.remove(value)
                // "Peter, that I am late": the name is one value and what follows another.
                else -> {
                    val at = line.indexOf(value, ignoreCase = true)
                    rest = if (at < 0) null else line.substring(at + value.length).takeIf { it.isNotBlank() }
                    if (rest == null) {
                        days.clear()
                        times.clear()
                    }
                }
            }
        }

        /** Fills the questions still to come, in their order, as long as the line answers them. */
        fun fill(taken: MutableMap<String, String>) {
            repeat(MOST_TAKEN) {
                val next = flow.next(values + taken)?.takeIf { it.slot !in taken && it.slot !in values } ?: return
                taken[next.slot] = valueFor(next) ?: return
            }
        }

        private fun valueFor(next: AssistantStep): String? = when (next.kind) {
            AssistantSlotKind.DATE -> days.removeFirstOrNull()?.let { prefilled[next.slot] ?: flow.parse(next, it.toString()) }
            AssistantSlotKind.TIME -> times.removeFirstOrNull()?.let { prefilled[next.slot] ?: flow.parse(next, it) }
            AssistantSlotKind.TEXT -> text()?.let { flow.parse(next, it) }.also { rest = null }
            else -> prefilled[next.slot]
        }

        /**
         * What is said besides the day and the time, and is more than the way they were said. Behind the
         * value of another question ("Lisa: bin gleich da") it is taken word by word.
         */
        fun text(): String? = rest?.let { rest ->
            val besides = AssistantContents.besides(rest, today)
            if (besides == null || rest === line) besides else AssistantContents.clause(rest, today) ?: rest.trim(*EDGES)
        }

        /** What the operation reads there besides: "every Monday" is a day, and how often as well. */
        fun chosen(): List<Pair<AssistantStep, String>> = prefilled.filter { (slot, value) -> values[slot] != value }
            .mapNotNull { (slot, value) -> flow.stepFor(slot, values)?.takeIf { it.kind == AssistantSlotKind.CHOICE }?.let { it to value } }

        /** Puts the days and times that are left in the place of those of [steps], the newest first. */
        fun change(steps: List<AssistantStep>): List<Pair<AssistantStep, String>> =
            changeOf(steps.filter { it.kind == AssistantSlotKind.DATE }, days) { it.toString() } +
                changeOf(steps.filter { it.kind == AssistantSlotKind.TIME }, times) { it }

        private fun <T> changeOf(steps: List<AssistantStep>, said: MutableList<T>, write: (T) -> String): List<Pair<AssistantStep, String>> {
            if (steps.isEmpty() || said.isEmpty()) return emptyList()
            // "From Monday to Wednesday" is about both ends, "from Monday" about the first of them.
            val meant = if (said.size > 1) steps.take(said.size).asReversed()
            else listOf(if (OPENS.containsMatchIn(AssistantEngine.normalize(line))) steps.last() else steps.first())
            val changes = meant.zip(said).mapNotNull { (step, value) ->
                (flow.parse(step, line).takeIf { said.size == 1 } ?: flow.parse(step, write(value)))?.let { step to it }
            }
            said.clear()
            return changes.filter { (step, value) -> values[step.slot] != value }
        }
    }

    // ------------------------------------------------------------------- what was answered before

    /** The questions answered before, the newest first. */
    private fun answeredSteps(): List<AssistantStep> = answered.asReversed().filter { it != step?.slot }.mapNotNull(::stepOf)

    private fun stepOf(slot: String): AssistantStep? = flow.stepFor(slot, values)

    private fun changedBy(said: String, isExplicit: Boolean): Said? {
        // What is negated stays unresolved: "not at ten" does not say when.
        if (AssistantSemanticCategory.NEGATION in AssistantSemantics.read(said, index).categories) return null
        val left = Left(said)
        val steps = answeredSteps()
        val changed = if (left.isEmpty) emptyList() else left.change(steps)
        val taken = linkedMapOf<String, String>()
        if (step != null && !left.isEmpty) left.fill(taken)
        // With the summary on screen no question is left that could take a new value: it changes what stands there.
        val (chosen, new) = left.chosen().filter { it.first.slot !in taken }.partition { step == null || it.first.slot in values }
        if (changed.isNotEmpty() || taken.isNotEmpty() || chosen.isNotEmpty() || new.isNotEmpty()) {
            return Said(taken + new.map { it.first.slot to it.second }, changed + chosen)
        }
        // Another choice, another number, another text - whatever the newest question can use.
        val isTimed = AssistantDates.days(said, today).isNotEmpty() || AssistantTimes.times(said).isNotEmpty()
        val slots = answered.filter { slot ->
            steps.none { it.slot == slot && it.kind == AssistantSlotKind.TEXT && (!isExplicit || isTimed) }
        }
        return AssistantFlowCorrection.find(flow, values, slots, step, said)?.let { Said(changed = listOf(it)) }
    }

    /** "Not the dentist but the hairdresser", "Friday instead of Thursday": which value is meant is said as well. */
    private fun exchanged(line: String): Said? {
        val (old, new) = EXCHANGES.firstNotNullOfOrNull { (shape, isOldFirst) ->
            shape.find(line)?.groupValues?.let { if (isOldFirst) it[1] to it[2] else it[2] to it[1] }
        }?.let { (old, new) -> old.trim(*EDGES) to new.trim(*EDGES) } ?: return null
        if (old.isBlank() || new.isBlank()) return null
        return answeredSteps().firstNotNullOfOrNull { step ->
            val value = values[step.slot].orEmpty()
            val bare = ARTICLE.replace(old, "")
            when {
                step.kind == AssistantSlotKind.TEXT && value.contains(bare, ignoreCase = true) ->
                    step to value.replaceRange(value.indexOf(bare, ignoreCase = true).let { it until it + bare.length }, ARTICLE.replace(new, ""))
                step.kind != AssistantSlotKind.TEXT && flow.parse(step, old) == value -> flow.parse(step, new)?.let { step to it }
                else -> null
            }
        }?.let { Said(changed = listOf(it)) }
    }

    /** "The time is wrong", "change the day": the question once more. "Change the title to ..." says the answer. */
    private fun named(line: String): Said? {
        CALLED.find(line)?.groupValues?.get(1)?.let { name ->
            val step = answeredSteps().firstOrNull { it.kind == AssistantSlotKind.TEXT } ?: return null
            return flow.parse(step, name.trim(*EDGES))?.let { Said(changed = listOf(step to it)) }
        }
        val words = AssistantEngine.normalize(line).split(' ').filter { it.isNotBlank() }
        val kind = words.firstNotNullOfOrNull { FIELDS[it] } ?: return null
        val step = answeredSteps().firstOrNull { it.kind == kind } ?: return null
        if (words.all { it in FIELDS || it in AROUND_FIELD }) return Said(again = step)
        if (kind != AssistantSlotKind.TEXT) return null
        return TITLED.find(line)?.groupValues?.get(1)?.let { flow.parse(step, it.trim(*EDGES)) }?.let { Said(changed = listOf(step to it)) }
    }

    /** "An hour later", "two days earlier" - and "for three days" where the last day is asked for. */
    private fun moved(line: String): Said? {
        val words = AssistantEngine.normalize(line).split(' ').filter { it.isNotBlank() }
        val signs = words.mapNotNull { SHIFTS[it] }.distinct()
        val isLasting = step?.kind == AssistantSlotKind.DATE && signs.isEmpty() && words.any { it in LASTING }
        val sign = signs.singleOrNull() ?: if (isLasting) 1 else return null
        val at = words.indices.firstOrNull { words[it] in DAYS }
        val counted = at?.let {
            AssistantNumbers.of(words.getOrNull(it - 1).orEmpty()) ?: 1.takeIf { _ -> words.getOrNull(at - 1) in ONE || words[at] in ONE_OF_THEM }
        }
        val minutes = if (at == null) AssistantDurations.target(line) else null
        val length = AssistantDurations.targetRanges(line).firstOrNull()?.let { AssistantEngine.normalize(line.substring(it)).split(' ') }.orEmpty()
        val isOnlyThat = words.withIndex().all { (i, it) ->
            it in SHIFTS || it in AROUND_SHIFT || it in LASTING || it in length || at != null && (i == at || i == at - 1)
        }
        if (!isOnlyThat || counted == null && minutes == null) return null

        val kind = if (counted != null) AssistantSlotKind.DATE else AssistantSlotKind.TIME
        val from = answeredSteps().firstOrNull { it.kind == kind } ?: return null
        val old = values.getValue(from.slot)
        val new = runCatching {
            if (counted != null) moved(LocalDate.parse(old), DAYS.getValue(words[at]), sign * counted.toLong())
                .let { if (isLasting) it.minusDays(1) else it }.toString()
            else LocalTime.parse(old).plusMinutes(sign * (minutes ?: 0).toLong()).toString()
        }.getOrNull() ?: return null
        // Asked for the other end, "two days later" is that end.
        if (step?.kind == kind) return flow.parse(step, new)?.let { Said(taken = mapOf(step.slot to it)) }
        return if (isLasting) null else flow.parse(from, new)?.let { Said(changed = listOf(from to it)) }
    }

    private fun moved(day: LocalDate, unit: Char, count: Long): LocalDate = when (unit) {
        'w' -> day.plusWeeks(count)
        'm' -> day.plusMonths(count)
        else -> day.plusDays(count)
    }

    private companion object {

        const val IN_THE_MORNING = "morgens"
        val TIMED = setOf(AssistantSlotKind.DATE, AssistantSlotKind.TIME)

        /** More than this many questions nobody answers in one line. */
        const val MOST_TAKEN = 12

        val EDGES = charArrayOf(' ', ',', ';', '.', '!', '?', ':', '-', '–', '"', '„', '“', '”')

        fun words(list: String): Set<String> = list.split(' ').toSet()

        val SIGHS = words("ach och oh ah hm")

        val REFUSAL = Regex("""^\s*(?:nein|nee|no|nie|ne)\b""")

        /** What says that something does not come back. */
        val ONCE = Regex(
            """\b(?:(?:doch |bitte )*nur (?:ein ?mal|dieses (?:eine )?mal|diesmal)|einmalig|nicht wiederholen|(?:keine|ohne) wiederholung(?:en)?|just (?:this )?once|""" +
                """only (?:this )?once|once only|(?:just |only )?one time(?: only)?|(?:do not|don't|don’t) repeat(?: it| that| this)?|(?:no|without) repeat(?:s|ing|ition)?|""" +
                """tylko (?:ten )?raz|jednorazowo|bez powtarzania|nie powtarzaj|(?:jen|pouze) (?:jednou|tentokrat)|jednorazove|bez opakovani|neopakovat|neopakuj)\b"""
        )

        /** The words before the first day or time of a span. */
        val OPENS = Regex("""\b(?:ab|von|vom|seit|from|since|od)\b""")

        /** Two values, and whether the old one is named first. */
        val EXCHANGES = listOf(
            Regex("""\bnicht\s+(.+?),?\s+sondern\s+(.+)$""", RegexOption.IGNORE_CASE) to true,
            Regex("""^(?:\w+,?\s+)?(?:nicht|not|nie|ne)\s+([^,]+),\s*(?:sondern|but|tylko|ale)?\s*(.+)$""", RegexOption.IGNORE_CASE) to true,
            Regex("""\bnot\s+(.+?),?\s+but\s+(.+)$""", RegexOption.IGNORE_CASE) to true,
            Regex("""\bnie\s+(.+?),?\s+(?:tylko|ale|lecz)\s+(.+)$""", RegexOption.IGNORE_CASE) to true,
            Regex("""\bne\s+(.+?),?\s+ale\s+(.+)$""", RegexOption.IGNORE_CASE) to true,
            Regex("""^(?:nein,?\s+|lieber\s+|doch\s+)*(.+?)\s+(?:statt|anstatt|anstelle von)\s+(.+)$""", RegexOption.IGNORE_CASE) to false,
            Regex("""^(?:no,?\s+|rather\s+|make it\s+)*(.+?)\s+(?:instead of|rather than)\s+(.+)$""", RegexOption.IGNORE_CASE) to false,
            Regex("""^(?:nie,?\s+)?(.+?)\s+zamiast\s+(.+)$""", RegexOption.IGNORE_CASE) to false,
            Regex("""^(?:ne,?\s+)?(.+?)\s+místo\s+(.+)$""", RegexOption.IGNORE_CASE) to false
        )
        val ARTICLE = Regex("""^(?:der|die|das|den|dem|ein|eine|einen|zum|zur|beim|the|a|an)\s+""", RegexOption.IGNORE_CASE)

        /** What a value is called that stands in the summary. */
        val FIELDS: Map<String, AssistantSlotKind> =
            words("uhrzeit zeit zeitpunkt time godzina godzine godziny czas cas hodina hodinu").associateWith { AssistantSlotKind.TIME } +
                words("tag datum day date dzien data dnia den").associateWith { AssistantSlotKind.DATE } +
                words("text titel betreff inhalt beschreibung title subject description content tytul tresc temat nazev predmet obsah")
                    .associateWith { AssistantSlotKind.TEXT }
        val AROUND_FIELD = words(
            "mist ups oops hoppla ach oh aendern aendere aender korrigieren korrigiere falsch falsche falscher falsches stimmt passt nicht ist der die das den dem noch bitte mal ich " +
                "will moechte muss anders andere anderer anderes anderen ein eine einen change wrong fix correct edit the a is isn t not different another please " +
                "zmien zla zly zle nie zgadza sie inna inny inne prosze jest zmen spatne spatny spatna jiny jina jine neni prosim je"
        )
        val TITLED = Regex(
            """\b(?:text|titel|betreff|inhalt|beschreibung|title|subject|description|content|tytuł|treść|temat|název|předmět|obsah)\s*""" +
                """(?::|\b(?:soll|ist|lautet|auf|in|zu|should be|is|to|na|to ma być|je|má být)\b)\s*(.+?)(?:\s+(?:heißen|lauten|sein|ändern))?$""",
            RegexOption.IGNORE_CASE
        )

        /** "Nenn es Reifenwechsel", and "schreib lieber Reifenwechsel" - which may be a day as well. */
        val CALLED = Regex("""\b(?:nenne?|call|name|nazwij|pojmenuj)\s+(?:es|das|den|ihn|sie|it|that|this|to|ho)\s+(?:lieber|doch|bitte|rather|raczej|radši)?\s*(.+)$""", RegexOption.IGNORE_CASE)
        val REWRITTEN = Regex(
            """\b(?:schreibe?|trage?|notiere?|write|put|napisz|wpisz|napiš|zapiš)\s+(?:da\s+|es\s+)?(?:lieber|stattdessen|besser|rather|raczej|lepiej|radši|raději)\s+(.+?)(?:\s+(?:ein|auf|rein|hin))?$""",
            RegexOption.IGNORE_CASE
        )

        val SHIFTS: Map<String, Int> =
            words("spaeter danach hinten back later after pozniej pozdeji").associateWith { 1 } +
                words("frueher vorher eher vor vorne earlier before sooner wczesniej drive driv").associateWith { -1 }
        val AROUND_SHIFT = words(
            "um by o za nach schieb schiebe zieh ziehe doch lieber bitte erst mach verschieb verschiebe leg es das ihn sie den die termin please make it move push rather actually " +
                "prosze raczej jednak przesun to prosim radsi posun aber but ale ja yes jen nur noch"
        )

        /** What says that a number of days is how long and not how far off. */
        val LASTING = words("lang lange fuer dauer dauert long for lasting przez dlugo po dobu dlouho")
        val DAYS: Map<String, Char> =
            words("tag tage tagen day days dzien dni den dny dnu").associateWith { 'd' } +
                words("woche wochen week weeks tydzien tygodnie tygodni tyden tydny tydnu").associateWith { 'w' } +
                words("monat monate monaten month months miesiac miesiace miesiecy mesic mesice mesicu").associateWith { 'm' }
        val ONE = words("ein eine einen einer a an one jeden jedna jedno")

        /** "Tydzień później": the singular says how many. */
        val ONE_OF_THEM = words("dzien den tydzien tyden miesiac mesic")
    }
}
