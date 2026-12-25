package com.nmd.assistantkit.ui

import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantItself.Topic
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantSheet

/** What the assistant says about itself (see `AssistantItself`), with the way to where it can be seen or changed. */
internal object AssistantItselfReply {

    /**
     * @param canSpeak whether the device recognises speech at all.
     * @param starters what the app suggests to begin with, for "Was kannst du?".
     * @param isInOperation whether a question of an operation is open: then "Hilfe" is how to answer it.
     */
    fun message(
        id: Long, topic: Topic, canSpeak: Boolean, starters: List<AssistantChip> = emptyList(), isInOperation: Boolean = false
    ) = AssistantMessage(
        id = id,
        role = AssistantRole.BOT,
        text = UiText.StringResource(
            when (topic) {
                Topic.CAN -> if (isInOperation) R.string.assistant_itself_can_here else R.string.assistant_itself_can
                Topic.WHO -> R.string.assistant_itself_who
                Topic.LISTENING -> R.string.assistant_itself_listening
                Topic.DATA -> R.string.assistant_itself_data
                Topic.OFFLINE -> R.string.assistant_itself_offline
                Topic.VOICE -> if (canSpeak) R.string.assistant_help_a_voice else R.string.assistant_itself_voice_none
                Topic.UNDO -> R.string.assistant_help_a_undo
                Topic.LEARNING -> R.string.assistant_itself_learning
                Topic.FORGET -> R.string.assistant_itself_forget
                Topic.HISTORY -> R.string.assistant_itself_history
                Topic.LANGUAGES -> R.string.assistant_itself_languages
                Topic.WRONG -> R.string.assistant_itself_wrong
                // Said as to a person ([AssistantSocialReply]), or starting over.
                else -> throw IllegalArgumentException("Nothing about the assistant itself: $topic")
            }
        ),
        chips = when (topic) {
            Topic.CAN -> if (isInOperation) emptyList() else starters + open(AssistantSheet.CAPABILITIES, R.string.assistant_help_show_functions)
            Topic.LEARNING -> listOf(open(AssistantSheet.LEARNT, R.string.assistant_learnt_title))
            Topic.DATA, Topic.FORGET -> listOf(
                open(AssistantSheet.HISTORY, R.string.assistant_action_history), open(AssistantSheet.LEARNT, R.string.assistant_learnt_title)
            )
            Topic.HISTORY -> listOf(open(AssistantSheet.HISTORY, R.string.assistant_action_history))
            else -> emptyList()
        }
    )

    private fun open(sheet: AssistantSheet, label: Int) =
        AssistantChip(id = PREFIX + sheet.name, label = UiText.StringResource(label), action = AssistantChipAction.OpenSheet(sheet))

    private const val PREFIX = "_sheet_"
}
