package com.nmd.assistantkit.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Stroke width of the running border. */
val AnimatedBorderWidth = 2.dp

/** How long one full turn of the gradient takes. */
const val ANIMATED_BORDER_CYCLE_MILLIS = 2_400

/**
 * Which colours travel around a border - and what each set is allowed to mean.
 *
 * **The rule.** [Working] is the default and says nothing but "this is busy". [Brand] speaks
 * for the host app and is an *indicator*: it belongs on the few places where the brand itself is
 * the message - a running timer, a live session, something that is on right now. Reaching for
 * the brand green because it looks nice is what makes it stop meaning anything, so a screen that
 * only wants to show a wait takes [Working].
 *
 * **Why lists and not a `Brush`.** A `Brush` built in the draw step would be rebuilt sixty times a
 * second; built from a constant list it is remembered once. Every set repeats its first colour at
 * the end, because a sweep gradient closes on itself and would otherwise show a seam where the
 * last colour meets the first.
 */
object AnimatedBorderPalette {

    /**
     * The general "something is running" set - the assistant thinking, a long upload, a search
     * that takes its time.
     *
     * Five colours rather than two: a sweep of two neighbouring tones looks like a still image
     * while it turns, because there is no highlight to follow with the eye. None of them is a
     * brand colour, so the running border stays decoration and never reads as a state of the app.
     */
    val Working = listOf(
        AssistantAuroraBlue,
        AssistantAuroraViolet,
        AssistantAuroraMagenta,
        AssistantAuroraAmber,
        AssistantAuroraCyan,
        AssistantAuroraBlue
    )

    /**
     * The brand set - only where the brand colour *is* the statement.
     *
     * The light tone in the middle is the highlight that makes the rotation visible; two dark
     * greens alone would turn without looking as if they moved.
     *
     * **A `@Composable get()`, unlike the aurora above.** Its two end stops are the brand, and the
     * brand has two tones (see `assistantBrandColor`). Written as a plain list they stayed the dark
     * green in the dark theme, where they sit at about 2.8:1 - so the ring read as one light arc
     * with a gap in it rather than as something turning.
     */
    val Brand: List<Color>
        @Composable
        get() = listOf(
            assistantBrandColor,
            assistantBrandLightColor,
            assistantBrandPaleColor,
            assistantBrandLightColor,
            assistantBrandColor
        )
}

/**
 * A border whose colours travel around the element while [active] is true.
 *
 * **Why it exists.** Progress shown *in* the control the user is waiting on beats a spinner laid
 * over the screen: nothing is covered, nothing is taken away, and the place where the answer will
 * appear is the place that moves. The technique is the one from "Animate borders in Jetpack
 * Compose" (proandroiddev.com): a sweep gradient is rotated and drawn with [BlendMode.SrcIn], which
 * keeps it only where something has been drawn already. Here that something is the ring itself, so
 * what survives the blend is a crisp outline of exactly [width] and nothing else.
 *
 * **Why the ring is the mask.** The article stacks two surfaces and lets the inner one cover all
 * but a few points of the outer one. That draws the right picture, but the inner surface is a
 * *layout* box: switching the effect on adds its padding, and the control grows. Masking with a
 * stroked outline draws the same picture without a second box - this modifier only ever draws, so
 * the element keeps its size and its position whether the border runs or not.
 *
 * **Why it never appears out of nowhere.** With [idleColor] set, the same ring stays behind at
 * rest, only in a flat colour - exactly what a plain `Modifier.border` would have drawn.
 * [idleWidth] lets the quiet state be the thinner one without touching the geometry, because the
 * stroke width is a drawing property here and not a size. The change between the two states is a
 * fade, not a cut.
 *
 * **Sparingly.** The blend needs an off-screen layer per frame. For a single control that is
 * nothing; for every row of a list it would be too much.
 *
 * @param cornerRadius Rounding of the element the border sits on - the same value its shape uses.
 * @param active Whether the colours travel; `false` leaves the quiet ring.
 * @param colors The travelling colours - one of the sets in [AnimatedBorderPalette]. First and
 * last entry should match, or the ring shows a seam.
 * @param idleColor Colour of the quiet ring; [Color.Transparent] leaves no border at rest.
 * @param width Stroke width while [active].
 * @param idleWidth Stroke width at rest.
 * @param cycleMillis How long one full turn takes.
 */
