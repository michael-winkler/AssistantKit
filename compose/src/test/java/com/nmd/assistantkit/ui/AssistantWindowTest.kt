package com.nmd.assistantkit.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The assistant takes the measure of the host app on a large window: one column of
 * 560 dp in the middle, two where the app takes two, and no answer wider than a column. The window
 * rule is Material's window size classes, walked through their corners.
 */
class AssistantWindowTest {

    @Test
    fun `the window takes two columns exactly where the app takes two`() {
        val corners = listOf(
            Triple(412, 915, false), // telephone upright
            Triple(915, 412, true), // telephone lying down
            Triple(800, 1280, false), // tablet upright
            Triple(1280, 800, true), // tablet lying down
            Triple(900, 1400, true), // large tablet upright
            Triple(700, 500, false),
            Triple(568, 320, false), // small telephone lying down
            Triple(600, 479, true),
            Triple(599, 400, false),
            Triple(840, 1000, true),
            Triple(839, 1000, false),
            Triple(802, 802, false), // open foldable, square
            Triple(1024, 768, true),
            Triple(768, 1024, false),
            Triple(480, 768, false),
            Triple(768, 480, false)
        )
        corners.forEach { (width, height, two) ->
            assertEquals("$width x $height", two, isAssistantTwoColumn(width.dp, height.dp))
        }
    }

    @Test
    fun `one column is a column of the app, two are the app's page of two`() {
        assertEquals(560.dp + AssistantContentInset * 2, assistantContentMaxWidth(twoColumn = false))
        assertEquals(1144.dp + AssistantContentInset * 2, assistantContentMaxWidth(twoColumn = true))
    }

    @Test
    fun `an answer is never wider than a column of the app`() {
        assertTrue(assistantBubbleMaxWidth(380.dp) < 380.dp)
        assertEquals(560.dp, assistantBubbleMaxWidth(1144.dp))
        assertFalse(assistantBubbleMaxWidth(2000.dp) > 560.dp)
    }
}