package com.nmd.assistantkit.flow

import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.text.UiText

/** The kind of a follow-up question - it decides what the screen lets it be answered with. */
enum class AssistantSlotKind {

    /** A date. Chips for today/tomorrow/yesterday, plus the date picker. */
    DATE,

    /** A time. Chips for the usual times, plus the time picker. */
    TIME,

    /** A choice from a list. Short lists become chips, long ones the search sheet. */
    CHOICE,

    /** Free text. */
    TEXT,

    /** A number. */
    NUMBER
}

/**
 * One answer offered for a follow-up question.
 *
 * @property value The value that is taken over - not the text shown. For a cost unit that is the
 * number, not "4711 · Umbau Halle 3".
 */
data class AssistantOption(val value: String, val label: UiText)

/**
 * A follow-up question of the assistant.
 *
 * @property slot Id of the value; the answer is filed under it.
 * @property question The question, worded as it stands in the conversation.
 * @property options Suggestions to tap. They do **not** replace the keyboard: whoever prefers to
 * type or to speak arrives at the same place (see `parse`).
 * @property searchable Long lists get a search sheet instead of a chip row. Where the line runs is
 * the operation's own decision - it knows how many entries to expect.
 * @property optional The value may be skipped.
 */
data class AssistantStep(
    val slot: String,
    val question: UiText,
    val kind: AssistantSlotKind,
    val options: List<AssistantOption> = emptyList(),
    val searchable: Boolean = false,
    val optional: Boolean = false
)

/**
 * One line of the summary shown before sending.
 *
 * @property slot The value the line came from. When it is set, the line can be tapped and
 * corrected **on its own** - whoever mistyped one digit does not answer the whole operation again.
 * @property isChanged The value was another one a moment ago. The assistant sets it, so that the line that was put right
 * is found at a glance.
 */
data class AssistantSummaryRow(
    val label: UiText,
    val value: UiText,
    val slot: String? = null,
    val isChanged: Boolean = false
)

/** The result of preparing an operation. */
sealed interface AssistantFlowStart {

    /** The operation can begin; this is its first question. */
    data class Ready(val intro: UiText, val step: AssistantStep) : AssistantFlowStart

    /** The operation cannot start - because the form model failed to load, for instance. */
    data class Failed(val text: UiText) : AssistantFlowStart
}

/**
 * A multi-step operation the assistant carries out **in the conversation**.
 *
 * **Why in the conversation and not in the form.** Whoever asks the assistant does not want to be
 * pushed into a form halfway through and start again there. So the operation asks exactly the
 * questions the backend requires - no more - and sends the booking itself. The form stays where it
 * is: it can do more, and whoever needs every field is faster there.
 *
 * **One way to the backend.** An operation builds the same state the form builds and sends it
 * through the same conversion. There is no second mapping of the backend's fields.
 *
 * The sequence in the ViewModel is always the same:
 * `prepare()` -> ask -> `parse()` -> remember the value -> `next()` -> ... -> `summary()` ->
 * `submit()`.
 *
 * **What reads text is called away from the main thread**: [prefill], [parse] and, while a
 * correction is looked for, [next]. Reading a sentence is work, and the screen keeps moving
 * meanwhile. They only compute; whatever touches the interface belongs nowhere in here.
 * One call follows the other, never two at once.
 */
interface AssistantFlow {

    /**
     * The id of the action this operation stands for - the same string the skill carries in
     * [com.nmd.assistantkit.core.AssistantSkill.job].
     */
    val job: String

    /**
     * How many questions there will be in total - for the progress shown on each of them.
     *
     * The value is only settled after `prepare()`: whether kilometres or climbing height are asked
     * about is decided by this user's rules. `0` means "unknown"; the assistant then shows no
     * progress at all - a wrong number would be worse than none.
     */
    val stepCount: Int
        get() = 0

    /**
     * The verb on the summary's confirm button - the same one the matching form uses.
     *
     * A work time is "Erfassen", a leave is "Beantragen"; a button that says "Absenden" for
     * both reads like a message going out. Operations without a verb of their own fall back to
     * "Erstellen".
     */
    val confirmLabel: UiText
        get() = UiText.StringResource(R.string.assistant_action_create)

    /**
     * Loads what the operation needs and returns the first question.
     *
     * Here - and only here - the backend's form model is fetched: the lists, the default values
     * and this user's rules.
     */
    suspend fun prepare(): AssistantFlowStart

    /**
     * Takes from the first sentence whatever is already in it.
     *
     * "Trag mir für gestern 7 bis 16 auf 4711 ein" carries four of the seven values. An assistant
     * that asks for them one by one anyway is slower than the form - and the user has just typed
     * or spoken them.
     *
     * Returned is only what is recognised **for certain**. When in doubt it asks: a wrongly
     * guessed time is noticed in the summary at the earliest, and there only by whoever reads it.
     *
     * An answer is given to it as well, as it may bring more than was asked for ("morgen um neun" to
     * the question for the day). Only what is still open is taken from there, never the text.
     */
    fun prefill(text: String): Map<String, String> = emptyMap()

    /**
     * Understands one answer.
     *
     * @return The value taken over, or `null` when the input could not be read. The assistant then
     * asks the same question again - with a hint about what it expects.
     */
    fun parse(step: AssistantStep, input: String): String?

    /** The next open question - or `null` when everything is together. */
    fun next(values: Map<String, String>): AssistantStep?

    /**
     * The question for one value that was given before - to ask it again, and to read what is to stand
     * there instead.
     *
     * That is the one [next] asks when only this value is missing. An operation answers it itself for
     * what it never asks for on its own: "every Monday" stands in the summary only where somebody said
     * it, and is to be changed there like everything else.
     */
    fun stepFor(slot: String, values: Map<String, String>): AssistantStep? =
        next(values - slot)?.takeIf { it.slot == slot }

    /**
     * The last step before the summary.
     *
     * Here an operation fetches something the user should read **before** confirming - how many
     * working days a leave period covers, for instance. Whoever has nothing to fetch leaves it
     * empty.
     */
    suspend fun beforeSummary(values: Map<String, String>) = Unit

    /** What is going to be booked, one line per value. */
    fun summary(values: Map<String, String>): List<AssistantSummaryRow>

    /** Sends the operation. */
    suspend fun submit(values: Map<String, String>): AssistantJobResult
}