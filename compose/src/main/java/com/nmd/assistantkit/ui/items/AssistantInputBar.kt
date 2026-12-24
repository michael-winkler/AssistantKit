package com.nmd.assistantkit.ui.items

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.ui.AnimatedBorderWidth
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantRoundIconButton
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.AssistantTooltip
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.animatedBorder
import com.nmd.assistantkit.ui.assistantBackgroundColor
import com.nmd.assistantkit.ui.assistantBorderColor
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantControlBorderColor
import com.nmd.assistantkit.ui.assistantFieldActionColor
import com.nmd.assistantkit.ui.assistantIconButtonShapes
import com.nmd.assistantkit.ui.assistantOnBrandColor
import com.nmd.assistantkit.ui.assistantSheetBackgroundColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.noAutofill
import com.nmd.assistantkit.ui.rememberCallerTextFieldState
import com.nmd.assistantkit.ui.tabMovesFocus
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** Corner of the input row - a pill, as in every messaging app. */
private val InputCorner = 28.dp

/** Stroke width of the quiet border - none to see at rest, the fill carries the field. */
private val IdleBorderWidth = 1.dp


/**
 * What the field keeps free above and below the writing.
 *
 * It makes the field as tall as the row it sits in - and a `BasicTextField` takes a tap only
 * where it is tall.
 */
private val InputFieldPadding = 12.dp

/**
 * The assistant's input row.
 *
 * **The running border.** While the assistant is working, brand-green colours travel around the
 * pill - drawn *in* its outline, not as a halo behind it. The first attempt was a soft drop shadow;
 * that tints the area as well, and the white field turned into a milky green pill with a corona.
 * It now uses `Modifier.animatedBorder`, the sweep-gradient-with-`BlendMode.SrcIn` technique from
 * "Animate borders in Jetpack Compose" (proandroiddev.com), masked to the outline.
 *
 * **The row never moves.** Both states draw the same ring at the same place, only in different
 * colours and stroke widths - and a stroke width is a drawing property, not a size. So the pill
 * does not grow when the assistant starts thinking, the text does not shift by two points, and the
 * measured height the conversation list pads itself with stays the same.
 *
 * **Otherwise it stays quiet.** While typing, the pill carries a brand-green edge, at rest the
 * usual grey one. A glow that runs all the time is decoration after two minutes.
 *
 * **One place for the main control.** As long as nothing has been typed the microphone stands beside
 * the pill, as soon as something has, send does - and the microphone moves into the pill, small,
 * for whoever wants to say the rest. Without speech recognition on the device it is absent
 * altogether.
 *
 * **Why `BasicTextField` and not the app's wrapper.** The border here belongs to the pill. An
 * outlined text field would bring its own - two borders inside each other - and its floating
 * label would make the row grow on the first keystroke. Everything else the wrapper contributes is
 * spelled out by hand: placeholder, keyboard action, line limit, cursor colour - a deliberate
 * deviation.
 *
 * **A bar, not a floating field.** The conversation ends at a line, as every page of the app ends
 * at the navigation bar: white below it down to the screen edge, the grey field inside.
 *
 * **Landscape.** The insets are taken on all three free sides, not only at the bottom. Turned
 * sideways the navigation bar moves to one edge and the camera cutout to the other, and a row that
 * only knew about the bottom would slide its send button underneath them. The background is laid
 * down *before* the insets so it still reaches the physical edge; only the pill moves in.
 *
 * **What is typed need not be finished.** Above the field stands what may be meant by it (see
 * `AssistantCompletion`), in one line that is swiped: with the keyboard open a phone has a hand's
 * breadth left, and that belongs to the conversation.
 *
 * @param canSpeak Whether the device has speech recognition (see `AssistantDevice`).
 * @param isThinking Whether the assistant is working - then the border runs.
 * @param contentMaxWidth The widest the content of the bar gets; the bar itself is always as wide
 *   as the screen.
 * @param completions What may be meant by what is typed so far.
 * @param focusRequest Every change of it puts the cursor into the field - see
 *   `AssistantUiState.inputFocus`.
 * @param canStop What is running may be called off. The button for it stands in the place of the
 *   microphone, and only once it takes a moment.
 */
