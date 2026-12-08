package com.nmd.assistantkit.ui.items

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.AssistantTooltip
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBorderColor
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantIconButtonShapes
import com.nmd.assistantkit.ui.assistantIconTintColor
import com.nmd.assistantkit.ui.assistantOnBrandColor
import com.nmd.assistantkit.ui.assistantSheetBackgroundColor
import com.nmd.assistantkit.ui.assistantSoftBrandColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantVoiceStatus
import kotlin.math.abs
import kotlin.math.sin

/**
 * What stands in place of the input row while the assistant is listening.
 *
 * **Why the row is replaced and not merely marked.** Speaking is a different mode: the keyboard is
 * gone, what is being written is not being typed, and the two questions that matter are "is it
 * hearing me?" and "how do I stop this?". A microphone button that merely turned red answered
 * neither. Here the waveform answers the first and the two buttons answer the second - cancel on
 * the left, take it on the right, which is the order the rest of the app confirms things in.
 *
 * **Why a waveform and not a spinner.** A spinner says "wait"; a waveform says "I can hear
 * something". They look similar and mean opposite things - and the difference matters precisely
 * when the recogniser is picking up nothing at all.
 *
 * **The bars now show the real level.** They used to run on a sine wave, because recognition
 * happened in another app and there was no level to draw. It looked identical whether the
 * microphone was picking up a sentence or silence - the one moment the display had a job to do. It
 * runs on `SpeechRecognizer` in this process now (see `AssistantSpeech`), and the level is the
 * recogniser's own.
 *
 * **It takes the same insets as the input row it replaces.** Without that it slipped under the
 * navigation bar the moment the microphone was tapped, and the two buttons ended up half under the
 * system's own.
 *
 * @param transcript What has been recognised so far; empty until the first word arrives.
 * @param status Whether it is listening, has finished, or heard nothing usable.
 * @param level How loud it is, between `0f` and `1f`.
 * @param onCancel Drops the recording.
 * @param onAccept Takes what is there - the same as if it had been typed.
 * @param onRetry Throws away what was heard and listens again.
 * @param contentMaxWidth The widest the content of the bar gets; the bar itself is always as wide
 *   as the screen.
 */
