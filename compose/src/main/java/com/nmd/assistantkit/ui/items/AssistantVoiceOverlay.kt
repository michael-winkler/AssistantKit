package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import com.nmd.assistantkit.core.AssistantDictation
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.AssistantTooltip
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBackgroundColor
import com.nmd.assistantkit.ui.assistantBorderColor
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantIconButtonShapes
import com.nmd.assistantkit.ui.assistantIconTintColor
import com.nmd.assistantkit.ui.assistantOnBrandColor
import com.nmd.assistantkit.ui.assistantSheetBackgroundColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantVoiceStatus
import kotlinx.coroutines.delay

/**
 * What stands in place of the input row while somebody is dictating.
 *
 * **Why the row is replaced and not merely marked.** Speaking is a different mode: the keyboard is
 * gone, what is being written is not being typed, and the two questions that matter are "is it
 * hearing me?" and "how do I end this?". A microphone button that merely turned red answered
 * neither. Here the waveform answers the first and the buttons answer the second.
 *
 * **Three ways to end it, and the person picks.** The cross drops the dictation. The tick puts it
 * into the input field, behind whatever was typed there before, to be read and put right. The arrow
 * sends it as it is. A pause ends nothing - people think while they talk (see
 * `AssistantDictation`).
 *
 * **The words appear while they are spoken**, in the place they will stand in and together with
 * what was typed before, so nobody has to remember where the sentence was going.
 *
 * **It takes the same insets as the input row it replaces.** Without that it slipped under the
 * navigation bar the moment the microphone was tapped, and the buttons ended up half under the
 * system's own.
 *
 * @param transcript What has been recognised so far; empty until the first word arrives.
 * @param status Whether it is listening, heard nothing usable or was not allowed to.
 * @param level How loud it is, between `0f` and `1f`.
 * @param onCancel Drops the dictation.
 * @param onAccept Puts what was said into the input field.
 * @param onSend Sends what was said, together with what was typed before.
 * @param onRetry Listens again after nothing was understood.
 * @param typed What stood in the input field before; the dictation joins on to it.
 * @param isClosing The last words are still on their way - the buttons rest until they are there.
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
    onSend: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    typed: String = "",
    isClosing: Boolean = false,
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
                // further in than the field and the microphone they replace. The written text
                // takes the 4 dp back itself.
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
        ) {
            val written = AssistantDictation.join(typed, transcript)
            if (written.isNotBlank()) {
                // In the colour of the field and as tall as the field gets, then it scrolls - with
                // the newest words in sight, they are the ones being checked.
                val scroll = rememberScrollState()
                LaunchedEffect(written, scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }

                Text(
                    text = written,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(assistantBackgroundColor)
                        .heightIn(max = TRANSCRIPT_HEIGHT)
                        .verticalScroll(scroll)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    color = assistantIconTintColor,
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                )

                Spacer(modifier = Modifier.height(8.dp))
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
                        isListening = status == AssistantVoiceStatus.LISTENING && !isClosing
                    )

                    Text(
                        text = stringResource(
                            when (status) {
                                AssistantVoiceStatus.LISTENING -> R.string.assistant_voice_listening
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
                    if (status == AssistantVoiceStatus.LISTENING) {
                        val ready = transcript.isNotBlank() && !isClosing

                        AssistantTooltip(text = stringResource(R.string.assistant_voice_take)) {
                            FilledIconButton(
                                onClick = onAccept,
                                shapes = assistantIconButtonShapes(),
                                enabled = ready,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = assistantBorderColor,
                                    contentColor = assistantIconTintColor,
                                    disabledContainerColor = assistantBorderColor,
                                    disabledContentColor = assistantTextSecondaryColor
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    // Click target without text: it has to be labelled.
                                    contentDescription = stringResource(R.string.assistant_voice_take)
                                )
                            }
                        }

                        // The same arrow in the same place and colour as in the input row: what it
                        // does there it does here.
                        AssistantTooltip(text = stringResource(R.string.assistant_action_send)) {
                            FilledIconButton(
                                onClick = onSend,
                                shapes = assistantIconButtonShapes(),
                                enabled = ready,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = assistantBrandColor,
                                    contentColor = assistantOnBrandColor,
                                    disabledContainerColor = assistantBorderColor,
                                    disabledContentColor = assistantTextSecondaryColor
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(
                                        R.string.assistant_action_send
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else {
                        // Nothing was understood, so there is nothing to take over. Without this
                        // the only way to a second attempt was to cancel the whole thing and find
                        // the microphone again.
                        AssistantTooltip(text = stringResource(R.string.assistant_voice_retry)) {
                            FilledIconButton(
                                onClick = onRetry,
                                shapes = assistantIconButtonShapes(),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = assistantBrandColor,
                                    contentColor = assistantOnBrandColor
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(
                                        R.string.assistant_voice_retry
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
 * The bars that say what the microphone is picking up - now, and in the last few seconds.
 *
 * **A trace and not a pulse.** Every bar is one moment: the newest stands on the right and moves
 * to the left as time goes by, as on any voice recorder. A pause is a stretch of dots, a word a
 * group of tall bars, so a look says not only *that* something is heard but that the last sentence
 * was. A row that merely bounced with the current level said nothing about a second ago - and with
 * a wave running through it, it moved even when the microphone heard nothing at all.
 *
 * Rising is shown at once and falling slowly: the recogniser reports a level many times a second,
 * and single quiet readings inside a word are no pause.
 *
 * Drawn in a single `Canvas`: the bars are lines, not composables.
 */
@Composable
private fun AssistantWaveform(
    level: Float,
    isListening: Boolean
) {
    val current by rememberUpdatedState(level)
    val levels = remember { FloatArray(BAR_COUNT) }
    // Counts the moments. The array itself is no state - this is what tells the canvas to draw.
    var moment by remember { mutableIntStateOf(0) }

    LaunchedEffect(isListening) {
        while (isListening) {
            delay(BAR_MILLIS)
            val last = levels.last()
            levels.copyInto(levels, destinationOffset = 0, startIndex = 1)
            levels[BAR_COUNT - 1] = maxOf(current.coerceIn(0f, 1f), last * LEVEL_FALL)
            moment++
        }
    }

    // Read here, not inside the draw block: a `DrawScope` is no composition, and a theme colour is
    // only readable in one.
    val barColor = if (isListening) assistantBrandColor else assistantTextSecondaryColor

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(WAVE_HEIGHT)
    ) {
        // Reading it is what makes the next moment draw again.
        if (moment < 0) return@Canvas

        val gap = WAVE_GAP.toPx()
        val stroke = WAVE_STROKE.toPx()
        // As many as fit, the newest always among them.
        val count = ((size.width - stroke) / gap).toInt().coerceIn(1, BAR_COUNT)
        val start = (size.width - (count - 1) * gap) / 2f
        val middle = size.height / 2f
        val room = size.height - stroke

        repeat(count) { index ->
            val half = room * levels[BAR_COUNT - count + index] / 2f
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

/** How many moments the row remembers. A narrow screen shows the newest of them. */
private const val BAR_COUNT = 48

/** How long one moment is. */
private const val BAR_MILLIS = 70L

/** What is left of a level one moment later when it has become quieter. */
private const val LEVEL_FALL = 0.55f

private val WAVE_HEIGHT = 32.dp
private val WAVE_GAP = 5.dp
private val WAVE_STROKE = 3.dp

/** Six lines - then the text scrolls and leaves the conversation in sight. */
private val TRANSCRIPT_HEIGHT = 156.dp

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
            onSend = {},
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
            onSend = {},
            onRetry = {}
        )
    }
}