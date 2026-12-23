package com.nmd.assistantkit.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * How far the content of every sheet stands from the edge.
 *
 * **One value, and that is the point.** The module had two: sixteen in the history and the picker,
 * twenty in the help, the capabilities and the detail. Nobody chose that - it accumulated - and the
 * result is that the same list looks indented differently depending on which sheet it is in. On a
 * screen the eye reads the widest margin as *the* margin, so a second one does not look like a
 * variation, it looks like a mistake.
 */
internal val AssistantSheetInset: Dp = 16.dp

/**
 * The round of a card on a sheet.
 *
 * The same 22 dp the host app gives every group and every card. A sheet is a small page, and the
 * list on it is a group like any other - see [AssistantGroup].
 */
internal val AssistantGroupShape = RoundedCornerShape(22.dp)

/** Where a row of a group begins, and where its divider begins with it. */
internal val AssistantGroupIndent: Dp = 18.dp

/** The least a row may be. It is a control target, and a finger is not a mouse pointer. */
internal val AssistantGroupRowHeight: Dp = 68.dp

/**
 * The tile in front of a row, and the symbol on it.
 *
 * **One measure, for the same reason as [AssistantSheetInset].** The module had three: forty in
 * the function list, thirty-six in the capabilities, thirty-two in the history - and the symbols
 * on them twenty-two, twenty and sixteen. Nobody chose that either; each sheet was written on its
 * own day. It is noticed all the same, because the sheets open over the very list they differ
 * from: the same green tile beside the same kind of row, one of them visibly smaller.
 *
 * The value is the list's, not an average. The list is what a person sees first and longest, and
 * the sheets are what open over it - so the sheets follow the list and not the other way round.
 */
internal val AssistantRowTileSize: Dp = 40.dp
internal val AssistantRowTileCorner = RoundedCornerShape(12.dp)
internal val AssistantRowTileIconSize: Dp = 22.dp

/**
 * A group of rows on a white card.
 *
 * **Why a card and not bare rows.** The sheets of the module used to put their lists straight onto
 * the sheet: rows from edge to edge, parted by hairlines across the full width. That is the one
 * shape the app uses nowhere - every list of a page and of a sheet is a white group with the round
 * of a card and dividers indented to where the writing begins. A list that looks different is read
 * as a different kind of thing, and a sheet of the assistant is not a different kind of thing.
 *
 * The card clips its content, which is what keeps the touch feedback of the first and last row
 * inside the rounding.
 */
@Composable
internal fun AssistantGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AssistantGroupShape)
            .background(assistantCardBackgroundColor),
        content = content
    )
}

/**
 * One row of a group that is too long to be composed as a whole: every row is an item of the lazy
 * list then, and the card is put together from them - the round of its corners from the first and
 * the last.
 */
@Composable
internal fun AssistantGroupPart(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val square = CornerSize(0.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(
                AssistantGroupShape.copy(
                    topStart = if (isFirst) AssistantGroupShape.topStart else square,
                    topEnd = if (isFirst) AssistantGroupShape.topEnd else square,
                    bottomStart = if (isLast) AssistantGroupShape.bottomStart else square,
                    bottomEnd = if (isLast) AssistantGroupShape.bottomEnd else square
                )
            )
            .background(assistantCardBackgroundColor),
        content = content
    )
}

/**
 * The line between two rows of a group.
 *
 * Indented to where the writing begins, and drawn **above** a row rather than below it: the last
 * row then needs no special case, and the rounding of the card is never cut by a line.
 */
@Composable
internal fun AssistantGroupDivider(indent: Dp = AssistantGroupIndent) {
    HorizontalDivider(
        modifier = Modifier.padding(start = indent),
        thickness = 1.dp,
        color = assistantBorderColor
    )
}

/**
 * The heading over a group.
 *
 * Small, half bold and in the quiet tone - the section label of the host app. It stands outside the
 * card, because it names the card rather than standing in it.
 */
@Composable
internal fun AssistantSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        modifier = modifier.padding(
            start = AssistantSheetInset + 4.dp,
            end = AssistantSheetInset,
            top = 16.dp,
            bottom = 6.dp
        ),
        color = assistantTextSecondaryColor,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold
    )
}

/**
 * The search over a list, as a row on its own card.
 *
 * The frameless field of the host app and not an outlined one: on a sheet whose lists are cards,
 * a boxed field is the only element with an outline and reads as something else entirely. The
 * height stands on the **field** and not only on the row - a `BasicTextField` is as tall as its one
 * line of writing, and a row of 56 dp would otherwise be dead in its upper and lower third.
 *
 * @param placeholder What the field is for while it is empty.
 */
