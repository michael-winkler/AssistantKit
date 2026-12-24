package com.nmd.assistantKitSample

import com.nmd.assistantkit.core.AssistantContents
import com.nmd.assistantkit.core.AssistantDates
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantRepeats
import com.nmd.assistantkit.core.AssistantTimes
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowStart
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** One question, one summary, one save: the smallest multi-step operation. */
class NoteCreateFlow : AssistantFlow {

    override val job: String = SampleJob.NOTE_CREATE.name

    override val stepCount: Int = 1

    override suspend fun prepare(): AssistantFlowStart = AssistantFlowStart.Ready(
        intro = UiText.StringResource(R.string.note_create_intro),
        step = textStep()
    )

    // The text is all a note has, so a day in it stays in it.
    override fun prefill(text: String): Map<String, String> =
        AssistantContents.text(text, keepsDates = true)?.let { mapOf(SLOT_TEXT to it) }.orEmpty()

    override fun parse(step: AssistantStep, input: String): String? = input.trim().ifBlank { null }

    override fun next(values: Map<String, String>): AssistantStep? =
        if (values.containsKey(SLOT_TEXT)) null else textStep()

    override fun summary(values: Map<String, String>): List<AssistantSummaryRow> = listOf(
        AssistantSummaryRow(
            label = UiText.StringResource(R.string.note_create_label_text),
            value = UiText.DynamicString(values[SLOT_TEXT].orEmpty()),
            slot = SLOT_TEXT
        )
    )

    override suspend fun submit(values: Map<String, String>): AssistantJobResult {
        val note = values[SLOT_TEXT].orEmpty()
        SampleStore.notes += note
        return AssistantJobResult(
            success = true,
            text = UiText.PluralResource(R.plurals.note_create_done, SampleStore.notes.size, SampleStore.notes.size),
            route = SampleRoute.NOTES,
            undo = {
                SampleStore.notes.remove(note)
                AssistantJobResult(success = true, text = UiText.StringResource(R.string.note_create_undone))
            }
        )
    }

    private fun textStep() = AssistantStep(
        slot = SLOT_TEXT,
        question = UiText.StringResource(R.string.note_create_ask_text),
        kind = AssistantSlotKind.TEXT
    )

    private companion object {
        const val SLOT_TEXT = "text"
    }
}

/**
 * Day, time and text. What the first sentence already says ("morgen um 9 an den Zahnarzt") is
 * filled in by [prefill], so the assistant only asks for what is missing.
 *
 * How often it comes back ("jeden Montag") is never asked for: whoever wants that says so, and the
 * summary shows it. Without that line one Monday would be written down and nobody would notice.
 */
class ReminderCreateFlow : AssistantFlow {

    override val job: String = SampleJob.REMINDER_CREATE.name

    override val stepCount: Int = 3

    override suspend fun prepare(): AssistantFlowStart = AssistantFlowStart.Ready(
        intro = UiText.StringResource(R.string.reminder_create_intro),
        step = step(SLOT_DATE)
    )

    override fun prefill(text: String): Map<String, String> = buildMap {
        dayOf(text)?.let { put(SLOT_DATE, it) }
        AssistantTimes.times(text).firstOrNull()?.let { put(SLOT_TIME, it) }
        AssistantRepeats.of(text)?.let { put(SLOT_REPEATS, it.said) }
        AssistantContents.text(AssistantRepeats.without(text))?.let { put(SLOT_TEXT, it) }
    }

    override fun parse(step: AssistantStep, input: String): String? = when (step.slot) {
        SLOT_DATE -> dayOf(input)
        SLOT_TIME -> AssistantTimes.time(input)
        SLOT_REPEATS -> AssistantRepeats.of(input)?.said
        else -> input.trim().ifBlank { null }
    }

    // A reminder is about a day still to come: "am 5. Januar", said in December, is the next one.
    private fun dayOf(text: String): String? =
        (AssistantRepeats.first(text) ?: AssistantDates.day(text, ahead = true))?.toString()

    override fun next(values: Map<String, String>): AssistantStep? =
        listOf(SLOT_DATE, SLOT_TIME, SLOT_TEXT).firstOrNull { it !in values }?.let(::step)

    // The repetition is not asked for, but it can be changed or left out once it is there.
    override fun stepFor(slot: String, values: Map<String, String>): AssistantStep = step(slot)

    override fun summary(values: Map<String, String>): List<AssistantSummaryRow> = listOfNotNull(
        row(R.string.reminder_label_date, readable(values[SLOT_DATE]), SLOT_DATE),
        row(R.string.reminder_label_time, values[SLOT_TIME].orEmpty(), SLOT_TIME),
        repetition(values)?.let { row(R.string.reminder_label_repeats, it, SLOT_REPEATS) },
        row(R.string.reminder_label_text, values[SLOT_TEXT].orEmpty(), SLOT_TEXT)
    )

    override suspend fun submit(values: Map<String, String>): AssistantJobResult {
        val repetition = repetition(values)
        val day = repetition ?: readable(values[SLOT_DATE])
        val time = values[SLOT_TIME].orEmpty()
        val reminder = "$day $time ${values[SLOT_TEXT].orEmpty()}"
        SampleStore.reminders += reminder
        return AssistantJobResult(
            success = true,
            text = UiText.StringResource(if (repetition == null) R.string.reminder_done else R.string.reminder_done_repeats, day, time),
            route = SampleRoute.REMINDERS,
            undo = {
                SampleStore.reminders.remove(reminder)
                AssistantJobResult(success = true, text = UiText.StringResource(R.string.reminder_undone))
            }
        )
    }

    /** Skipped, the value is empty: the reminder comes once. */
    private fun repetition(values: Map<String, String>): String? = values[SLOT_REPEATS]?.ifEmpty { null }

    private fun step(slot: String) = when (slot) {
        SLOT_DATE -> AssistantStep(slot, UiText.StringResource(R.string.reminder_ask_date), AssistantSlotKind.DATE)
        SLOT_TIME -> AssistantStep(slot, UiText.StringResource(R.string.reminder_ask_time), AssistantSlotKind.TIME)
        SLOT_REPEATS -> AssistantStep(slot, UiText.StringResource(R.string.reminder_ask_repeats), AssistantSlotKind.CHOICE, optional = true)
        else -> AssistantStep(slot, UiText.StringResource(R.string.reminder_ask_text), AssistantSlotKind.TEXT)
    }

    private fun row(label: Int, value: String, slot: String) =
        AssistantSummaryRow(UiText.StringResource(label), UiText.DynamicString(value), slot)

    private fun readable(iso: String?): String = iso?.let {
        LocalDate.parse(it).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }.orEmpty()

    private companion object {
        const val SLOT_DATE = "date"
        const val SLOT_TIME = "time"
        const val SLOT_REPEATS = "repeats"
        const val SLOT_TEXT = "text"
    }
}