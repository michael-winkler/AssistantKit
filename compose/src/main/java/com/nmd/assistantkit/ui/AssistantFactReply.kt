package com.nmd.assistantkit.ui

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
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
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
        val (text, highlight) = when (fact) {
            is Fact.Time -> time(fact, LocalDateTime.now(fact.zone?.let(clock::withZone) ?: clock), locale)
            is Fact.Day -> UiText.StringResource(
                when {
                    fact.isToday -> R.string.assistant_fact_today
                    fact.date < LocalDate.now(clock) -> R.string.assistant_fact_day_past
                    else -> R.string.assistant_fact_day
                }, full(fact.date, locale)
            ) to leaf(fact.date, locale)
            is Fact.Until -> until(fact, locale)
            is Fact.Week -> week(fact, LocalDate.now(clock), locale)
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
            tone = AssistantTone.ANSWER,
            highlight = highlight.copy(isComplete = true),
            icon = when (fact) {
                is Fact.Time -> AssistantIcon.CLOCK
                is Fact.Sum -> AssistantIcon.SUM
                is Fact.Measured -> AssistantIcon.MEASURE
                is Fact.Coin, is Fact.Dice, is Fact.AnyNumber, is Fact.AnyOf -> AssistantIcon.CHANCE
                is Fact.Day, is Fact.Until, is Fact.Week -> AssistantIcon.CALENDAR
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

    private fun until(fact: Fact.Until, locale: Locale): Pair<UiText, AssistantHighlight> =
        if (fact.days == 0) UiText.StringResource(R.string.assistant_fact_until_today) to AssistantHighlight(
            lead = UiText.StringResource(R.string.assistant_date_today), title = said(full(fact.date, locale))
        )
        else UiText.PluralResource(R.plurals.assistant_fact_until, fact.days, fact.days, full(fact.date, locale)) to AssistantHighlight(
            lead = said(NumberFormat.getIntegerInstance(locale).format(fact.days)),
            caption = UiText.PluralResource(R.plurals.assistant_fact_days, fact.days),
            title = said(full(fact.date, locale))
        )

    private fun week(fact: Fact.Week, today: LocalDate, locale: Locale): Pair<UiText, AssistantHighlight> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val short = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        return UiText.StringResource(R.string.assistant_fact_week, fact.number) to AssistantHighlight(
            lead = said(fact.number.toString()),
            caption = UiText.StringResource(R.string.assistant_fact_week_short),
            title = said(monday.format(short) + " – " + monday.plusDays(LAST_DAY).format(short))
        )
    }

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

    private fun said(text: String): UiText = UiText.DynamicString(text)

    private const val LAST_DAY = 6L
    private const val PERCENT = '%'
    private const val POWER = '^'
    private const val MOST_DECIMALS = 6
    private const val CENT_DECIMALS = 2

    /** Any other number of them is worth a line. */
    private const val USUAL_SIDES = 6
    private const val AGAIN = "fact_again"
}
