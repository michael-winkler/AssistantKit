package com.nmd.assistantkit.ui.items

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantBrandLightColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import kotlin.math.abs

/** Diameter of one dot. */
private val DotSize = 9.dp

/** Gap between the dots. */
private val DotSpacing = 5.dp

/** How long one full pass takes. */
private const val CYCLE_MILLIS = 1_100

/** How small a dot becomes in the trough of the wave. */
private const val MIN_ALPHA = 0.25f

/** How far the wave travels across the three dots. */
private const val WAVE_SPAN = 3f

/**
 * The assistant's thinking indicator.
 *
 * **Why not the usual spinner.** A circle over the screen says "wait" and takes away the
 * conversation the user is reading. Here a wave runs across three dots, and next to it stands, in
 * words, **what** is happening: "Ich rufe deine Arbeitszeiten ab …". Whoever asked the question
 * sees not only that it takes time but also what it is waiting for - for a booking waiting on the
 * backend that is the difference between waiting and doubting.
 *
 * **The wave.** The three dots share one pass; each is offset by a third. A brand-green gradient
 * travels through them - the same colour as in the tile grid of the start screen, so the assistant
 * belongs to the app instead of looking like a foreign body.
 *
 * **For accessibility** the indicator is a live region: the screen reader announces the activity
 * as soon as it changes, instead of passing over a silent animation.
 */
@Composable
fun AssistantThinkingIndicator(
    text: String?,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = INFINITE_LABEL)
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = WAVE_SPAN,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = CYCLE_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = PHASE_LABEL
    )

    val description = text ?: stringResource(R.string.assistant_thinking)

    Row(
        modifier = modifier
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = description
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Read here and not in the draw step: the accent comes from the theme, and a theme is only
        // readable while composing - the draw step runs outside it, sixty times a second.
        val accent = assistantBrandColor
        val accentLight = assistantBrandLightColor

        repeat(DOT_COUNT) { position ->
            Spacer(
                modifier = Modifier
                    .size(DotSize)
                    .clip(MaterialTheme.shapes.extraLarge)
                    // The gradient is built in the draw step and not in the body: a `Brush` in a
                    // composable body would be rebuilt on every frame, and this one is drawn sixty
                    // times a second.
                    .drawBehind {
                        // The distance to the wave sets the opacity: the dot it stands over glows
                        // fully, the others fade. The phase is read here and not in the body, so a
                        // frame of the wave only redraws the dots instead of recomposing the row.
                        val distance =
                            abs(phase - position).coerceAtMost(WAVE_SPAN - abs(phase - position))
                        val alpha = (1f - distance).coerceIn(MIN_ALPHA, 1f)

                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(accent, accentLight),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height)
                            ),
                            size = Size(size.width, size.height),
                            alpha = alpha
                        )
                    }
            )

            if (position < DOT_COUNT - 1) Spacer(modifier = Modifier.width(DotSpacing))
        }

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = description,
            color = assistantTextSecondaryColor,
            fontSize = 14.sp
        )
    }
}

private const val DOT_COUNT = 3
private const val INFINITE_LABEL = "assistant-thinking"
private const val PHASE_LABEL = "assistant-thinking-phase"

@AssistantItemPreviews
@Composable
private fun AssistantThinkingIndicatorPreview() {
    AssistantTheme {
        Row(horizontalArrangement = Arrangement.Center) {
            AssistantThinkingIndicator(text = null)
        }
    }
}