@Composable
fun AssistantVoiceOverlay(
    transcript: String,
    status: AssistantVoiceStatus,
    level: Float,
    onCancel: () -> Unit,
    onAccept: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    contentMaxWidth: Dp = Dp.Unspecified
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // The same white bar as the input row it replaces - line, white, insets - so that swapping
        // the two changes what is in the bar and not the bar.
        HorizontalDivider(thickness = 1.dp, color = assistantBorderColor)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Background before the insets, so the area reaches the screen edge; the insets
                // themselves as the input row takes them - in landscape the cutout sits on the
                // opposite edge from the bar and is not part of that inset.
                .background(assistantSheetBackgroundColor)
                // The white reaches both edges; what stands on it keeps to the width of the
                // conversation above, insets included, so the field lines up with the bubbles on a
                // tablet.
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = contentMaxWidth)
                .windowInsetsPadding(
                    WindowInsets.systemBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
                // 4 dp less at the sides than the input row: an icon button keeps 4 dp of empty
                // touch target around its 40 dp disc, and with the full 16 dp the discs stood
                // further in than the field and the microphone they replace. The draft bubble takes the 4 dp back itself.
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
        ) {
            if (transcript.isNotBlank()) {
                // What was heard stands where the answer will stand: on the right, in the shape of
                // a message, but only outlined - it is not sent yet, and it must not look as if it
                // were.
                Text(
                    text = transcript,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(assistantSoftBrandColor)
                        .border(
                            width = 1.dp,
                            color = assistantBrandColor.copy(alpha = DRAFT_BORDER_ALPHA),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    color = assistantIconTintColor,
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                )

                Spacer(modifier = Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AssistantTooltip(text = stringResource(R.string.action_cancel)) {
                    FilledIconButton(
                        onClick = onCancel,
                        shapes = assistantIconButtonShapes(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = assistantBorderColor,
                            contentColor = assistantIconTintColor
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            // Click target without text: it has to be labelled.
                            contentDescription = stringResource(R.string.action_cancel)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AssistantWaveform(
                        level = level,
                        isListening = status == AssistantVoiceStatus.LISTENING
                    )

                    Text(
                        text = stringResource(
                            when (status) {
                                AssistantVoiceStatus.LISTENING -> R.string.assistant_voice_listening
                                AssistantVoiceStatus.HEARD -> R.string.assistant_voice_heard
                                AssistantVoiceStatus.FAILED -> R.string.assistant_voice_failed
                                AssistantVoiceStatus.DENIED -> R.string.assistant_voice_denied
                            }
                        ),
                        modifier = Modifier.padding(top = 4.dp),
                        color = assistantTextSecondaryColor,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Say it again. It appears the moment the microphone closes, and for two
                    // different reasons that need the same answer: nothing was understood, or
                    // something was and it is not what was said. Without it the only way to a
                    // second attempt was to cancel the whole thing and find the microphone again -
                    // three taps for a slip of the tongue.
                    if (status != AssistantVoiceStatus.LISTENING) {
                        AssistantTooltip(text = stringResource(R.string.assistant_voice_retry)) {
                            FilledIconButton(
                                onClick = onRetry,
                                shapes = assistantIconButtonShapes(),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = assistantBorderColor,
                                    contentColor = assistantIconTintColor
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    // Click target without text: it has to be labelled.
                                    contentDescription = stringResource(
                                        R.string.assistant_voice_retry
                                    )
                                )
                            }
                        }
                    }

                    // Nothing understood means nothing to send, so the send button stays away
                    // rather than standing there greyed out beside the button that does help.
                    if (status == AssistantVoiceStatus.LISTENING ||
                        status == AssistantVoiceStatus.HEARD
                    ) {
                        AssistantTooltip(text = stringResource(R.string.assistant_action_send)) {
                            FilledIconButton(
                                onClick = onAccept,
                                shapes = assistantIconButtonShapes(),
                                enabled = transcript.isNotBlank(),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = assistantBrandColor,
                                    contentColor = assistantOnBrandColor,
                                    disabledContainerColor = assistantBorderColor,
                                    disabledContentColor = assistantTextSecondaryColor
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = stringResource(
                                        R.string.assistant_action_send
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The bars that say what the microphone is picking up.
 *
 * **Two things at once.** The height comes from the real level, so the row falls flat in silence
 * and stands up when somebody speaks. On top of that runs a slow wave that offsets each bar
 * against its neighbours - without it a row of bars all the same height reads as a progress bar,
 * and a progress bar is a promise about a duration that nobody here can make.
 *
 * The level is smoothed on the way in. Raw values from the recogniser arrive many times a second
 * and jump; drawn unsmoothed the row flickers rather than moves.
 *
 * Drawn in a single `Canvas`: eleven bars are eleven lines, not eleven composables.
 */
@Composable
private fun AssistantWaveform(
    level: Float,
    isListening: Boolean
) {
    val transition = rememberInfiniteTransition(label = WAVE_LABEL)
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = WAVE_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = WAVE_PHASE_LABEL
    )

    val smoothed by animateFloatAsState(
        targetValue = if (isListening) level.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = LEVEL_MILLIS),
        label = WAVE_LEVEL_LABEL
    )

    // Read here, not inside the draw block: a `DrawScope` is no composition, and a theme colour is
    // only readable in one.
    val barColor = assistantBrandColor

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(WAVE_HEIGHT)
    ) {
        val gap = WAVE_GAP.toPx()
        val stroke = WAVE_STROKE.toPx()
        val span = (BAR_COUNT - 1) * gap
        val start = (size.width - span) / 2f
        val middle = size.height / 2f
        val minimum = WAVE_MIN.toPx()
        val room = size.height - minimum

        repeat(BAR_COUNT) { index ->
            // Each bar a little further along the wave than the one before it.
            val offset = index * BAR_PHASE_STEP
            val wave = abs(sin(Math.toRadians((phase + offset).toDouble()))).toFloat()

            // The level sets how tall the row can get; the wave only shapes it.
            val half = (minimum + room * smoothed * wave) / 2f
            val x = start + index * gap

            drawLine(
                color = barColor,
                start = Offset(x, middle - half),
                end = Offset(x, middle + half),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

/** How many bars. Odd, so the row has a middle. */
private const val BAR_COUNT = 11

/** How far each bar stands along the wave, in degrees. */
private const val BAR_PHASE_STEP = 32f

private val WAVE_HEIGHT = 28.dp
private val WAVE_MIN = 4.dp
private val WAVE_GAP = 7.dp
private val WAVE_STROKE = 3.dp


private const val WAVE_MILLIS = 1_400

/** How long the bars take to follow the level. Short enough to feel live, long enough not to flicker. */
private const val LEVEL_MILLIS = 110

private const val FULL_TURN = 360f
private const val DRAFT_BORDER_ALPHA = 0.45f

private const val WAVE_LABEL = "assistant-waveform"
private const val WAVE_PHASE_LABEL = "assistant-waveform-phase"
private const val WAVE_LEVEL_LABEL = "assistant-waveform-level"

@AssistantItemPreviews
@Composable
private fun AssistantVoiceOverlayPreview() {
    AssistantTheme {
        AssistantVoiceOverlay(
            transcript = "Wie viele Aufgaben sind ...",
            status = AssistantVoiceStatus.LISTENING,
            level = 0.7f,
            onCancel = {},
            onAccept = {},
            onRetry = {}
        )
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantVoiceOverlayHeardPreview() {
    AssistantTheme {
        AssistantVoiceOverlay(
            transcript = "Wie viele Aufgaben sind noch offen?",
            status = AssistantVoiceStatus.HEARD,
            level = 0f,
            onCancel = {},
            onAccept = {},
            onRetry = {}
        )
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantVoiceOverlayFailedPreview() {
    AssistantTheme {
        AssistantVoiceOverlay(
            transcript = "",
            status = AssistantVoiceStatus.FAILED,
            level = 0f,
            onCancel = {},
            onAccept = {},
            onRetry = {}
        )
    }
}