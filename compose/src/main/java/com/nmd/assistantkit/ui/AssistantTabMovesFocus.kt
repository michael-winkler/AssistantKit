package com.nmd.assistantkit.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalFocusManager

/**
 * **Tab moves on, Shift+Tab moves back** - from a text field as from any other control (Play's
 * adaptive app quality, tier 2, `Keyboard_Navigation`). A `BasicTextField` takes the Tab key as text:
 * a single-line search got a tab character typed into it and the focus stayed, so a keyboard could
 * never get past the first field of a page (seen on a phone). Nobody types a tab
 * into a form of this app.
 *
 * A node rather than `onPreviewKeyEvent`, so it reads the focus manager itself and every field needs
 * only the one call.
 */
internal fun Modifier.tabMovesFocus(): Modifier = this then TabMovesFocusElement

private data object TabMovesFocusElement : ModifierNodeElement<TabMovesFocusNode>() {
    override fun create() = TabMovesFocusNode()

    override fun update(node: TabMovesFocusNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "tabMovesFocus"
    }
}

private class TabMovesFocusNode :
    Modifier.Node(),
    KeyInputModifierNode,
    CompositionLocalConsumerModifierNode {

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        if (event.key != Key.Tab) return false
        // Down moves, up is swallowed with it: an up alone would reach the field as text.
        if (event.type == KeyEventType.KeyDown) {
            val direction = if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next
            currentValueOf(LocalFocusManager).moveFocus(direction)
        }
        return true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false
}