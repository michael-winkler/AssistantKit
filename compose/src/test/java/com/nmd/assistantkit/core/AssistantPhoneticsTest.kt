package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a word sounds like.
 *
 * **Why this is worth having.** The matcher already forgives one wrong letter, which catches a thumb
 * slipping on a phone. It does not catch the other half: a recogniser in a hall with a mixer running
 * does not drop a letter, it hears a different one - and always the same ones, D for T, B for P, K
 * for C, S for Z. Several of those are two edits apart, which is one more than the typo rule allows.
 *
 * The Cologne process (Postel, 1969) is the German counterpart to Soundex and what German record
 * linkage has used ever since. What is tested here is the published table, not an idea of it.
 */
class AssistantPhoneticsTest {

    /** The example the procedure is usually shown with: one name, four spellings. */
    @Test
    fun `the same name in four spellings is one code`() {
        val meier = AssistantPhonetics.code("meier")

        listOf("maier", "mayer", "mayr").forEach { spelling ->
            assertEquals(spelling, meier, AssistantPhonetics.code(spelling))
        }
    }

    /** The three steps: encode, drop a repeat, drop every zero but a leading one. */
    @Test
    fun `the code follows the published procedure`() {
        // M=6, U=0, E=0, L=5, L=5, E=0, R=7 -> 6005507 -> 60507 -> 657. The published code for
        // "Mueller" is exactly that, and it is the example the procedure is usually shown with.
        assertEquals("657", AssistantPhonetics.code("mueller"))

        // W=3, I=0, K=4, I=0, P=1, E=0, D=2, I=0, A=0 -> 304010200 -> 3040102 0 -> 3412
        assertEquals("3412", AssistantPhonetics.code("wikipedia"))

        // A leading vowel is kept.
        assertTrue(AssistantPhonetics.code("urlaub").startsWith("0"))
    }

    /** The consonants a microphone confuses are the ones the code makes equal. */
    @Test
    fun `the sounds a recogniser mixes up come out equal`() {
        listOf(
            "gleitzeit" to "gleidzeit",
            "reisekosten" to "reisekosden",
            "krankmeldung" to "kranckmeldung",
            "sicherheitspass" to "sicherheidspass"
        ).forEach { (written, heard) ->
            assertTrue(
                "$written / $heard",
                AssistantPhonetics.sameSound(written, heard)
            )
        }
    }

    /** And two different words stay two different words. */
    @Test
    fun `different words keep different codes`() {
        listOf(
            "urlaub" to "arbeit",
            "dokumente" to "mitarbeiter",
            "feiertag" to "fahrtkosten"
        ).forEach { (one, other) ->
            assertNotEquals("$one / $other", AssistantPhonetics.code(one), AssistantPhonetics.code(other))
        }
    }

    /** Nothing in, nothing out - and no crash on the way. */
    @Test
    fun `an empty word has no sound`() {
        assertEquals("", AssistantPhonetics.code(""))
        assertEquals("", AssistantPhonetics.code("123"))
        assertFalse(AssistantPhonetics.sameSound("", ""))
    }

    // ------------------------------------------------------------------- in the matcher

    private val index = AssistantFixture.index

    /**
     * A misheard word reaches its capability - and it is the **weakest** evidence there is.
     *
     * "Urlaup beantragen" is one sound and two spellings. That it arrives at all is the point of
     * the rule; that it arrives with fewer points than a word somebody spelled correctly is the
     * safeguard around it.
     */
    @Test
    fun `a misheard word still arrives, and counts least`() {
        val heard = AssistantEngine.rank("Urlaup beantragen", index)
        val written = AssistantEngine.rank("Urlaub beantragen", index)

        assertEquals(
            AssistantFixture.request.id,
            heard.firstOrNull()?.skill?.id
        )
        assertTrue(
            "Gehört darf nie so viel zählen wie geschrieben",
            heard.first().points < written.first().points
        )
    }

    /** Short words are left alone: below seven letters a code is shared by half the language. */
    @Test
    fun `a short word is not matched by its sound`() {
        // "az" and "as" are one sound and two entirely different things.
        assertEquals(AssistantPhonetics.code("az"), AssistantPhonetics.code("as"))
        assertTrue(AssistantEngine.rank("as", index).isEmpty())
    }
}