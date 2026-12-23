package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantDictation.Next
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A dictation goes on across pauses and ends when the person says so. */
class AssistantDictationTest {

    private val dictation = AssistantDictation().apply { begin() }

    @Test
    fun `a pause ends the utterance and not the dictation`() {
        dictation.hears("erinnere mich")
        assertEquals(Next.LISTEN, dictation.ends("Erinnere mich morgen um acht"))
        dictation.hears("an den")
        assertEquals("Erinnere mich morgen um acht an den", dictation.text)
        dictation.close()
        assertEquals(Next.DONE, dictation.ends("an den Zahnarzt"))
        assertEquals("Erinnere mich morgen um acht an den Zahnarzt", dictation.text)
    }

    /** The recogniser does not always commit to the words it showed; what was shown is not lost. */
    @Test
    fun `an ending without words keeps what was heard on the way`() {
        dictation.hears("Milch kaufen")
        assertEquals(Next.LISTEN, dictation.ends())
        assertEquals("Milch kaufen", dictation.text)
    }

    @Test
    fun `the microphone does not stay open for nobody`() {
        dictation.ends("Milch kaufen")
        assertEquals(Next.LISTEN, dictation.ends())
        assertEquals(Next.DONE, dictation.ends())
        assertEquals("Milch kaufen", dictation.text)
    }

    @Test
    fun `speaking again starts the silence anew`() {
        dictation.ends("Milch")
        dictation.ends()
        dictation.ends("und Eier")
        assertEquals(Next.LISTEN, dictation.ends())
        assertEquals("Milch und Eier", dictation.text)
    }

    @Test
    fun `nothing said at all is a failure and no empty text`() {
        assertEquals(Next.FAILED, dictation.ends())
        dictation.begin()
        dictation.close()
        assertEquals(Next.FAILED, dictation.ends())
    }

    @Test
    fun `trouble in the middle is tried again but not for ever`() {
        dictation.hears("Milch kaufen")
        assertEquals(Next.LISTEN, dictation.breaks())
        assertEquals(Next.LISTEN, dictation.breaks())
        assertEquals(Next.DONE, dictation.breaks())
        assertEquals("Milch kaufen", dictation.text)
    }

    @Test
    fun `a new dictation knows nothing of the last one`() {
        dictation.hears("Milch kaufen")
        dictation.close()
        assertTrue(dictation.isClosing)
        dictation.begin()
        assertFalse(dictation.isClosing)
        assertEquals("", dictation.text)
    }

    @Test
    fun `a dictation joins on to what was typed`() {
        assertEquals("Notiz: Milch kaufen", AssistantDictation.join("Notiz: ", " Milch kaufen "))
        assertEquals("Milch kaufen", AssistantDictation.join("", "Milch kaufen"))
        assertEquals("Notiz", AssistantDictation.join("Notiz ", ""))
    }
}
