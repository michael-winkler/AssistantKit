package com.nmd.assistantkit.ui

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantFacts
import com.nmd.assistantkit.core.AssistantFacts.Fact
import com.nmd.assistantkit.core.AssistantHighlight
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantSums
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantTone
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.Period
import java.time.Year
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Currency
import java.util.Locale
import kotlin.random.Random

/**
 * What a telephone knows by itself ([AssistantFacts]), said the way the language of the app writes it.
 *
 * The value and its lines are the whole answer and are what is drawn. The sentence says the same: it is what is read
 * aloud, copied and kept in the history.
 */
internal object AssistantFactReply {

    /**
     * @param said the question, for what can be asked again right away.
     * @param clock the one of the host, whose hour everything else here goes by as well.
     */
    fun message(id: Long, said: String, fact: Fact, language: String, clock: Clock, random: Random = Random): AssistantMessage {
        val locale = Locale.getDefault().takeIf { it.language == language } ?: Locale.forLanguageTag(language)
        val now = LocalDateTime.now(clock)
        val (text, highlight) = when (fact) {
            is Fact.Time -> time(fact, LocalDateTime.now(fact.zone?.let(clock::withZone) ?: clock), locale)
            is Fact.Day -> UiText.StringResource(
                when {
                    fact.isToday -> R.string.assistant_fact_today
                    fact.date < now.toLocalDate() -> R.string.assistant_fact_day_past
                    else -> R.string.assistant_fact_day
                }, full(fact.date, locale)
            ) to leaf(fact.date, locale)
            is Fact.Until -> until(fact, now.toLocalDate(), locale)
            is Fact.Since -> since(fact, now.toLocalDate(), locale)
            is Fact.Between -> between(fact, locale)
            is Fact.Week -> week(fact, now.toLocalDate(), locale)
            is Fact.HowLong -> howLong(fact, locale)
            is Fact.LeapYear -> leapYear(fact, now.year)
            is Fact.Age -> age(fact, now.toLocalDate(), locale)
            is Fact.TimeIn -> timeIn(fact, now, locale)
            is Fact.UntilTime -> untilTime(fact, now, locale)
            is Fact.FromTo -> fromTo(fact, locale)
            is Fact.ClockChange -> clockChange(fact, ZonedDateTime.now(clock), locale)
            is Fact.Sum -> sum(fact, locale)
            is Fact.Measured -> measured(fact, locale)
            is Fact.Coin -> coin(random)
            is Fact.Dice -> dice(fact, random)
            is Fact.AnyNumber -> any(numbers(locale).format(random.nextLong(fact.from.toLong(), fact.to + 1L)), numbers(locale).run { "${format(fact.from)} – ${format(fact.to)}" })
            is Fact.AnyOf -> any(fact.all.random(random), fact.all.joinToString(" · "))
        }
        return AssistantMessage(
            id = id,
            role = AssistantRole.BOT,
            text = text,
            // Where there is no value, a sentence is all there is.
            tone = if (highlight == null) AssistantTone.NEUTRAL else AssistantTone.ANSWER,
            highlight = highlight?.copy(isComplete = true),
            icon = when (fact) {
                is Fact.Time, is Fact.TimeIn, is Fact.UntilTime, is Fact.FromTo, is Fact.ClockChange -> AssistantIcon.CLOCK
                is Fact.Sum -> AssistantIcon.SUM
                is Fact.Measured -> AssistantIcon.MEASURE
                is Fact.Coin, is Fact.Dice, is Fact.AnyNumber, is Fact.AnyOf -> AssistantIcon.CHANCE
                else -> AssistantIcon.CALENDAR
            },
            // Nobody throws a coin only once.
            chips = when (fact) {
                is Fact.Coin, is Fact.Dice, is Fact.AnyNumber, is Fact.AnyOf ->
                    listOf(AssistantChip(id = AGAIN, label = UiText.StringResource(R.string.assistant_fact_again), action = AssistantChipAction.Ask(said)))
                else -> emptyList()
            }
        )
    }

