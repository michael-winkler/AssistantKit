package com.nmd.assistantkit.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantVariationTest {

    @Test
    fun `the wording follows the turn and repeats the same way`() {
        val wordings = listOf(1, 2, 3)
        assertEquals(listOf(1, 2, 3, 1, 2), (0L..4L).map { AssistantVariation.pick(it, wordings) })
        assertEquals(AssistantVariation.pick(7, wordings), AssistantVariation.pick(7, wordings))
        assertEquals(1, AssistantVariation.pick(-3, wordings))
    }
}