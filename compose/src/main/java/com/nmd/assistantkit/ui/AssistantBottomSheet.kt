package com.nmd.assistantkit.ui

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheet
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Scrim
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

/**
 * The bottom sheet of the assistant. Every sheet the module opens goes through this one, never
 * through `ModalBottomSheet` directly.
 *
 * **Why an own version.** Material3's sheet has a layout fault with sheets that reach the full
 * window height: `ModalBottomSheet` continuously offsets the upper window edge against the current
 * drag offset and passes it on to `consumeWindowInsets`. Once the content reaches the upper edge the
 * measured height therefore changes **during the gesture** - and the drag anchors are computed from
 * exactly that height. The sheet then snaps back into the expanded position while it is being
 * dragged down in the area of the status bar.
 *
 * That is not a theoretical case here. The assistant's sheets are its long answers: a month of
 * bookings, twenty stored conversations, the full list of what it can do. All three reach the top of
 * the window on a phone, and all three are meant to be dragged shut again.
 *
 * This version leaves the measured height untouched during the gesture:
 *
 * - Short sheets keep their natural content height.
 * - Large sheets may still reach behind the status bar and the display cutout.
 * - The upper safety distance is set only once the sheet really reaches that area, and stays stable
 *   afterwards while dragging. Three values decide it, and whichever arrives last sets it - see
 *   [SheetTopInsetLatch].
 * - The visual compensation runs over `Modifier.graphicsLayer` - that does not measure anew and
 *   therefore does not touch the anchor points.
 * - The lower edge is left to Material3, plus the air above the navigation bar that every sheet of
 *   the app keeps - see `AssistantSheetBottomPadding`.
 * - The system bars are set for this window, because a dialog does not inherit them from the
 *   activity - see the `SideEffect` inside.
 *
 * **Check when raising Compose Material3:** if `ModalBottomSheet` no longer changes its measured
 * height, this version can be dropped.
 *
 * Material3 source:
 * https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ModalBottomSheet.kt
 *
 * The accompanying AndroidX bug report:
 * https://issuetracker.google.com/issues/285847707
 *
 * @param onDismissRequest Is called **after** the sheet is closed.
 * @param sheetState Controls visibility and drag state.
 * @param modifier Modifier of the sheet container.
 * @param containerColor Background colour of the sheet.
 * @param dragHandle The handle at the upper edge; `null` hides it.
 * @param content Content of the sheet.
 */
