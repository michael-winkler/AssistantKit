package com.nmd.assistantkit.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape

/**
 * The round of an icon button - and what becomes of it under the finger.
 *
 * Material Expressive lets a button **change its shape** while it is pressed: the circle pulls
 * itself into a softened square and springs back on release. It is the one piece of movement in
 * this design that the finger causes directly, and it says more plainly than a ripple that the tap
 * has arrived - on a disc whose colour barely changes under the touch it is in fact the only clear
 * answer.
 *
 * **Why it stands here and not at each button.** It was written out at the way back and nowhere
 * else, so the three dots and the new conversation beside it stayed stiff while the chevron on
 * their left gave way - three buttons in one bar, answering in two different ways. The host app
 * went through exactly this and put the answer in one place (`appIconButtonShapes`); the module
 * cannot reach into the app, so it keeps its own copy of those four lines.
 *
 * **It has to be asked for.** `FilledTonalIconButton` and the others come in two overloads: one
 * takes a `shape` and stands still, the other takes `shapes` and moves. Leaving the parameter out
 * does not pick a default with the morph in it - it picks the overload that has none. A button
 * without this call is therefore not a button with Material's pressed shape, it is a button with
 * no pressed shape at all.
 *
 * @param shape The round at rest - a circle, unless a button carries a shape of its own.
 */
@Composable
internal fun assistantIconButtonShapes(shape: Shape = CircleShape): IconButtonShapes =
    IconButtonDefaults.shapes(
        shape = shape,
        // The small one: every icon button of the module is a disc of about 40 dp, and the pressed
        // shapes of the larger sizes would deform it far too strongly.
        pressedShape = IconButtonDefaults.smallPressedShape
    )