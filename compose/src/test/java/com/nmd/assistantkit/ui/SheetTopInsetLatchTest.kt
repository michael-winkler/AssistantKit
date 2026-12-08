package com.nmd.assistantkit.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The upper safety distance of a sheet, and the order in which it is decided.
 *
 * **What this test is for.** The detail sheet of a colleague stood once over the full height and
 * once just under the camera cutout - the same person, the same phone, reported twice with two
 * pictures each time. Two different faults gave the same picture:
 *
 * 1. The distance was decided in the measurement of the sheet alone, and at the first layout of a
 *    sheet the window height is not known there yet: a parent is through with its measurement only
 *    once its children are. `onSizeChanged` speaks only when the size *changes*, so that first no
 *    was never taken back - a sheet whose portrait came over the wire was measured a second time
 *    and got its distance, the same sheet with the picture already in the cache got none.
 * 2. The height it was decided on had the keyboard in it. Material pads the content of a sheet with
 *    `safeDrawing` at the bottom, and that contains the IME; a row tapped while the keyboard still
 *    stood therefore gave a sheet a keyboard's height taller than the same row gives a moment
 *    later. Measured once, latched, and the sheet kept a distance it never needed.
 *
 * Both are orders of callbacks and nothing else, which is why they are written down here and not on
 * a device: an instrumented test runs in a window without a status bar of its own, the top inset
 * there is nought, and a distance of nought is never needed.
 *
 * The numbers are those of a phone: a window of 2,200 px, a status bar plus cutout of 130 px, a
 * navigation bar of 120 px and a keyboard of 900 px.
 */
class SheetTopInsetLatchTest {

    /**
     * The order of a first layout: the content reports, then the window.
     *
     * This is the case that was broken. The content is as tall as the window allows - it reaches
     * behind the status bar - and at the moment it says so, nobody knows yet how tall the window
     * is.
     */
    @Test
    fun `content measured before the window around it still gets its distance`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        assertFalse(latch.isApplied)

        latch.onWindowHeight(WINDOW)

