package com.nmd.assistantkit.core

import com.nmd.assistantkit.text.UiText

/**
 * Something the assistant **shows** instead of saying it.
 *
 * **Why a sheet and not a sentence.** "Zeige mir meine Arbeitszeiten von dieser Woche" has an
 * answer that is a table, not a sentence. Poured into the conversation it becomes a wall of text
 * that scrolls away the moment the next message arrives, and the reader has to hold the columns in
 * their head. As a sheet it stands still, can be scrolled on its own, and closes without losing
 * anything - the conversation underneath is untouched.
 *
 * **Why it is a data set and not a screen.** Every read-only answer of the assistant uses this
 * one shape: a title, a few groups, rows of label and value. So the sheet is written once and
 * every future "show me ..." skill fills it - the working times today, a week, the leave account,
 * the next public holidays. Nothing here knows Compose; the host's jobs build
 * it without a Context, exactly like every other answer.
 *
 * **Why rows can carry a route.** A row that stands for one booking should lead to that booking.
 * Reading it and then hunting for it in the list is the detour the assistant exists to remove.
 *
 * @property title The heading of the sheet.
 * @property subtitle One line under it - the period, the total, whatever frames the rows.
 * @property groups The content. More than one group only when the rows really fall into parts
 * (working times and set-up times, say); a single group needs no heading.
 * @property route Where "Open" leads from the sheet - the module the rows come from.
 * @property icon The icon of the skill that produced it.
 * @property highlight One value that is the whole answer - a date, a total. It stands **in the
 * conversation**, not only in the sheet: "Wann ist der nächste Feiertag?" is answered by one date,
 * and making the reader open a sheet for a single line is a detour, not a presentation.
 */
data class AssistantDetail(
    val title: UiText,
    val subtitle: UiText? = null,
    val groups: List<AssistantDetailGroup> = emptyList(),
    val route: Any? = null,
    val icon: AssistantIcon? = null,
    val highlight: AssistantHighlight? = null
) {

    /** Nothing to show - the sheet is not opened for an empty answer. */
    val isEmpty: Boolean
        get() = groups.all { it.rows.isEmpty() }
}

/**
 * A block of rows with an optional heading.
 *
 * @property heading `null` for the only group there is; a heading over a single block is noise.
 */
data class AssistantDetailGroup(
    val heading: UiText? = null,
    val rows: List<AssistantDetailRow> = emptyList()
)

/**
 * One row of a sheet.
 *
 * @property label The left-hand side: the day, the name of the value.
 * @property value The right-hand side - what the row is about.
 * @property note A quieter second line: cost unit, activity, a remark.
 * @property route Tapping the row opens this place. `null` makes the row a plain readable line.
 * @property link Tapping the row hands this URI to the system instead - `tel:` for a phone number,
 * `mailto:` for an address, `geo:` for a place. A number read out of an answer and then typed into
 * the dialler by hand is the detour once more; the system already knows how to call it. Used only
 * where [route] is `null`.
 */
data class AssistantDetailRow(
    val label: UiText,
    val value: UiText,
    val note: UiText? = null,
    val route: Any? = null,
    val link: String? = null
)

/**
 * The one thing an answer is really about.
 *
 * **Why a card and not a sentence.** Some answers are a single value with a couple of words around
 * it: a date, a balance, a duration. Poured into a sentence, the value has to be found by reading;
 * as a card with the value set apart, it is read at a glance and the sentence beside it only says
 * what it means.
 *
 * **Why the date is split up.** A date block - month above, day below - is recognised as a date
 * before it is read as one, which "03.10.2026" never is. Where there is no date, [lead] simply
 * carries the value itself: "12" days, "27,4" hours.
 *
 * @property lead The big value - the day of the month, the number.
 * @property caption The line above it - the month, the unit. `null` leaves it out.
 * @property title What the value is.
 * @property subtitle One quiet line under it - the weekday, how far away it is.
 * @property isComplete The value and its lines are the whole answer: the sentence is read out, copied and kept, and not
 * drawn over them as well. Without it the words of the two are compared, and the sentence stands there for what the
 * value does not say.
 */
data class AssistantHighlight(
    val lead: UiText,
    val title: UiText,
    val caption: UiText? = null,
    val subtitle: UiText? = null,
    val isComplete: Boolean = false
)