@Composable
fun AssistantBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    containerColor: Color = assistantSheetGroundColor,
    dragHandle: @Composable (() -> Unit)? = { AssistantSheetDragHandle() },
    content: @Composable ColumnScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // The watch at the end reports to the *current* caller, not to the one of the first
    // composition - the same as in a well-behaved sheet of the host.
    val latestOnDismissRequest by rememberUpdatedState(onDismissRequest)

    val safeTopPx = WindowInsets.safeDrawing.getTop(density)
    val safeTopDp = with(density) { safeTopPx.toDp() }

    // **The lower edge of the sheet, as it is when no keyboard stands there.**
    //
    // Material pads the content of the sheet with `contentWindowInsets` below, and that is
    // `safeDrawing`, which *contains* the keyboard. What the sheet needs above (see
    // [SheetTopInsetLatch]) is worked out from what it needs below, and a keyboard that is on its
    // way out must not answer that question - `exclude` takes it off and never falls below zero.
    val safeBottomPx = WindowInsets.safeDrawing.exclude(WindowInsets.ime).getBottom(density)
    val keyboardPx = WindowInsets.ime.getBottom(density)

    // What the sheet measures at this moment. [pullUp] reads it once a frame: a sheet that is still
    // changing size is not stuck.
    var sheetHeightPx by remember { mutableIntStateOf(0) }

    // The measurements that decide the upper safety distance - see [SheetTopInsetLatch] for why
    // none of them may be left out, and why the distance is never taken back.
    val topInset = remember { SheetTopInsetLatch() }
    val applyTopInset = topInset.isApplied

    SideEffect {
        topInset.onInsets(topPx = safeTopPx, bottomPx = safeBottomPx, keyboardPx = keyboardPx)
    }

    // **Has anybody asked for this sheet to go?** Every real close says so first - the scrim and the
    // back press through [dismiss], the swipe through Material's callback. A `Hidden` without it is
    // not a close; see the watch at the end of this function.
    var closing by remember { mutableStateOf(false) }

    fun dismiss() {
        closing = true

        scope.launch {
            sheetState.hide()
        }.invokeOnCompletion {
            // **Reported in any case**, as in the app's sheets. Checking `isVisible` here left an
            // interrupted close unreported, and the caller kept the sheet on "open". The callers
            // set their state to "closed", and doing that twice is doing it once.
            onDismissRequest()
        }
    }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (sheetState.targetValue != SheetValue.Hidden) 1f else 0f,
        label = SCRIM_LABEL
    )

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // The dialog is deliberately set to `dismissOnBackPress = false`: that would tear the
        // sheet away without the closing animation, and the caller would never learn about it.
        // This way the back press takes exactly the route the scrim tap takes.
        BackHandler(onBack = ::dismiss)

        // **The sheet has a window of its own, and that window decides for itself how the system
        // bars are drawn.**
        //
        // This is the one thing a sheet in a dialog cannot inherit. The host app writes the
        // appearance of the status and navigation bars to the window of its *activity*; a dialog
        // opens a second window, and that one starts on the platform default - light glyphs. Over
        // a light sheet they cannot be read, and the navigation bar under the assistant's sheets
        // therefore looked different from the navigation bar under every other sheet of the app,
        // which sets exactly this. The sheet lies over the page of the app, so it wants what that
        // page wants.
        //
        // The soft input mode is the second half of it. `android:windowSoftInputMode` in the
        // manifest settles this for the activity, not for this window. The **state** half says who
        // decides whether the keyboard stands: on the default the window manager does, and it
        // decides afresh on every relayout - a sheet with a search row in it (the history, the list
        // of capabilities) then loses the keyboard whenever the list under the field changes
        // length, and the field asks for it straight back. `SOFT_INPUT_STATE_UNCHANGED` takes that
        // decision away from it. The **adjust** half is left alone: with
        // `decorFitsSystemWindows = false` the window is not resized at all, the keyboard arrives
        // as an inset, and `contentWindowInsets` makes room for it.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val darkTheme = isSystemInDarkTheme()

        SideEffect {
            dialogWindow?.let { window ->
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED)

                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size -> topInset.onWindowHeight(size.height) }
        ) {
            Scrim(
                // The sheet's own heading says what has opened; the scrim is the way to close it,
                // and that is already announced by the sheet's dismiss action.
                contentDescription = null,
                onClick = ::dismiss,
                alpha = { scrimAlpha },
                color = BottomSheetDefaults.ScrimColor
            )

            BottomSheet(
                modifier = modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { size -> sheetHeightPx = size.height },
                state = sheetState,
                onDismissRequest = {
                    closing = true
                    onDismissRequest()
                },
                containerColor = containerColor,
                // The round of the app's sheets, and of the cards inside this one
                // (`AssistantGroupShape`). Material's own is wider, and the assistant was the only
                // place in the app where a sheet came up with a different corner.
                shape = AssistantSheetShape,
                tonalElevation = 0.dp,
                dragHandle = null,
                // **Downwards only, as in the sheets of the app.** In landscape the sheet is at most
                // 640 dp wide and stands in the middle of the window, well clear of the camera
                // cutout and the navigation bar at the sides. Their insets came in anyway, as
                // padding of the content, and narrowed it by 28 dp on the left and 48 dp on the
                // right: 44 dp from the sheet's left edge, 64 dp from its right one.
                contentWindowInsets = {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                }
            ) {
                val sheetContentModifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (applyTopInset) safeTopDp else 0.dp)
                    .graphicsLayer {
                        if (applyTopInset) {
                            val offset = runCatching {
                                sheetState.requireOffset()
                            }.getOrDefault(0f)

                            translationY = -min(
                                offset.coerceAtLeast(0f),
                                safeTopPx.toFloat()
                            )
                        }
                    }
                    // **Behind the padding on purpose.** A modifier further down the chain sits
                    // *inside* the one before it, so what is measured here is the content alone -
                    // without the safety distance that may already have been set from it, and
                    // without the ground Material pads underneath. The content is also measured
                    // before the box around it. See [SheetTopInsetLatch].
                    .onSizeChanged { size ->
                        topInset.onContentHeight(size.height)
                    }

                AssistantSheetContent(
                    modifier = sheetContentModifier,
                    dragHandle = dragHandle,
                    content = content
                )
            }
        }
    }

    // **Pulled up until it really stands, and kept up until somebody asks it to go** - both faults
    // were found in practice. A single `show()` on the
    // first composition can go into the void, because the sheet has no anchors before it has been
    // measured, and what is left is an invisible dialog over the whole page. And content that
    // arrives after the sheet stands - an answer of the assistant, a list that fills in - can bring
    // a measurement without a height, which re-targets the sheet at `Hidden` without a word from
    // Material. Such a `Hidden` is undone; only after [REOPEN_ATTEMPTS] does it count as closed.
    LaunchedEffect(sheetState) {
        if (!sheetState.pullUp { sheetHeightPx }) {
            latestOnDismissRequest()
            return@LaunchedEffect
        }

        var reopens = 0

        while (true) {
            snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Hidden }
            delay(HIDDEN_SETTLE_MILLIS.milliseconds)

            // It only passed through hidden while the anchors were rebuilt.
            if (sheetState.currentValue != SheetValue.Hidden ||
                sheetState.targetValue != SheetValue.Hidden
            ) {
                continue
            }

            if (!closing && reopens < REOPEN_ATTEMPTS) {
                reopens++
                if (sheetState.pullUp { sheetHeightPx }) continue
            }

            latestOnDismissRequest()
            return@LaunchedEffect
        }
    }
}