    private fun coin(random: Random): Pair<UiText, AssistantHighlight> {
        val side = UiText.StringResource(if (random.nextBoolean()) R.string.assistant_fact_heads else R.string.assistant_fact_tails)
        return UiText.StringResource(R.string.assistant_fact_coin, side) to AssistantHighlight(lead = side, title = said(""))
    }

    /** Several dice are told one by one: "3 + 5 = 8". */
    private fun dice(fact: Fact.Dice, random: Random): Pair<UiText, AssistantHighlight> {
        val thrown = List(fact.count) { random.nextInt(1, fact.sides + 1) }
        val sum = thrown.sum().toString()
        val each = thrown.joinToString(" + ")
        return UiText.StringResource(R.string.assistant_fact_dice, if (fact.count == 1) sum else "$each = $sum") to AssistantHighlight(
            lead = said(sum),
            title = said(if (fact.count == 1) "" else each),
            subtitle = said("1 – ${fact.sides}").takeIf { fact.sides != USUAL_SIDES }
        )
    }

    /** One out of all of [these]. */
    private fun any(one: String, these: String): Pair<UiText, AssistantHighlight> =
        UiText.StringResource(R.string.assistant_fact_any, one) to AssistantHighlight(lead = said(one), title = said(these))

    private fun time(fact: Fact.Time, now: LocalDateTime, locale: Locale): Pair<UiText, AssistantHighlight> {
        val time = now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
        // Elsewhere it may be another day already.
        val day = said(full(now.toLocalDate(), locale))
        return if (fact.place == null) UiText.StringResource(R.string.assistant_fact_time, time) to AssistantHighlight(said(time), day)
        else {
            val where = (fact.where ?: fact.place).replaceFirstChar { it.titlecase(locale) }
            UiText.StringResource(R.string.assistant_fact_time_in, where, time) to AssistantHighlight(said(time), said(fact.place), subtitle = day)
        }
    }