@Composable
fun AssistantInputBar(
    value: String,
    enabled: Boolean,
    isThinking: Boolean,
    canSpeak: Boolean,
    isAnswering: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onSpeak: () -> Unit,
    modifier: Modifier = Modifier,
    contentMaxWidth: Dp = Dp.Unspecified,
    completions: List<AssistantChip> = emptyList(),
    onCompletionClick: (AssistantChip) -> Unit = {},
    focusRequest: Int = 0,
    canStop: Boolean = false,
    onStop: () -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val background = assistantBackgroundColor

    // **The same bar as the app's navigation.** A field floating on the grey page above the white
    // system bar read as two things stacked on each other. Now it is one white bar from the line
    // at its top down to the screen edge - the line, the white and the missing shadow are those
    // of `MainNavigationBar` - and the field inside it is a grey pill, as in a messenger.
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 1.dp, color = assistantBorderColor)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Background *before* the insets: that way the area reaches the screen edge.
                .background(assistantSheetBackgroundColor)
                // The white reaches both edges; what stands on it keeps to the width of the
                // conversation above, insets included, so the field lines up with the bubbles on a
                // tablet.
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = contentMaxWidth)
                // Not `navigationBarsPadding()`: in landscape the cutout sits on the opposite
                // edge from the bar, and it is not part of that inset. The IME is excluded on
                // purpose - the screen around this row already applies `imePadding()`, and asking
                // for it twice would lift the row by the height of the keyboard.
                .windowInsetsPadding(
                    WindowInsets.systemBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
        ) {
            AssistantCompletions(completions = completions, onClick = onCompletionClick)

            // The field and the button beside it, as in a messenger: the button is the one
            // green thing at the bottom of the screen and is found without looking for it.
            Row(verticalAlignment = Alignment.Bottom) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        // Both states of the border are pure drawing, so the row keeps its size and
                        // the conversation keeps its bottom padding.
                        .animatedBorder(
                            cornerRadius = InputCorner,
                            active = isThinking,
                            idleColor = if (isFocused) assistantBrandColor else Color.Transparent,
                            width = AnimatedBorderWidth,
                            idleWidth = if (isFocused) AnimatedBorderWidth else IdleBorderWidth
                        ),
                    shape = RoundedCornerShape(InputCorner),
                    color = background
                ) {
                    // With the clearing disc at its end the pill keeps only the air the disc's own
                    // touch area brings: the disc then stands as far from the edge as from top and
                    // bottom.
                    val canClear = value.isNotEmpty() && enabled
                    val focusRequester = remember { FocusRequester() }

                    // Once for every request, and not again when the bar comes back from a rotation.
                    val answered = rememberSaveable { mutableIntStateOf(focusRequest) }
                    LaunchedEffect(focusRequest) {
                        if (focusRequest == answered.intValue) return@LaunchedEffect
                        answered.intValue = focusRequest
                        focusRequester.requestFocus()
                    }

                    Row(
                        modifier = Modifier
                            .padding(start = 20.dp, end = if (canClear) 2.dp else 20.dp)
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (value.isEmpty()) {
                                // Font size and line height *equal* to those of the field: otherwise
                                // the placeholder would sit a point higher than the text replacing it,
                                // and the row would twitch on the first character.
                                Text(
                                    // The same field does two jobs: it starts a conversation, and it
                                    // answers a question the assistant just asked. Saying which one is
                                    // meant costs a word and saves a moment of "was that for me?".
                                    text = stringResource(
                                        if (isAnswering) {
                                            R.string.assistant_input_answer
                                        } else {
                                            R.string.assistant_input_label
                                        }
                                    ),
                                    color = assistantTextSecondaryColor,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    // The same padding the field carries below - otherwise the
                                    // word would sit where the writing that replaces it does not.
                                    modifier = Modifier.padding(vertical = InputFieldPadding)
                                )
                            }

                            // The state-based field: the `value`/`onValueChange` overload is deprecated from
                            // Compose Foundation 1.13.0-alpha03 on (`b/552879150`). The signature of this
                            // component stays a `String`; the state lives in here, follows the caller's value
                            // and reports back what is typed - see [rememberCallerTextFieldState], which
                            // also keeps keys that come faster than the caller answers.
                            val state = rememberCallerTextFieldState(value, onValueChange)

                            BasicTextField(
                                state = state,
                                modifier = Modifier
                                    .noAutofill()
                                    .tabMovesFocus()
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    // **Enter sends, Shift+Enter breaks the line** - a chat on a
                                    // keyboard (Play's adaptive app quality, tier 2, `Keyboard_Send`).
                                    // The field is multi-line, so without this a hardware Enter only
                                    // ever added a line; the on-screen keyboard keeps its send key.
                                    .onPreviewKeyEvent { event ->
                                        val send = (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                            !event.isShiftPressed
                                        if (!send) return@onPreviewKeyEvent false
                                        // Only where the send button would take it: something typed, nothing at work.
                                        val ready = enabled && state.text.isNotBlank()
                                        if (event.type == KeyEventType.KeyDown && ready) onSend()
                                        true
                                    },
                                enabled = enabled,
                                textStyle = LocalTextStyle.current.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    textAlign = TextAlign.Start
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                onKeyboardAction = KeyboardActionHandler { onSend() },
                                // What `maxLines` said before: it grows to this many lines and
                                // scrolls after that.
                                lineLimits = TextFieldLineLimits.MultiLine(
                                    maxHeightInLines = INPUT_MAX_LINES
                                ),
                                cursorBrush = SolidColor(assistantBrandColor),
                                interactionSource = interactionSource,
                                // The padding stands *inside* the field: a `BasicTextField` puts
                                // the modifier it is given in front of its own gesture handling,
                                // so a padding out there would be dead space. Without it the
                                // field is as tall as its one line, and the row around it took no
                                // tap above or below the writing.
                                decorator = { innerTextField ->
                                    Box(modifier = Modifier.padding(vertical = InputFieldPadding)) {
                                        innerTextField()
                                    }
                                }
                            )
                        }

                        // The clear cross every other field of the app carries at its end - without
                        // it, a question spoken wrong or a long one dropped meant holding down the
                        // delete key. It sits on the last line as the send
                        // button does, and emptied, the field keeps the focus for the next words
                        // (B24).
                        if (canClear) {
                            // Half a sentence typed and the rest spoken: the dictation joins on to
                            // what stands here (see [AssistantVoiceOverlay]).
                            if (canSpeak) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Bottom)
                                        .padding(bottom = 2.dp)
                                ) {
                                    AssistantRoundIconButton(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = stringResource(R.string.assistant_action_speak),
                                        onClick = onSpeak,
                                        containerColor = assistantFieldActionColor
                                    )
                                }
                            }

                            // The box carries the place in the row: the button's own modifier ends
                            // up inside its tooltip, where a row alignment means nothing.
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Bottom)
                                    .padding(bottom = 2.dp)
                            ) {
                                AssistantRoundIconButton(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.assistant_input_clear),
                                    onClick = {
                                        onValueChange("")
                                        focusRequester.requestFocus()
                                    },
                                    containerColor = assistantFieldActionColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Not for every answer: a button that comes and goes with each of them only flickers.
                var takesLong by remember { mutableStateOf(false) }
                LaunchedEffect(canStop) {
                    takesLong = false
                    if (!canStop) return@LaunchedEffect
                    delay(STOP_AFTER_MILLIS.milliseconds)
                    takesLong = true
                }

                // Microphone, send and stop share the same spot.
                AnimatedContent(
                    targetState = when {
                        canStop && takesLong -> InputAction.STOP
                        value.isBlank() && canSpeak -> InputAction.SPEAK
                        else -> InputAction.SEND
                    },
                    transitionSpec = {
                        (fadeIn() + scaleIn(initialScale = SWAP_SCALE))
                            .togetherWith(fadeOut() + scaleOut(targetScale = SWAP_SCALE))
                    },
                    label = SWAP_LABEL
                ) { action ->
                    // Green all three, in the same place: the one way in that needs no keyboard is
                    // as easy to find as the one that does.
                    val label = stringResource(
                        when (action) {
                            InputAction.STOP -> R.string.assistant_action_stop
                            InputAction.SPEAK -> R.string.assistant_action_speak
                            InputAction.SEND -> R.string.assistant_action_send
                        }
                    )
                    AssistantTooltip(text = label) {
                        FilledIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                when (action) {
                                    InputAction.STOP -> onStop()
                                    InputAction.SPEAK -> onSpeak()
                                    InputAction.SEND -> onSend()
                                }
                            },
                            shapes = assistantIconButtonShapes(),
                            enabled = when (action) {
                                // The one thing to be done while everything else waits.
                                InputAction.STOP -> true
                                InputAction.SPEAK -> enabled
                                InputAction.SEND -> enabled && value.isNotBlank()
                            },
                            modifier = Modifier.size(ButtonSize),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = assistantBrandColor,
                                contentColor = assistantOnBrandColor
                            )
                        ) {
                            Icon(
                                imageVector = when (action) {
                                    InputAction.STOP -> Icons.Rounded.Stop
                                    InputAction.SPEAK -> Icons.Rounded.Mic
                                    InputAction.SEND -> Icons.AutoMirrored.Rounded.Send
                                },
                                // A tap target without text has to be labelled.
                                contentDescription = label,
                                modifier = Modifier.size(if (action == InputAction.SEND) 20.dp else 24.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What the button beside the field does. */
private enum class InputAction { SPEAK, SEND, STOP }

/**
 * What may be meant by what is typed so far.
 *
 * A clock stands before what the person asked before, the symbol of the subject before everything
 * else.
 */
@Composable
private fun AssistantCompletions(completions: List<AssistantChip>, onClick: (AssistantChip) -> Unit) {
    // The last ones stand there until the line has closed over them.
    val shown = remember { arrayOf(completions) }
    if (completions.isNotEmpty()) shown[0] = completions

    AnimatedVisibility(
        visible = completions.isNotEmpty(),
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items = shown[0], key = { it.id }) { chip ->
                Surface(
                    onClick = { onClick(chip) },
                    modifier = Modifier.padding(bottom = 4.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    // A chip to tap: the frame of a control, not the hairline.
                    border = BorderStroke(1.dp, assistantControlBorderColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = chip.icon?.vector ?: Icons.Outlined.History,
                            // Decorative: the words beside it are what is asked.
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = assistantBrandColor
                        )
                        Text(
                            text = chip.label.asString(),
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .widthIn(max = CompletionMaxWidth),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** A sentence of one's own may be long; the next one has to look out beside it. */
private val CompletionMaxWidth = 260.dp

/** How long something takes before it can be called off. */
private const val STOP_AFTER_MILLIS = 700L

private const val SWAP_SCALE = 0.7f
private const val INPUT_MAX_LINES = 4

/** As tall as the field beside it, so the two stand on one line. */
private val ButtonSize = 52.dp

private const val SWAP_LABEL = "assistant-input-swap"

@AssistantItemPreviews
@Composable
private fun AssistantInputBarThinkingPreview() {
    AssistantTheme {
        AssistantInputBar(
            value = "",
            enabled = true,
            isThinking = true,
            canSpeak = true,
            isAnswering = false,
            onValueChange = {},
            onSend = {},
            onSpeak = {}
        )
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantInputBarCompletionsPreview() {
    AssistantTheme {
        AssistantInputBar(
            value = "Erin",
            enabled = true,
            isThinking = false,
            canSpeak = true,
            isAnswering = false,
            onValueChange = {},
            onSend = {},
            onSpeak = {},
            completions = listOf("Erinnere mich an den Müll", "Erinnerung anlegen", "Erinnerungen").map { text ->
                AssistantChip(id = text, label = UiText.DynamicString(text), action = AssistantChipAction.Ask(text))
            }
        )
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantInputBarIdlePreview() {
    AssistantTheme {
        AssistantInputBar(
            value = "Wie viele Aufgaben sind noch offen?",
            enabled = true,
            isThinking = false,
            canSpeak = true,
            isAnswering = false,
            onValueChange = {},
            onSend = {},
            onSpeak = {}
        )
    }
}