        assertTrue(latch.isApplied)
    }

    /**
     * And it gets it after exactly one measurement.
     *
     * The picture is in the cache, the sheet stands at its final height straight away and is never
     * measured again. Before the fix this sheet was the one that stood behind the status bar.
     */
    @Test
    fun `one measurement is enough`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        latch.onWindowHeight(WINDOW)

        assertTrue(latch.isApplied)
    }

    /**
     * Insets that arrive last decide too.
     *
     * They change no size, so no measurement follows them: whoever waits for one waits for ever.
     */
    @Test
    fun `insets arriving after both measurements decide it`() {
        val latch = SheetTopInsetLatch()

        latch.onContentHeight(WINDOW - SAFE_TOP)
        latch.onWindowHeight(WINDOW)
        assertFalse(latch.isApplied)

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)

        assertTrue(latch.isApplied)
    }

    /** A sheet that stays clear of the status bar keeps its natural height. */
    @Test
    fun `a short sheet keeps no distance`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW / 2)
        latch.onWindowHeight(WINDOW)

        assertFalse(latch.isApplied)
    }

    /**
     * The threshold sits where the content, the ground under it and the bar at the top fill the
     * window exactly - and a sheet that ends there is still clear of it.
     */
    @Test
    fun `a sheet that ends exactly at the inset keeps no distance`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW - SAFE_TOP - NAVIGATION_BAR)
        latch.onWindowHeight(WINDOW)

        assertFalse(latch.isApplied)
    }

    /**
     * **The same row gives the same sheet, keyboard or no keyboard.**
     *
     * This is the second fault. The search field of the employee list stood open, the row was
     * tapped, and the sheet came up a keyboard's height taller than it needed to be: the content
     * gets the room that is left over next to the keyboard, and the padding under the sheet *is*
     * that keyboard. The sheet was full height, took its distance, the keyboard went - and the
     * distance stayed. What is measured now is the content, and what is added to it is the ground
     * **without** the keyboard, so both ways round give the same answer.
     */
    @Test
    fun `a keyboard that was standing does not make the sheet taller`() {
        val withKeyboard = SheetTopInsetLatch()

        // The keyboard takes its share of the window before the content is measured at all: what is
        // left over is what the content reports.
        withKeyboard.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        withKeyboard.onContentHeight(WINDOW - KEYBOARD - NAVIGATION_BAR)
        withKeyboard.onWindowHeight(WINDOW)
        assertFalse(withKeyboard.isApplied)

        // And the same sheet once the keyboard has gone: the content now stands at its own height,
        // which for this sheet is still under the threshold.
        withKeyboard.onContentHeight(SHORT_SHEET)

        val withoutKeyboard = SheetTopInsetLatch()
        withoutKeyboard.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        withoutKeyboard.onContentHeight(SHORT_SHEET)
        withoutKeyboard.onWindowHeight(WINDOW)

        assertFalse(withoutKeyboard.isApplied)
        assertFalse(withKeyboard.isApplied)
    }

    /**
     * A long sheet opened over a standing keyboard takes its distance when the keyboard goes.
     *
     * While the keyboard stands, a content that scrolls reports the room it was given and not the
     * room it wants - nobody here can tell a long sheet from a short one then. One measurement
     * later it can, and that is the measurement the picture at rest comes from.
     */
    @Test
    fun `a long sheet takes its distance once the keyboard has gone`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW - KEYBOARD - NAVIGATION_BAR)
        latch.onWindowHeight(WINDOW)
        assertFalse(latch.isApplied)

        latch.onContentHeight(WINDOW - NAVIGATION_BAR)

        assertTrue(latch.isApplied)
    }

    /**
     * **A content that fills its room keeps the distance.**
     *
     * This is the whole point of the latch: a list that scrolls takes all the room it is given, so
     * with the distance it reports the window less the distance and the ground. Let go there, it
     * would grow by the distance and take it back - a height that changed with every frame rebuilt
     * the drag anchors and cancelled the run to the open position, over and over. The sheet then
     * never came up at all.
     */
    @Test
    fun `a content that fills the room left by the distance keeps it`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        latch.onWindowHeight(WINDOW)

        latch.onContentHeight(WINDOW - SAFE_TOP - NAVIGATION_BAR)

        assertTrue(latch.isApplied)
    }

    /**
     * **A content that clearly shrinks lets it go.**
     *
     * An answer of the help folded away: the distance stayed and stood as a status bar's height
     * of empty sheet under the last row.
     */
    @Test
    fun `a content that clearly shrinks lets the distance go`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        latch.onWindowHeight(WINDOW)

        latch.onContentHeight(SHORT_SHEET)

        assertFalse(latch.isApplied)
    }

    /**
     * **Not while a keyboard stands.** A list that scrolls then reports the room beside the
     * keyboard - short, though it wants the whole window. Let go there, the sheet would slide under
     * the status bar while somebody types.
     */
    @Test
    fun `a standing keyboard never lets the distance go`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        latch.onWindowHeight(WINDOW)

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR, keyboardPx = KEYBOARD)
        latch.onContentHeight(WINDOW - SAFE_TOP - KEYBOARD)

        assertTrue(latch.isApplied)
    }

    /** Nor does the dragging: the sheet is moved, not measured anew. */
    @Test
    fun `the same measurement twice changes nothing`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        latch.onWindowHeight(WINDOW)
        latch.onWindowHeight(WINDOW)

        assertTrue(latch.isApplied)
    }

    /**
     * A window of a different height is a different window.
     *
     * The phone is turned, and a sheet that filled the portrait screen is a short one in landscape
     * - it must not keep a strip of air above it that nothing stands in.
     */
    @Test
    fun `a new window height asks anew`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        latch.onWindowHeight(WINDOW)
        assertTrue(latch.isApplied)

        // Landscape: the window is wider and lower, the content reaches nowhere near the top - and
        // the content is measured before the box, as always.
        latch.onInsets(topPx = 0, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(LANDSCAPE_WINDOW / 3)
        latch.onWindowHeight(LANDSCAPE_WINDOW)

        assertFalse(latch.isApplied)
    }

    /** And in the other direction: turning back into a window the sheet does fill sets it again. */
    @Test
    fun `a new window height can set the distance as well as take it`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = 0, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(LANDSCAPE_WINDOW / 3)
        latch.onWindowHeight(LANDSCAPE_WINDOW)
        assertFalse(latch.isApplied)

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        latch.onContentHeight(WINDOW)
        latch.onWindowHeight(WINDOW)

        assertTrue(latch.isApplied)
    }

    /** Nothing is decided before something has been measured. */
    @Test
    fun `nothing is decided on measurements that are not there yet`() {
        val latch = SheetTopInsetLatch()

        latch.onInsets(topPx = SAFE_TOP, bottomPx = NAVIGATION_BAR)
        assertFalse(latch.isApplied)

        latch.onContentHeight(0)
        latch.onWindowHeight(0)

        assertFalse(latch.isApplied)
    }

    private companion object {
        /** A phone in portrait. */
        const val WINDOW = 2_200

        /** The same phone turned. */
        const val LANDSCAPE_WINDOW = 1_080

        /** Status bar and camera cutout together. */
        const val SAFE_TOP = 130

        /** What the sheet keeps free at the bottom when no keyboard stands there. */
        const val NAVIGATION_BAR = 120

        /** A keyboard, which must decide nothing here. */
        const val KEYBOARD = 900

        /** The detail sheet of a colleague: long, but not long enough to reach the top. */
        const val SHORT_SHEET = 1_600
    }
}