/**
 * Pulls the sheet up until it really stands - asked once per frame, because a `show()` before the
 * first measurement has nowhere to go.
 *
 * The clock only runs while nothing moves: a sheet that is still changing size is not stuck, so
 * every change of height sets it back to nought.
 *
 * @return `false` for a sheet that has come to rest and has not got up within [SHOW_TIMEOUT_MILLIS].
 */
private suspend fun SheetState.pullUp(heightPx: () -> Int): Boolean {
    var lastHeightPx = -1
    var deadlineNanos = Long.MIN_VALUE

    while (currentValue == SheetValue.Hidden) {
        try { show() } catch (ignored: Exception) { }
        if (currentValue != SheetValue.Hidden) break

        val frameNanos = withFrameNanos { it }
        val height = heightPx()

        if (height != lastHeightPx) {
            lastHeightPx = height
            deadlineNanos = frameNanos + SHOW_TIMEOUT_MILLIS * NANOS_PER_MILLI
        }

        if (frameNanos > deadlineNanos) return false
    }

    return true
}

/**
 * Does the sheet reach into the area behind the status bar - and once it does, it keeps its
 * distance from it until the content clearly stops short of it again.
 *
 * **The distance is latched, not recalculated.** It used to be worked out afresh on every
 * measurement, out of the height *without* the inset - and with a sheet that is about as tall as
 * the window that calculation flips: with the inset it fits, so the inset goes away, without it it
 * does not fit, so the inset comes back. The height then changes with every frame, and the height
 * is what the drag anchors are built from: the run to the open position was cancelled again and
 * again before it arrived, and the sheet stayed hidden inside its dialog - a tap that did nothing
 * at all. The assistant's sheets are its long answers, a month of bookings or twenty stored
 * conversations, so every one of them stands in that danger.
 *
 * **It lets go only with room to spare.** Content can shrink again - an answer folded away, a
 * list filtered down - and a distance kept then stood as a status bar's height of empty sheet
 * under the last row. What flipped was never such a content: measured
 * inside the padding, it does not see the distance. Only a content that scrolls and fills all the
 * room it is given grows when the distance goes, and that one reports exactly the window less the
 * distance and the ground. So the distance goes only once the content stops short of the top by
 * half a status bar more than that - and never while a keyboard stands, because then a scrolling
 * content reports the room beside the keyboard, which says nothing about the height it wants.
 *
 * **The question is asked about the content, not about the sheet.** The sheet is the content plus
 * whatever Material pads underneath it (`contentWindowInsets`) plus, once it is set, the distance
 * itself - and neither of those two belongs in the answer:
 *
 * - The distance would answer its own question. That is the flip above, and measuring the content
 *   from inside the padding (see the caller) takes it out of the reckoning for good.
 * - The padding underneath **contains the keyboard**. A row tapped while the keyboard still stood
 *   gave a sheet that was a keyboard's height taller than the one the same row gives a moment
 *   later, when the keyboard has gone - and that sheet, measured once and latched, kept a distance
 *   it never needed. The same colleague, opened twice, stood at two different heights; that is why
 *   [onInsets] is given the lower edge **without** the keyboard and adds it back here.
 *
 * What is left is the one thing the sheet is judged on: how tall is what stands in it, and does
 * that plus the ground under it reach into the bar at the top.
 *
 * **And the question is asked from every place the answer can change.** Three values go into it,
 * and they do not arrive together:
 *
 * - [onContentHeight] comes from the content being measured.
 * - [onWindowHeight] comes from the box around it being measured - and that one is always *later*:
 *   a parent is through with its measurement only once its children are. At the first layout of a
 *   sheet the height of the window is therefore still nought while the content already reports its
 *   own, and a question asked at that moment can only be answered with no.
 * - [onInsets] comes from the insets of the window, which can arrive after both of them and change
 *   no size at all.
 *
 * `onSizeChanged` speaks only when the size *changes*, so an answer missed at the first measurement
 * is never made up for. That is the sheet that was sometimes full screen and sometimes stopped
 * short of the camera: one that had to wait for its portrait was measured a second time, by then
 * the window height stood, and it got its distance - the same sheet opened again, with the picture
 * already in the cache, stood at its final height straight away, was measured exactly once, and got
 * none. Same person, same phone, two pictures.
 *
 * Which is why this is a class and not three lines in a callback: the order in which the three
 * arrive is the whole fault, and an order can be written down in a test
 * (`SheetTopInsetLatchTest`). On a device it cannot: an instrumented test runs in a window without
 * a status bar of its own, the top inset there is nought, and a distance of nought is never
 * needed. The class is written out a second time here because the module carries no dependency
 * on the app - that is the price of being droppable into another one.
 *
 * **What it cannot do.** While a keyboard stands in a sheet, a content that scrolls reports the
 * room it was given and not the room it wants - the keyboard is subtracted from that room before
 * anybody here sees it. A long sheet opened with the keyboard up therefore takes its distance only
 * when the keyboard goes, one measurement later. The picture at rest is the same in both cases,
 * which is the one that has to be.
 */