@Composable
internal fun AssistantSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    clearContentDescription: String? = null
) {
    AssistantGroup(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // The clear button at the end brings its own air; without it the field ends short.
                .padding(
                    start = AssistantGroupIndent,
                    end = if (value.isNotEmpty() && clearContentDescription != null) {
                        AssistantGroupIndent - AssistantRoundButtonAir
                    } else {
                        AssistantGroupIndent
                    }
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                // Decorative: the placeholder beside it already says what the field does.
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = assistantTextSecondaryColor
            )

            // The state-based field: the `value`/`onValueChange` overload is deprecated from
            // Compose Foundation 1.13.0-alpha03 on (`b/552879150`). The signature of this
            // component stays a `String`; the state lives in here, follows the caller's value
            // and reports back what is typed - see [rememberCallerTextFieldState], which also
            // keeps keys that come faster than the caller answers.
            val state = rememberCallerTextFieldState(value, onValueChange)

            val focusRequester = remember { FocusRequester() }

            BasicTextField(
                state = state,
                modifier = Modifier
                    .noAutofill()
                    .tabMovesFocus()
                    .weight(1f)
                    .heightIn(min = AssistantSearchFieldHeight)
                    .focusRequester(focusRequester),
                textStyle = LocalTextStyle.current.copy(
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(assistantBrandColor),
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                decorator = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                color = assistantTextSecondaryColor,
                                fontSize = 16.sp,
                                lineHeight = 22.sp
                            )
                        }
                        innerTextField()
                    }
                }
            )

            // Without a way to empty it, the only route back to the full list is holding down the
            // delete key.
            if (value.isNotEmpty() && clearContentDescription != null) {
                AssistantRoundIconButton(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = clearContentDescription,
                    // Emptied, the field is where the next search is typed: it takes the focus,
                    // and with it the keyboard comes.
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

/** How tall the search row is - and, with it, the field in it. */
private val AssistantSearchFieldHeight = 56.dp

/**
 * The head of one of the assistant's sheets.
 *
 * **Why a badge and not just a line of text.** A sheet slides up over a conversation, and for the
 * first moment the reader has to work out what has just arrived. A left-aligned heading on white
 * answers that a beat later than a marked icon does - and the same badge already stands on every
 * capability row, so the sheet reads as part of the same thing rather than as a dialog from
 * somewhere else.
 *
 * Badge and text are announced as **one** node: a screen reader that read out an unlabelled icon
 * before the heading would only add a stop on the way.
 *
 * @param icon The symbol of what the sheet shows. `null` leaves the badge away - an answer that
 * carries no symbol of its own gets the heading alone rather than a stand-in nobody chose.
 * @param title The heading.
 * @param subtitle One quiet line under it - what the sheet is for, not what it is called.
 */
@Composable
internal fun AssistantSheetHeader(
    icon: ImageVector?,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = AssistantSheetInset,
                end = AssistantSheetInset,
                top = 4.dp,
                bottom = 8.dp
            )
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(assistantSoftBrandColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    // Decorative: the heading beside it says what this is.
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = assistantOnSoftBrandColor
                )
            }
        }

        Column(modifier = Modifier.padding(start = if (icon == null) 0.dp else 12.dp)) {
            Text(
                text = title,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = 1.dp),
                    color = assistantTextSecondaryColor,
                    fontSize = 14.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

/**
 * What stands in a sheet that has nothing to show yet.
 *
 * **Why this is worth designing.** An empty state is the first thing a user sees of a feature - and
 * a grey line of text under a grey symbol says "broken" as readily as it says "empty". The mark
 * here is the same one that greets them on the welcome pane: the brand gradient, turning slowly,
 * with the soft glow behind it. It costs one drawing layer and it turns "there is nothing here"
 * into a place that is simply still waiting.
 *
 * **Why a hint below.** Empty is not the interesting part; *how it fills up* is. Whoever reads that
 * a finished conversation lands here knows what to do next, and the sheet has answered the question
 * it raised.
 *
 * @param icon The mark in the circle.
 * @param title What the state is, in a few words.
 * @param text One or two lines saying why that is not a fault.
 * @param hintIcon Symbol of the closing hint; `null` leaves the hint out.
 * @param hint How the emptiness fills up.
 */
@Composable
internal fun AssistantEmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    hintIcon: ImageVector? = null,
    hint: String? = null
) {
    val transition = rememberInfiniteTransition(label = EMPTY_LABEL)
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = EMPTY_CYCLE_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = EMPTY_ANGLE_LABEL
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(HERO_SIZE)
                .assistantCircleGlow(
                    color = assistantBrandColor.copy(alpha = HERO_GLOW_ALPHA),
                    radius = HERO_GLOW_RADIUS
                )
                .clip(CircleShape)
                // What turns is the area, not the gradient: a `Brush` rebuilt every frame costs
                // more than a rotation, which only touches the drawing layer. The angle is read
                // in the layer block, so a frame of the turn does not recompose the empty state.
                .graphicsLayer { rotationZ = angle }
                .background(Brush.linearGradient(listOf(assistantBrandColor, assistantBrandLightColor))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                // Decorative: the title below says what this is about.
                contentDescription = null,
                tint = assistantOnBrandColor,
                modifier = Modifier
                    .size(26.dp)
                    // Turned back, so the mark itself stands upright.
                    .graphicsLayer { rotationZ = -angle }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = title,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = text,
            color = assistantTextSecondaryColor,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center
        )

        if (hint.isNullOrBlank() || hintIcon == null) return@Column

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                // hairline: a hint to read, nothing to tap.
                .border(1.dp, assistantBorderColor, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = hintIcon,
                // Decorative: the sentence beside it carries the hint.
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = assistantBrandColor
            )
            Text(
                text = hint,
                modifier = Modifier.padding(start = 8.dp),
                color = assistantTextSecondaryColor,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}

/** Diameter of the mark in an empty state. */
private val HERO_SIZE = 68.dp

/** How far its glow reaches. */
private val HERO_GLOW_RADIUS = 28.dp

/** Quiet enough to stay a glow and not become a second circle. */
private const val HERO_GLOW_ALPHA = 0.35f

/** One full turn of the gradient. Slow: it should breathe, not spin. */
private const val EMPTY_CYCLE_MILLIS = 9_000

private const val FULL_TURN = 360f
private const val EMPTY_LABEL = "assistant-empty-hero"
private const val EMPTY_ANGLE_LABEL = "assistant-empty-angle"