@Composable
fun Modifier.animatedBorder(
    cornerRadius: Dp,
    active: Boolean,
    colors: List<Color> = AnimatedBorderPalette.Working,
    idleColor: Color = Color.Transparent,
    width: Dp = AnimatedBorderWidth,
    idleWidth: Dp = width,
    cycleMillis: Int = ANIMATED_BORDER_CYCLE_MILLIS
): Modifier {
    val transition = rememberInfiniteTransition(label = TRANSITION_LABEL)
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = ANGLE_LABEL
    )

    // A cut between the two rings would read as a flicker at the end of every answer.
    val strength by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = FADE_MILLIS),
        label = STRENGTH_LABEL
    )

    val sweep = remember(colors) { Brush.sweepGradient(colors) }

    return this.drawWithCache {
        val activeWidth = width.toPx()
        val quietWidth = idleWidth.toPx()
        val corner = cornerRadius.toPx()
        val layerBounds = Rect(Offset.Zero, size)
        // Built once per size rather than per frame - the layer needs a paint, not a new one.
        val layerPaint = Paint()
        // The circle has to cover the element in every rotation, so it starts from the longer side
        // rather than the shorter one.
        val reach = maxOf(size.width, size.height)

        onDrawWithContent {
            drawContent()

            if (idleColor.alpha > 0f && strength < 1f) {
                drawRing(
                    color = idleColor,
                    strokeWidth = quietWidth,
                    corner = corner,
                    alpha = 1f - strength
                )
            }

            if (strength <= 0f) return@onDrawWithContent

            // An own layer: `SrcIn` compares against what is already on the surface, and outside a
            // layer that would be the finished screen instead of the ring.
            drawContext.canvas.saveLayer(layerBounds, layerPaint)
            drawRing(
                color = Color.Black,
                strokeWidth = activeWidth,
                corner = corner,
                alpha = strength
            )
            rotate(angle) {
                drawCircle(brush = sweep, radius = reach, blendMode = BlendMode.SrcIn)
            }
            drawContext.canvas.restore()
        }
    }
}

/**
 * The outline both states share.
 *
 * Inset by half the stroke width, because a stroke straddles the path it follows: drawn on the
 * element's own edge, its outer half would fall outside and be clipped to a hairline.
 */
private fun DrawScope.drawRing(
    color: Color,
    strokeWidth: Float,
    corner: Float,
    alpha: Float
) {
    val inset = strokeWidth / 2f

    drawRoundRect(
        color = color,
        topLeft = Offset(inset, inset),
        size = Size(size.width - strokeWidth, size.height - strokeWidth),
        cornerRadius = CornerRadius((corner - inset).coerceAtLeast(0f)),
        style = Stroke(width = strokeWidth),
        alpha = alpha
    )
}

private const val FULL_TURN = 360f
private const val FADE_MILLIS = 220
private const val TRANSITION_LABEL = "animated-border"
private const val ANGLE_LABEL = "animated-border-angle"
private const val STRENGTH_LABEL = "animated-border-strength"

@AssistantItemPreviews
@Composable
private fun AnimatedBorderPreview() {
    AssistantTheme {
        Column(
            modifier = Modifier
                .background(assistantBackgroundColor)
                .padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(200.dp, 56.dp)
                    .animatedBorder(
                        cornerRadius = 28.dp,
                        active = true,
                        idleColor = assistantBorderColor
                    )
                    .background(assistantBackgroundColor, RoundedCornerShape(28.dp))
            )

            Box(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .size(200.dp, 56.dp)
                    .animatedBorder(
                        cornerRadius = 28.dp,
                        active = false,
                        idleColor = assistantBorderColor,
                        idleWidth = 1.dp
                    )
                    .background(assistantBackgroundColor, RoundedCornerShape(28.dp))
            )

            Box(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .size(64.dp)
                    .animatedBorder(
                        cornerRadius = 32.dp,
                        active = true,
                        colors = AnimatedBorderPalette.Brand
                    )
                    .background(assistantBackgroundColor, CircleShape)
            )
        }
    }
}