internal class SheetTopInsetLatch {

    /**
     * Whether the sheet keeps the upper safety distance.
     *
     * Read during composition, written from the layout - so it is snapshot state, and a change of
     * it draws the sheet anew.
     */
    var isApplied by mutableStateOf(false)
        private set

    private var contentHeightPx by mutableIntStateOf(0)
    private var windowHeightPx by mutableIntStateOf(0)
    private var safeTopPx = 0
    private var safeBottomPx = 0
    private var keyboardPx = 0

    /** The content of the sheet has been measured - without the distance, see the caller. */
    fun onContentHeight(px: Int) {
        contentHeightPx = px
        latch()
    }

    /**
     * The window the sheet stands in has been measured.
     *
     * **A window of a different height is a different window.** The phone was turned, the screen
     * was split, the sheet stands on a page it has never been measured against - and what it
     * reaches into there has to be asked anew, or a sheet that filled the portrait screen keeps a
     * strip of air above it in landscape that nothing stands in.
     *
     * Letting go of the distance here is safe where a recalculation on every measurement was not: a
     * window does not change height while somebody is dragging the sheet, so the anchor points stay
     * where they are for as long as the gesture lasts. And what is asked straight afterwards is the
     * content height of this same layout - the content is measured before the box around it - so
     * the new answer is given on new numbers.
     */
    fun onWindowHeight(px: Int) {
        if (windowHeightPx != 0 && px != windowHeightPx) {
            isApplied = false
        }

        windowHeightPx = px
        latch()
    }

