package com.nmd.assistantkit.core

import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantTone
import java.time.LocalDate

/** References are scoped to the last visible answer, never to an unrelated older list. */
object AssistantReplyResolver {

    /** What a reply to the last answer refers to. */
    sealed interface Reply {

        /** One chip of the answer, as if it had been tapped. */
        data class Choice(val chip: AssistantChip) : Reply

        /**
         * One row of a shown detail, alone in a detail of its own.
         *
         * @property source the whole detail the row came from - "den danach" steps on from it.
         * @property position the row's zero-based position in [source].
         */
        data class Row(
            val detail: AssistantDetail,
            val source: AssistantDetail,
            val position: Int
        ) : Reply

        /** The answer again, without running its operation a second time. */
        data class Repeat(val message: AssistantMessage) : Reply

        /** "Wo finde ich das?" about the one screen the answer offered. */
        data class Location(val skillId: String) : Reply

        /** "Wo finde ich das?" while the answer offered several screens - ask which. */
        data class ChooseLocation(val chips: List<AssistantChip>) : Reply

        /** "Öffne das" while the answer offered several screens - ask which. */
        data class ChooseOpen(val chips: List<AssistantChip>) : Reply

        /** "Den vom Freitag" while no shown row is from a Friday. */
        data object NoRow : Reply

        /**
         * "Den versendeten" while several rows are: those rows, to choose from - never one of them
         * picked by chance.
         */
        data class SeveralRows(val detail: AssistantDetail) : Reply

        /** A reference that points at nothing shown: out of range, ambiguous or a write control. */
        data object Unresolved : Reply
    }

    /**
     * What [text] refers to in [message], the last visible answer.
     *
     * @param selection the row shown last, for "den davor" / "den danach".
     * @return `null` when the text is no reference at all and goes on to ordinary understanding.
     * An ordinal never confirms a write: confirmation and flow chips stay [Reply.Unresolved].
     */
    fun resolve(
        text: String,
        message: AssistantMessage,
        selection: Reply.Row? = null,
        today: LocalDate = Assistant.today()
    ): Reply? {
        if (AssistantReferences.repeats(text)) return Reply.Repeat(message)
        val openOffers = message.chips.filter { it.action is AssistantChipAction.OpenSkill }
        if (AssistantReferences.asksLocation(text)) {
            return openOffers.singleOrNull()?.let {
                Reply.Location((it.action as AssistantChipAction.OpenSkill).skillId)
            } ?: openOffers.takeIf { it.size > 1 }?.let { Reply.ChooseLocation(it) }
        }
        if (AssistantReferences.opensReference(text)) {
            return openOffers.singleOrNull()?.let { Reply.Choice(it) }
                ?: openOffers.takeIf { it.size > 1 }?.let { Reply.ChooseOpen(it) }
        }
        if (AssistantReferences.confirms(text) && message.tone == AssistantTone.NEUTRAL) {
            val offers = message.chips.filter {
                it.action is AssistantChipAction.StartSkill || it.action is AssistantChipAction.OpenSkill ||
                        it.action is AssistantChipAction.ShowDetail
            }
            if (offers.isNotEmpty()) {
                return offers.singleOrNull()?.let { Reply.Choice(it) } ?: Reply.Unresolved
            }
        }
        AssistantReferences.offset(text)?.let { offset ->
            return selection?.let { row(it.source, it.position + offset) } ?: Reply.Unresolved
        }
        // "Nein, den anderen" - of two rows, the one not shown last.
        if (selection != null && AssistantReferences.other(text)) {
            val count = selection.source.groups.sumOf { it.rows.size }
            return if (count == 2) row(selection.source, 1 - selection.position) else Reply.Unresolved
        }

        val detail = message.chips.mapNotNull {
            (it.action as? AssistantChipAction.ShowDetail)?.detail
        }.singleOrNull()
        if (detail != null && !detail.isEmpty) {
            val rows = detail.groups.flatMap { it.rows }
            val position = AssistantReferences.position(text, rows.size)
            if (position != null) return row(detail, position)
            if (AssistantReferences.isPosition(text)) return Reply.Unresolved
            // "Den vom Montag", "den offenen" - the one row that carries what the reference names.
            val named = AssistantReferences.attributeMatches(text, rows.map(::visible), today) ?: return null
            return when (named.size) {
                0 -> Reply.NoRow
                1 -> row(detail, named.single())
                else -> Reply.SeveralRows(
                    detail.copy(
                        groups = listOf(AssistantDetailGroup(rows = named.map { rows[it] })),
                        highlight = null
                    )
                )
            }
        }

        val choices = message.chips
        val position = AssistantReferences.position(text, choices.size)
            ?: return if (AssistantReferences.isPosition(text)) Reply.Unresolved else null
        val chip = choices[position]
        // Confirmation, cancellation and flow controls require their own explicit wording.
        return when (chip.action) {
            is AssistantChipAction.StartSkill, is AssistantChipAction.OpenSkill,
            is AssistantChipAction.ShowHelp, is AssistantChipAction.ModuleHelp,
            is AssistantChipAction.ShowDetail, is AssistantChipAction.Answer,
            is AssistantChipAction.LocateSkill -> Reply.Choice(chip)

            else -> Reply.Unresolved
        }
    }

    /**
     * What a row shows, as far as it can be read without a screen: the texts the backend sent and
     * the values filled into the app's own sentences. A resource text itself is not readable here,
     * and the rows that form lists carry backend text.
     */
    private fun visible(row: AssistantDetailRow): String =
        listOfNotNull(row.label, row.value, row.note).joinToString(" ") { plain(it) }

    private fun plain(text: UiText): String = when (text) {
        is UiText.DynamicString -> text.value
        is UiText.StringResource -> text.formatArgs.joinToString(" ") { (it as? UiText)?.let(::plain) ?: it.toString() }
        is UiText.PluralResource -> text.formatArgs.joinToString(" ") { (it as? UiText)?.let(::plain) ?: it.toString() }
    }

    private fun row(detail: AssistantDetail, position: Int): Reply.Row? {
        val row = detail.groups.flatMap { it.rows }.getOrNull(position) ?: return null
        // Show original data. A reference never invents a delete or mutation operation.
        return Reply.Row(
            detail.copy(
                groups = listOf(AssistantDetailGroup(rows = listOf(row))),
                route = row.route,
                highlight = null
            ),
            source = detail,
            position = position
        )
    }
}