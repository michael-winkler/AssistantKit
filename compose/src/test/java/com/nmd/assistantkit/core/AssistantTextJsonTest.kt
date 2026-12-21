package com.nmd.assistantkit.core

import com.nmd.assistantkit.text.UiText
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What the history writes down and reads back.
 *
 * **Why this exists.** It is the test that was missing. A stored answer came back without its
 * format arguments, and a text with `%1$d` and nothing to put there does not come back shortened -
 * it throws, while the list is being drawn. Opening the history crashed the app.
 *
 * The cause was a rule that sounded careful and was not: if any argument could not be written as a
 * plain value, **every** argument was dropped. Exactly one kind of argument could not - a nested
 * [UiText], and "3 Buchungen für **diese Woche**" has one.
 *
 * So what is checked here is not "does it survive a round trip" in general but the one property
 * that matters: **the arguments come back, all of them, in order**.
 */
class AssistantTextJsonTest {

    private fun roundTrip(text: UiText): UiText? =
        AssistantTextJson.read(JSONObject(AssistantTextJson.write(text).toString()))

    @Test
    fun `a fixed text comes back unchanged`() {
        assertEquals(
            UiText.DynamicString("Nein, gerade läuft keine Arbeitszeit."),
            roundTrip(UiText.DynamicString("Nein, gerade läuft keine Arbeitszeit."))
        )
    }

    @Test
    fun `a resource comes back with its arguments`() {
        val text = UiText.StringResource(42, "Montag", 3)

        assertEquals(text, roundTrip(text))
    }

    /** The quantity decides the form and therefore has to travel with it. */
    @Test
    fun `a plural keeps its quantity`() {
        val text = UiText.PluralResource(7, 3, 3, "07:30")

        assertEquals(text, roundTrip(text))
    }

    /**
     * The crash: an argument that is itself a text. Before, the plural came back without any
     * argument at all - and `getQuantityString` threw while drawing.
     */
    @Test
    fun `a nested text is not lost`() {
        val text = UiText.PluralResource(
            7,
            3,
            3,
            UiText.StringResource(99),
            "07:30"
        )

        val back = roundTrip(text) as UiText.PluralResource

        // All three, in the order they went in - before there were none.
        assertEquals(3, back.formatArgs.size)
        assertEquals(3, back.formatArgs[0])
        assertEquals(UiText.StringResource(99), back.formatArgs[1])
        assertEquals("07:30", back.formatArgs[2])
        assertEquals(text, back)
    }

    /** Nested inside a nested one too - the way must not end after one level. */
    @Test
    fun `two levels deep everything is kept as well`() {
        val text = UiText.StringResource(
            42,
            UiText.StringResource(43, UiText.DynamicString("diese Woche"))
        )

        assertEquals(text, roundTrip(text))
    }

    /** An entry without a recognisable kind is not a text - and must not invent one. */
    @Test
    fun `unknown JSON gives no text`() {
        assertNull(AssistantTextJson.read(JSONObject().put("kind", "irgendwas")))
        assertNull(AssistantTextJson.read(JSONObject()))
    }

    /** "%.1f" takes no whole number and no text: the kind of a figure has to survive. */
    @Test
    fun `a decimal stays one`() {
        val back = roundTrip(UiText.StringResource(42, 2.0, 1.5f)) as UiText.StringResource

        assertEquals(listOf<Any>(2.0, 1.5), back.formatArgs.toList())
    }
}
