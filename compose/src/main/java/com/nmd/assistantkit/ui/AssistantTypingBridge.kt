package com.nmd.assistantkit.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

/**
 * The state of a field whose caller holds a `String` - the bridge between the two.
 *
 * The caller's value is the truth; the state follows it, and what is typed travels back out. The
 * caller's answer to a key, though, reaches the field with a later composition than the key itself,
 * and keys can come faster than that: a held-down key, a barcode scanner in keyboard mode,
 * `adb shell input text`. The bridge took every value that differed from its text as a change from
 * outside - also the late answer to a key typed before - and wrote that older state back over the
 * newer keys: "Hello there" came out as "Hlo thre". So an answer to something the field
 * reported is no change (see [followCaller]); everything else - the input emptied after sending,
 * a question taken from a suggestion - still comes in.
 */
@Composable
internal fun rememberCallerTextFieldState(
    value: String,
    onValueChange: (String) -> Unit
): TextFieldState {
    val state = rememberTextFieldState(value)
    val echo = remember { CallerEcho() }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)

    LaunchedEffect(value) {
        state.followCaller(value, echo)
    }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { typed ->
            // Noted before it goes out: the caller may answer within the call itself.
            if (typed != latestValue) echo.reported(typed)
            latestOnValueChange(typed)
        }
    }

    return state
}

/**
 * Takes over the caller's [value] - unless it is only the late answer to the field's own typing.
 *
 * @param echo What the field reported and the caller has not answered yet.
 */
internal fun TextFieldState.followCaller(value: String, echo: CallerEcho) {
    if (echo.isAnswer(value)) return
    if (text.toString() != value) setTextAndPlaceCursorAtEnd(value)
}

/**
 * What a field has reported to its caller and the caller has not answered yet, oldest first - see
 * [followCaller]. Kept with `remember` beside the field's state: it lives as long as the field.
 */
internal class CallerEcho {

    private val pending = ArrayDeque<String>()

    /** The field has reported [text]; the caller's answer to it is still to come. */
    fun reported(text: String) {
        pending.addLast(text)
    }

    /**
     * Whether [value] is the caller's answer to something reported. It answers that report and
     * every older one; a value that answers nothing is a change from outside, and what was still
     * waiting will not be answered any more.
     */
    fun isAnswer(value: String): Boolean {
        val index = pending.indexOf(value)
        if (index < 0) {
            pending.clear()
            return false
        }
        repeat(index + 1) { pending.removeFirst() }
        return true
    }
}
