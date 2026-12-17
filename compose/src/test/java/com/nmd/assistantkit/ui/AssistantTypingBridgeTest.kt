package com.nmd.assistantkit.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Keys that come faster than the caller answers are all kept.
 *
 * **Why.** The field reports every key to its caller, and the caller's value comes back with a
 * later composition. The input took every value of the caller that differed from its text as a
 * change from outside - also the late answer to a key typed before - and "Hello there", typed
 * with `adb shell input text`, came out as "Hlo thre". The test types key by key and lets the
 * caller answer each key only after the next one, the way a screen state reaches the field.
 */
class AssistantTypingBridgeTest {

    private val words = "Hello there"

    /**
     * Types [words] into [state] and hands the caller's late answers to [follow]: each key is
     * answered only once the key after it has been typed.
     */
    private fun typeWithLateAnswers(
        state: TextFieldState,
        echo: CallerEcho,
        follow: (String) -> Unit
    ) {
        val answers = ArrayDeque<String>()
        words.forEach { key ->
            state.setTextAndPlaceCursorAtEnd(state.text.toString() + key)
            val typed = state.text.toString()
            echo.reported(typed)
            answers.addLast(typed)
            if (answers.size > 1) follow(answers.removeFirst())
        }
        while (answers.isNotEmpty()) follow(answers.removeFirst())
    }

    @Test
    fun lateAnswersDoNotWriteOverNewerKeys() {
        val state = TextFieldState("")
        val echo = CallerEcho()

        typeWithLateAnswers(state, echo) { state.followCaller(it, echo) }

        assertEquals(words, state.text.toString())
    }

    @Test
    fun theOldBridgeLostKeys() {
        // The control: taking every differing value as a change from outside loses keys.
        val state = TextFieldState("")

        typeWithLateAnswers(state, CallerEcho()) { value ->
            if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
        }

        assertNotEquals(words, state.text.toString())
    }

    @Test
    fun aValueFromOutsideStillComesIn() {
        val state = TextFieldState("")
        val echo = CallerEcho()
        typeWithLateAnswers(state, echo) { state.followCaller(it, echo) }

        // Sent: the input is emptied from outside.
        state.followCaller("", echo)
        assertEquals("", state.text.toString())

        // A suggestion taken over as the question.
        state.followCaller("What can you do?", echo)
        assertEquals("What can you do?", state.text.toString())
    }

    @Test
    fun anAnswerSettlesEveryOlderReport() {
        val echo = CallerEcho()
        echo.reported("H")
        echo.reported("He")
        echo.reported("Hel")

        assertEquals(true, echo.isAnswer("He"))
        // "H" went with it; only "Hel" is still waiting.
        assertEquals(false, echo.isAnswer("H"))
    }
}
