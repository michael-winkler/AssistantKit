package com.nmd.assistantkit.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The input keeps its focus while the keyboard only blinks.
 *
 * **Why.** Turning the device tears the input connection down and builds it up again, and for a
 * frame or two the system reports no keyboard. The focus was cleared on that report at once, so
 * the keyboard closed with every turn. Cancelling the job is what the effect does when the keyboard
 * comes back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ClearFocusOnKeyboardHideTest {

    @Test
    fun aKeyboardThatComesBackLeavesTheFocus() = runTest {
        var cleared = 0
        val wait = launch {
            clearFocusOnceKeyboardStaysGone(imeVisible = false, keyboardWasSeen = true) { cleared++ }
        }

        advanceTimeBy(IME_SETTLE_MILLIS / 2)
        wait.cancel()
        advanceTimeBy(IME_SETTLE_MILLIS)

        assertEquals("the focus must stay while the keyboard only blinked", 0, cleared)
    }

    @Test
    fun aKeyboardThatStaysGoneTakesTheFocus() = runTest {
        var cleared = 0
        launch {
            clearFocusOnceKeyboardStaysGone(imeVisible = false, keyboardWasSeen = true) { cleared++ }
        }

        advanceTimeBy(IME_SETTLE_MILLIS + 1)
        runCurrent()

        assertEquals("a keyboard closed for good must take the focus with it", 1, cleared)
    }

    @Test
    fun noKeyboardYetClearsNothing() = runTest {
        var cleared = 0
        launch {
            clearFocusOnceKeyboardStaysGone(imeVisible = false, keyboardWasSeen = false) { cleared++ }
        }

        advanceTimeBy(IME_SETTLE_MILLIS * 2)

        assertEquals("a keyboard never seen cannot have gone", 0, cleared)
    }

    @Test
    fun aVisibleKeyboardClearsNothing() = runTest {
        var cleared = 0
        launch {
            clearFocusOnceKeyboardStaysGone(imeVisible = true, keyboardWasSeen = true) { cleared++ }
        }

        advanceTimeBy(IME_SETTLE_MILLIS * 2)

        assertEquals("the focus stays while the keyboard is up", 0, cleared)
    }
}
