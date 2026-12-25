package com.nmd.assistantkit.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlin.math.abs

/**
 * What somebody asks again and again at this time: "Was steht heute an?" before work, the hours of the week on a
 * Friday afternoon.
 *
 * It is told from how the conversations of the history began, and from nothing else: nothing is written down for it,
 * and with the history it is gone. What counts is on how many days something was asked, not how often - and it is
 * offered, never done.
 */
internal object AssistantHabits {

    /** How far back a habit is looked for. */
    val AGO: Duration = Duration.ofDays(56)

    /**
     * What is usually asked around [now], what is most usual first - each the way it was put last.
     *
     * @param before the conversations that began since [AGO], in any order.
     * @param small the words that carry nothing in the language of the person ([AssistantIndex.stopWords]).
     */
    fun of(before: List<AssistantConversation>, now: LocalDateTime, small: Set<String>): List<AssistantConversation> {
        val zone = Assistant.clock().zone
        // Two sentences are the same request whatever their case, their marks and the small words in between.
        fun request(text: String) = AssistantEngine.tokenize(text).let { words ->
            words.filterNot { it in small || AssistantContents.saysNothing(it) }.ifEmpty { words }
        }
        return before.map { it to LocalDateTime.ofInstant(Instant.ofEpochMilli(it.id), zone) }
            .filter { (_, at) -> at <= now && Duration.between(at, now) <= AGO && isAround(at, now) }
            .groupBy { (one, _) -> one.question?.takeIf { it.length <= LONGEST }?.let(::request).orEmpty() }
            .filterKeys { it.isNotEmpty() }
            .mapNotNull { (_, same) ->
                val days = same.map { (_, at) -> at.toLocalDate() }.distinct()
                // Asked today already: whoever has the answer does not need the question.
                if (now.toLocalDate() in days || days.max() < now.toLocalDate().minusDays(LATELY)) return@mapNotNull null
                val isWeekly = days.count { it.dayOfWeek == now.dayOfWeek } >= DAYS
                // On most days, then - and what belongs to work is not brought up on a Sunday.
                val isDaily = days.map { it.dayOfWeek }.distinct().size >= DAYS && days.any { isFree(it.dayOfWeek) == isFree(now.dayOfWeek) }
                if (isWeekly || isDaily) days.size to same.maxBy { it.second }.first else null
            }
            .sortedWith(compareByDescending<Pair<Int, AssistantConversation>> { it.first }.thenByDescending { it.second.id })
            .map { it.second }.take(MOST)
    }

    /** Whether [at] is about the same time of day as [now], across midnight as well. */
    private fun isAround(at: LocalDateTime, now: LocalDateTime): Boolean {
        val apart = abs(at.toLocalTime().toSecondOfDay() - now.toLocalTime().toSecondOfDay())
        return minOf(apart, DAY_SECONDS - apart) <= AROUND.seconds
    }

    private fun isFree(day: DayOfWeek): Boolean = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY

    /** Twice may be chance. */
    private const val DAYS = 3

    /** What was not asked for this many days is a habit no more. */
    private const val LATELY = 21L

    private val AROUND: Duration = Duration.ofMinutes(90)
    private const val DAY_SECONDS = 24 * 60 * 60

    /** A story is not told every day. */
    private const val LONGEST = 80
    private const val MOST = 2
}