    /**
     * The insets of the window have arrived, or changed - they change no size, so nobody else says
     * so.
     *
     * @param topPx What the sheet has to stay clear of at the top: status bar and display cutout.
     * @param bottomPx What Material pads under the content - **without the keyboard**. See the
     * class: with the keyboard in it, the same sheet is judged differently depending on whether a
     * search field happened to be open a moment earlier.
     * @param keyboardPx How far the keyboard reaches up, nought without one. Only asked when the
     * distance would go: see the class.
     */
    fun onInsets(topPx: Int, bottomPx: Int, keyboardPx: Int = 0) {
        safeTopPx = topPx
        safeBottomPx = bottomPx
        this.keyboardPx = keyboardPx
        latch()
    }

    private fun latch() {
        if (windowHeightPx <= 0 || contentHeightPx <= 0) return

        val bottomPx = contentHeightPx + safeBottomPx
        if (!isApplied) {
            isApplied = bottomPx > windowHeightPx - safeTopPx
        } else if (keyboardPx == 0 && bottomPx <= windowHeightPx - safeTopPx - safeTopPx / 2) {
            isApplied = false
        }
    }
}

/**
 * Static version for previews.
 *
 * A real sheet lives in a `Dialog` - the preview does not draw that. So it shows the same content in
 * a `Surface` with the same colour and the same handle.
 */
@Composable
fun AssistantBottomSheetPreview(
    modifier: Modifier = Modifier,
    containerColor: Color = assistantSheetGroundColor,
    dragHandle: @Composable (() -> Unit)? = { AssistantSheetDragHandle() },
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = containerColor,
        modifier = modifier.fillMaxWidth()
    ) {
        AssistantSheetContent(dragHandle = dragHandle, content = content)
    }
}

/** The grip at the upper edge - it says the sheet can be dragged before anybody tries. */
@Composable
private fun AssistantSheetDragHandle() {
    BottomSheetDefaults.DragHandle(color = assistantIconTintColor)
}

/** The round of a sheet - the round of the cards in it, on the two corners that are visible. */
private val AssistantSheetShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

/**
 * The air a sheet keeps between its last row and the navigation bar.
 *
 * **It belongs here, and nowhere else.** The sheet takes the bottom inset of the system
 * (`contentWindowInsets`), and that inset ends exactly where the navigation bar begins - it brings
 * no air of its own. The assistant's sheets had none: a list of bookings ran straight into the
 * navigation bar, while every sheet of the app around it keeps this distance. Set once here, no
 * sheet of the module has to think about it again.
 *
 * The air under the last row of a sheet. The module carries no dependency on the host, so it is
 * written out here.
 */
private val AssistantSheetBottomPadding = 16.dp

/**
 * Handle above, content underneath.
 *
 * **The handle stays out of the air at the foot.** It is not part of the content: whoever reaches
 * for it wants to move the sheet. The distance to the navigation bar sits under the content alone.
 *
 * The content is not wrapped in a scroller here, unlike in the app's sheet: every sheet of the
 * module brings its own `LazyColumn`, and a second scrolling container around one of those would
 * take the gesture away from it.
 */
@Composable
private fun AssistantSheetContent(
    modifier: Modifier = Modifier,
    dragHandle: @Composable (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier) {
        if (dragHandle != null) {
            Box(modifier = Modifier.align(Alignment.CenterHorizontally)) {
                dragHandle()
            }
        }

        Column(modifier = Modifier.padding(bottom = AssistantSheetBottomPadding)) {
            content()
        }
    }
}

private const val SCRIM_LABEL = "assistant-sheet-scrim"

/** For the deadline of [pullUp], which is counted in the nanoseconds a frame is stamped with. */
private const val NANOS_PER_MILLI = 1_000_000L

/** How long hidden has to hold before the watch looks at it at all. */
private const val HIDDEN_SETTLE_MILLIS = 150L

/** How often a sheet that went to hidden without being asked to is pulled back up. */
private const val REOPEN_ATTEMPTS = 3

/** How long the sheet is given to come up - generously over the opening animation. */
private const val SHOW_TIMEOUT_MILLIS = 1_000L