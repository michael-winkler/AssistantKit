package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantContext
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * The conversation the assistant was left in, kept for the next visit.
 *
 * Process-wide and in memory only: the screen and its ViewModel are gone the moment the assistant
 * opens one of the four places, and nothing of the conversation survived that. A process that dies
 * loses this - the history still has the lines.
 */
internal object AssistantLeftConversation {

    data class Left(
        val messages: List<AssistantMessage>,
        val context: AssistantContext,
        val conversationId: Long,
        val topic: UiText?,
        val at: Long,
        /** The answers that say what was carried out, the newest last. */
        val done: List<Long> = emptyList()
    )

    private val _left = MutableStateFlow<Left?>(null)

    /**
     * What is kept, as it changes. Observed rather than read once: a screen opened again at once
     * starts its new conversation before the old one has been put away (see
     * [AssistantViewModel.onCleared]), and has to take it up when it arrives.
     */
    val left: StateFlow<Left?> = _left.asStateFlow()

    fun keep(conversation: Left) {
        _left.value = conversation
    }

    /** The kept conversation, once - whoever takes it owns it. */
    fun take(): Left? = _left.getAndUpdate { null }
}

/**
 * Whether a button can come back with an old conversation.
 *
 * Opening, showing and asking again are; anything that answers a question of the moment or carries
 * something out is not - "Ja, machen" from half an hour ago must not book today. Taking back what it did
 * is one: "Öffnen" is how somebody sees that the entry is wrong, and then they come back for it.
 */
internal val AssistantChipAction.isHarmless: Boolean
    get() = when (this) {
        is AssistantChipAction.Ask, is AssistantChipAction.OpenSkill,
        is AssistantChipAction.LocateSkill, is AssistantChipAction.OpenTarget,
        is AssistantChipAction.ShowDetail, is AssistantChipAction.ShowHelp,
        is AssistantChipAction.ModuleHelp, is AssistantChipAction.OpenSheet, is AssistantChipAction.Undo, AssistantChipAction.TellJoke -> true

        else -> false
    }

/** The buttons that answer, confirm or leave one particular step of an operation. */
internal val AssistantChipAction.isStepBound: Boolean
    get() = when (this) {
        is AssistantChipAction.Answer,
        is AssistantChipAction.RunSkill,
        AssistantChipAction.OpenPicker,
        AssistantChipAction.OpenDatePicker,
        AssistantChipAction.OpenTimePicker,
        AssistantChipAction.Back,
        AssistantChipAction.Confirm,
        AssistantChipAction.Cancel -> true

        else -> false
    }