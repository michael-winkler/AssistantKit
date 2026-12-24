package com.nmd.assistantkit.flow

import com.nmd.assistantkit.core.AssistantRepeats
import java.time.LocalDate

/**
 * Keeps a day and how often it comes back together.
 *
 * An operation has them as two values, and to whoever says them they are one: "no, on Tuesday" about
 * "every Monday" means every Tuesday. Changed alone, one would stand there against the other, and the app
 * would save whichever it looks at first.
 *
 * Only computes, and only reads the draft (see [AssistantFlow]).
 */
internal class AssistantFlowRepeating(private val flow: AssistantFlow, private val values: Map<String, String>, private val today: LocalDate) {

    /**
     * @property changes the values that change along with it.
     * @property again the question how often, where nothing says what becomes of it: "Mondays and Wednesdays",
     * put onto a Friday.
     */
    class Following(val changes: List<Pair<AssistantStep, String>> = emptyList(), val again: AssistantStep? = null)

    /** What follows from [changes], the new values by their slot. */
    fun following(changes: Map<String, String>): Following {
        val now = values + changes
        val steps = now.keys.mapNotNull { flow.stepFor(it, now) }
        val often = steps.firstOrNull { isRepetition(it, now) } ?: return Following()
        val day = steps.singleOrNull { it.kind == AssistantSlotKind.DATE } ?: return Following()
        // Both were said, or neither of them.
        if ((often.slot in changes) == (day.slot in changes)) return Following()

        val said = now.getValue(often.slot)
        val repeat = AssistantRepeats.of(said, today) ?: return Following()
        val date = runCatching { LocalDate.parse(now.getValue(day.slot)) }.getOrNull() ?: return Following()
        if (repeat.next(date) == date) return Following()
        if (often.slot in changes) {
            // "Every Friday" instead of every Monday begins this week, unless it was to begin later on.
            val from = if (date < today.plus(repeat.every.toLong(), repeat.unit)) today else date
            return Following(listOfNotNull(flow.parse(day, repeat.next(from).toString())?.let { day to it }))
        }
        val moved = AssistantRepeats.moved(said, date, today)?.let { flow.parse(often, it) }
        return if (moved == null) Following(again = often) else Following(listOf(often to moved))
    }

    /** Whether the value of [step] says how often something comes back, in words. */
    fun isRepetition(step: AssistantStep, now: Map<String, String> = values): Boolean =
        step.kind == AssistantSlotKind.CHOICE && AssistantRepeats.of(now[step.slot].orEmpty(), today) != null
}
