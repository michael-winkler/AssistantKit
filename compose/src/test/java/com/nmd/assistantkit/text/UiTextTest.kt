package com.nmd.assistantkit.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * When two user texts count as the same.
 *
 * **Why this is worth a test.** Both resource forms carry a `vararg` array, and an array compares
 * by identity. A `data class` would therefore call two identical messages different - and in a
 * `StateFlow` that means the same error is emitted twice and the same answer is drawn twice. Both
 * classes write `equals`/`hashCode` by hand for exactly that reason, and a hand-written `equals` is
 * the kind of thing a later clean-up "simplifies" back into a data class.
 *
 * For [UiText.PluralResource] the count belongs in the comparison as well: "1 Urlaubstag" and
 * "3 Urlaubstage" are the same resource with the same arguments and still two different sentences.
 */
class UiTextTest {

    @Test
    fun `two resource texts with the same content are equal`() {
        val first = UiText.StringResource(42, "Montag", 3)
        val second = UiText.StringResource(42, "Montag", 3)

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun `other arguments mean another text`() {
        assertNotEquals(
            UiText.StringResource(42, "Montag"),
            UiText.StringResource(42, "Dienstag")
        )
    }

    @Test
    fun `two plurals with the same content are equal`() {
        val first = UiText.PluralResource(7, 3, 3, "diese Woche")
        val second = UiText.PluralResource(7, 3, 3, "diese Woche")

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    /**
     * The case the plural is about: same resource, same arguments, only the quantity differs - and
     * still two different sentences.
     */
    @Test
    fun `another quantity means another text`() {
        assertNotEquals(
            UiText.PluralResource(7, 1, "Urlaub"),
            UiText.PluralResource(7, 3, "Urlaub")
        )
    }

    @Test
    fun `a plural is never the same as a plain resource`() {
        val plain: UiText = UiText.StringResource(7, 3)
        val plural: UiText = UiText.PluralResource(7, 3, 3)

        assertNotEquals(plain, plural)
    }

    @Test
    fun `a fixed text compares by its content`() {
        assertEquals(UiText.DynamicString("fertig"), UiText.DynamicString("fertig"))
        assertNotEquals(UiText.DynamicString("fertig"), UiText.DynamicString("Fertig"))
    }
}