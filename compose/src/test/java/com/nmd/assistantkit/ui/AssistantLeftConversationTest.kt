package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantContext
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The conversation left behind when the assistant opens a place of the app. */
class AssistantLeftConversationTest {

    /** It is taken once - a second visit does not take up the same conversation again. */
    @Test
    fun `a kept conversation is handed out once`() {
        AssistantLeftConversation.keep(
            AssistantLeftConversation.Left(
                messages = emptyList(),
                context = AssistantContext(),
                conversationId = 1L,
                topic = null,
                at = 3L
            )
        )

        assertEquals(1L, AssistantLeftConversation.take()?.conversationId)
        assertNull(AssistantLeftConversation.take())
    }

    /** Opening and showing come back; confirming and answering an old question do not. */
    @Test
    fun `only harmless buttons come back with it`() {
        assertTrue(AssistantChipAction.OpenSkill("x").isHarmless)
        assertTrue(AssistantChipAction.Ask("x").isHarmless)
        assertTrue("what was opened to look at it", AssistantChipAction.Undo { AssistantJobResult(true, UiText.DynamicString("x")) }.isHarmless)
        assertTrue(AssistantChipAction.OpenSheet(AssistantSheet.HISTORY).isHarmless)
        assertFalse(AssistantChipAction.RunSkill("x").isHarmless)
        assertFalse(AssistantChipAction.StartSkill("x").isHarmless)
        assertFalse(AssistantChipAction.Back.isHarmless)
    }
}