    /** A leaf of a calendar: the month over the day, and the weekday beside it. */
    private fun leaf(date: LocalDate, locale: Locale) = AssistantHighlight(
        lead = said(date.dayOfMonth.toString()),
        caption = said(date.format(DateTimeFormatter.ofPattern("LLL", locale)).uppercase(locale)),
        title = said(date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }),
        // The first of January may still belong to the last week of the year before.
        subtitle = UiText.StringResource(R.string.assistant_fact_week_of, date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), date.get(IsoFields.WEEK_BASED_YEAR))
    )

    private fun until(fact: Fact.Until, today: LocalDate, locale: Locale): Pair<UiText, AssistantHighlight> {
        val date = full(fact.date, locale)
        if (fact.days == 0) return UiText.StringResource(R.string.assistant_fact_until_today) to AssistantHighlight(UiText.StringResource(R.string.assistant_date_today), said(date))
        val far = Far(today, fact.date, fact.unit, locale)
        return UiText.StringResource(R.string.assistant_fact_left, far.all, date) to far.card(date)
    }

    private fun since(fact: Fact.Since, today: LocalDate, locale: Locale): Pair<UiText, AssistantHighlight> {
        val far = Far(fact.date, today, fact.unit, locale)
        return full(fact.date, locale).let { UiText.StringResource(R.string.assistant_fact_since, far.all, it) to far.card(it) }
    }

    private fun between(fact: Fact.Between, locale: Locale): Pair<UiText, AssistantHighlight> {
        val far = Far(fact.from, fact.to, fact.unit, locale)
        val (from, to) = short(fact.from, locale) to short(fact.to, locale)
        return UiText.StringResource(R.string.assistant_fact_span, far.all, from, to) to far.card("$from – $to")
    }

    /**
     * How far it is from one day to another, in the unit that was asked for, and what is left over in the next smaller
     * one: "41 Wochen und 1 Tag". Where it is less than one of them, the days are told.
     */
    private class Far(from: LocalDate, to: LocalDate, asked: ChronoUnit, private val locale: Locale) {
        private val whole = Period.between(from, to)
        private val unit = asked.takeIf { it.between(from, to) > 0 } ?: ChronoUnit.DAYS
        private val main = Measure(unit.between(from, to), MEASURED.getValue(unit))
        private val rest: Measure? = when (unit) {
            ChronoUnit.WEEKS -> listOf(ChronoUnit.DAYS.between(from, to) % WEEK to MeasureUnit.DAY)
            ChronoUnit.MONTHS -> listOf(whole.days to MeasureUnit.DAY)
            ChronoUnit.YEARS -> listOf(whole.months to MeasureUnit.MONTH, whole.days to MeasureUnit.DAY)
            else -> emptyList()
        }.firstOrNull { it.first.toInt() > 0 }?.let { (count, unit) -> Measure(count, unit) }

        val all: UiText = counted(listOfNotNull(main, rest), locale)

        fun card(title: String) = AssistantHighlight(
            lead = said(NumberFormat.getIntegerInstance(locale).format(main.number)),
            caption = unitOf(main, locale),
            title = said(title),
            subtitle = rest?.let { UiText.StringResource(R.string.assistant_fact_more, counted(listOf(it), locale)) }
        )
    }

    /**
     * "3 Stunden und 48 Minuten".
     *
     * Android knows what the units are called in every language, and only the days are told by the app itself: what a
     * Pole calls "76 dni" is "76 dób" there.
     */
    private fun counted(all: List<Measure>, locale: Locale): UiText = all.map { measure ->
        if (measure.unit != MeasureUnit.DAY) said(MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(measure))
        else UiText.PluralResource(R.plurals.assistant_fact_count_days, measure.number.toInt(), NumberFormat.getIntegerInstance(locale).format(measure.number))
    }.reduce { before, next -> UiText.StringResource(R.string.assistant_fact_and, before, next) }

    /** "3 Std., 48 Min.", for the big letters of a card. */
    private fun inShort(all: List<Measure>, locale: Locale): UiText = said(MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).formatMeasures(*all.toTypedArray()))

    /** What is counted, above its number: "WOCHEN". */
    private fun unitOf(measure: Measure, locale: Locale): UiText = if (measure.unit == MeasureUnit.DAY) UiText.PluralResource(R.plurals.assistant_fact_days, measure.number.toInt())
    else said(MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(measure).filter { it.isLetter() }.uppercase(locale))

    private fun lasting(minutes: Long, inMinutes: Boolean): List<Measure> = if (inMinutes || minutes < HOUR) listOf(Measure(minutes, MeasureUnit.MINUTE))
    else listOfNotNull(Measure(minutes / HOUR, MeasureUnit.HOUR), Measure(minutes % HOUR, MeasureUnit.MINUTE).takeIf { minutes % HOUR > 0 })

    private fun week(fact: Fact.Week, today: LocalDate, locale: Locale): Pair<UiText, AssistantHighlight> {
        val (from, to) = short(fact.monday, locale) to short(fact.monday.plusDays(LAST_DAY), locale)
        val isThis = today in fact.monday..fact.monday.plusDays(LAST_DAY)
        return (if (isThis) UiText.StringResource(R.string.assistant_fact_week, fact.number) else UiText.StringResource(R.string.assistant_fact_week_is, fact.number, from, to)) to AssistantHighlight(
            lead = said(fact.number.toString()),
            caption = UiText.StringResource(R.string.assistant_fact_week_short),
            title = said("$from – $to")
        )
    }

    /** "Februar 2026 hat 28 Tage", "2026 hat 53 Wochen". */
    private fun howLong(fact: Fact.HowLong, locale: Locale): Pair<UiText, AssistantHighlight> {
        val which = if (fact.month == null) fact.year.toString()
        else LocalDate.of(fact.year, fact.month, 1).format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
        val count = Measure(fact.count, MEASURED.getValue(fact.unit))
        val isLeap = Year.isLeap(fact.year.toLong()) && fact.unit == ChronoUnit.DAYS && (fact.month == null || fact.month == Month.FEBRUARY.value)
        return UiText.StringResource(R.string.assistant_fact_has, which, counted(listOf(count), locale)) to AssistantHighlight(
            lead = said(fact.count.toString()),
            caption = unitOf(count, locale),
            title = said(which),
            subtitle = UiText.StringResource(R.string.assistant_fact_leap_year).takeIf { isLeap }
        )
    }

    private fun leapYear(fact: Fact.LeapYear, now: Int): Pair<UiText, AssistantHighlight> {
        // Of a year long over nobody asks when the next one is.
        val next = fact.next.toString().takeIf { !fact.isOne && fact.year >= now }
        val text = when {
            fact.isAskedFor -> R.string.assistant_fact_leap_next
            fact.isOne -> R.string.assistant_fact_leap
            next == null -> R.string.assistant_fact_leap_not
            else -> R.string.assistant_fact_leap_not_next
        }
        return UiText.StringResource(text, *listOfNotNull(fact.year.toString(), next).toTypedArray()) to AssistantHighlight(
            lead = said(fact.year.toString()),
            title = UiText.StringResource(if (fact.isOne) R.string.assistant_fact_leap_year else R.string.assistant_fact_leap_year_not),
            subtitle = next?.let { UiText.StringResource(R.string.assistant_fact_next, it) }
        )
    }

    /** Whoever only knows the year is told both ages it may be. */
    private fun age(fact: Fact.Age, today: LocalDate, locale: Locale): Pair<UiText, AssistantHighlight> {
        val years = fact.years(today)
        val oldest = Measure(years.last, MeasureUnit.YEAR)
        val range = if (years.first == years.last) "" else "${years.first} – "
        val all = range + MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(oldest)
        val born = fact.born?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)) ?: fact.year.toString()
        return (if (fact.then == null) UiText.StringResource(R.string.assistant_fact_age, all, born) else UiText.StringResource(R.string.assistant_fact_span, all, born, fact.then.toString())) to
            AssistantHighlight(
                lead = said(range + years.last),
                caption = unitOf(oldest, locale),
                title = if (fact.then == null) UiText.StringResource(R.string.assistant_fact_born, born) else said("$born – ${fact.then}")
            )
    }

    private fun timeIn(fact: Fact.TimeIn, now: LocalDateTime, locale: Locale): Pair<UiText, AssistantHighlight> {
        val then = (fact.start?.let(now.toLocalDate()::atTime) ?: now).plusMinutes(fact.minutes.toLong())
        // When to leave is still to come, though it is before the time one has to be there.
        val isOver = fact.minutes < 0 && fact.start == null
        return UiText.StringResource(if (isOver) R.string.assistant_fact_was_then else R.string.assistant_fact_is_then, moment(then, now, locale)) to
            AssistantHighlight(said(hour(then.toLocalTime(), locale)), said(full(then.toLocalDate(), locale)))
    }

    private fun untilTime(fact: Fact.UntilTime, now: LocalDateTime, locale: Locale): Pair<UiText, AssistantHighlight> {
        val then = fact.at(now)
        val left = lasting(ChronoUnit.MINUTES.between(now.truncatedTo(ChronoUnit.MINUTES), then), fact.inMinutes)
        return UiText.StringResource(R.string.assistant_fact_left, counted(left, locale), moment(then, now, locale)) to AssistantHighlight(
            lead = inShort(left, locale),
            title = said(hour(then.toLocalTime(), locale)),
            subtitle = said(full(then.toLocalDate(), locale)).takeIf { then.toLocalDate() != now.toLocalDate() }
        )
    }

    private fun fromTo(fact: Fact.FromTo, locale: Locale): Pair<UiText, AssistantHighlight> {
        val length = lasting(fact.minutes.toLong(), fact.inMinutes)
        val (from, to) = hour(fact.from, locale) to hour(fact.from.plusMinutes(fact.minutes.toLong()), locale)
        return UiText.StringResource(R.string.assistant_fact_span, counted(length, locale), from, to) to AssistantHighlight(inShort(length, locale), said("$from – $to"))
    }

    private fun clockChange(fact: Fact.ClockChange, now: ZonedDateTime, locale: Locale): Pair<UiText, AssistantHighlight?> {
        val change = fact.of(now) ?: return UiText.StringResource(R.string.assistant_fact_clocks_never) to null
        val date = change.dateTimeBefore.toLocalDate()
        val (from, to) = hour(change.dateTimeBefore.toLocalTime(), locale) to hour(change.dateTimeAfter.toLocalTime(), locale)
        return UiText.StringResource(R.string.assistant_fact_clocks, full(date, locale), from, to) to leaf(date, locale).copy(subtitle = said("${date.year} · $from → $to"))
    }

    private fun hour(time: LocalTime, locale: Locale): String = time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))

    /** The time, and the day with it where it is another one. */
    private fun moment(then: LocalDateTime, now: LocalDateTime, locale: Locale): String = if (then.toLocalDate() == now.toLocalDate()) hour(then.toLocalTime(), locale)
    else then.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.SHORT).withLocale(locale))

    /**
     * "17 × 23 = 391", and "10 ÷ 3 ≈ 3,3333" where the decimals go on. Of "49 € + 19 % = 58,31 €" it is as good to know
     * what the nineteen percent come to: that is the tip to leave, or what a discount saves.
     */
    private fun sum(sum: Fact.Sum, locale: Locale): Pair<UiText, AssistantHighlight> {
        val numbers = numbers(locale)
        val asked = sum.said.joinToString("") { part ->
            when (part) {
                is BigDecimal -> numbers.format(part)
                is Fact.Money -> amount(part.number, part.currency, locale)
                // Fifteen percent of eighty.
                PERCENT -> " % × "
                AssistantSums.PER_CENT -> " %"
                AssistantSums.ROOT_SIGN, POWER -> part.toString()
                else -> " $part "
            }
        }
        val result = amount(sum.result, sum.money, locale) + if (sum.isPercent) " %" else ""
        val sign = if (sum.isExact) "=" else "≈"
        // Behind the plus or the minus stands the percentage.
        val share = sum.share?.let { "${asked.substringAfterLast(" ${sum.said[1]} ")} $sign ${amount(it, sum.money, locale)}" }
        return said("$asked $sign $result" + share?.let { " ($it)" }.orEmpty()) to AssistantHighlight(
            lead = said(if (sum.isExact) result else "$sign $result"),
            title = said(asked),
            subtitle = share?.let(::said)
        )
    }

    /** A number as it is, and money the way the language writes it: "58,31 €", "$20", and no cents where there are none. */
    private fun amount(number: BigDecimal, money: String?, locale: Locale): String = if (money == null) numbers(locale).format(number)
    else NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance(money)
        maximumFractionDigits = CENT_DECIMALS
        minimumFractionDigits = if (number.stripTrailingZeros().scale() <= 0) 0 else CENT_DECIMALS
    }.format(number)

    /** "5 Meilen sind etwa 8,05 Kilometer": what it is large, and below it what it is the same as. */
    private fun measured(fact: Fact.Measured, locale: Locale): Pair<UiText, AssistantHighlight> {
        val numbers = numbers(locale)
        val asked = fact.said.joinToString(" ") { "${numbers.format(it.number)} ${it.unit}" }
        val result = "${numbers.format(fact.result)} ${fact.unit}"
        val text = if (fact.isExact) R.string.assistant_fact_measured else R.string.assistant_fact_measured_about
        return UiText.StringResource(text, asked, result) to AssistantHighlight(lead = said(if (fact.isExact) result else "≈ $result"), title = said(asked))
    }

    private fun numbers(locale: Locale): NumberFormat = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = MOST_DECIMALS }

    private fun full(date: LocalDate, locale: Locale): String =
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))

    private fun short(date: LocalDate, locale: Locale): String =
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

    private fun said(text: String): UiText = UiText.DynamicString(text)

    private val MEASURED = mapOf(
        ChronoUnit.DAYS to MeasureUnit.DAY, ChronoUnit.WEEKS to MeasureUnit.WEEK, ChronoUnit.MONTHS to MeasureUnit.MONTH, ChronoUnit.YEARS to MeasureUnit.YEAR
    )
    private const val LAST_DAY = 6L
    private const val WEEK = 7
    private const val HOUR = 60
    private const val PERCENT = '%'
    private const val POWER = '^'
    private const val MOST_DECIMALS = 6
    private const val CENT_DECIMALS = 2

    /** Any other number of them is worth a line. */
    private const val USUAL_SIDES = 6
    private const val AGAIN = "fact_again"
}
