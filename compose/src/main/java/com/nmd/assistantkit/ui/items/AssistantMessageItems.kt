package com.nmd.assistantkit.ui.items

import android.content.ClipData
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ThumbDownOffAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantHighlight
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantButtonContent
import com.nmd.assistantkit.ui.AssistantButtonHeight
import com.nmd.assistantkit.ui.AssistantButtonPadding
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantMenu
import com.nmd.assistantkit.ui.AssistantMoreActionsItem
import com.nmd.assistantkit.ui.AssistantOutlinedButton
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.AssistantTooltip
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBackgroundColor
import com.nmd.assistantkit.ui.assistantBorderColor
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantBrandLightColor
import com.nmd.assistantkit.ui.assistantBubbleMaxWidth
import com.nmd.assistantkit.ui.assistantControlBorderColor
import com.nmd.assistantkit.ui.assistantHeadingColor
import com.nmd.assistantkit.ui.assistantIconButtonShapes
import com.nmd.assistantkit.ui.assistantOnBrandColor
import com.nmd.assistantkit.ui.assistantSheetBackgroundColor
import com.nmd.assistantkit.ui.assistantSoftBrandColor
import com.nmd.assistantkit.ui.assistantStatusNegativeColor
import com.nmd.assistantkit.ui.assistantStatusPositiveColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.isStepBound
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantProgress
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantTone
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The large rounding of a bubble. */
internal val BubbleCorner = 20.dp

/** The id of the chip a tapped row of a preview stands for. */
private const val PREVIEW_ROW_CHIP = "_preview_row"

/** The id of the chip "Alle anzeigen" of a preview stands for. */
private const val PREVIEW_ALL_CHIP = "_preview_all"

/** The small rounding on the corner pointing at the speaker. */
internal val BubbleTail = 6.dp

/** Diameter of the icon next to an answer. */
private val AvatarSize = 30.dp

/**
 * One message of the conversation.
 *
 * **The shape says who is speaking.** Bubbles are round except for **one** corner: bottom right
 * for the user, bottom left for the assistant. That is the shape everybody knows from their
 * messaging app, and it replaces any label. A bubble encloses its text and does not stretch across
 * the full width - a "Ja" in a screen-wide box looks like a form field.
 *
 * **What belongs together stays together.** When several answers follow one another, only the
 * first carries the icon; the rest move up closer. That way an operation reads as one move and not
 * as seven notifications.
 *
 * @param isGrouped The previous message came from the same speaker.
 * @param isContinued The next message comes from the same speaker - this one is not the end of
 * the answer.
 * @param onSummaryRowClick A line of the summary was tapped - the value is asked about again.
 * @param onEdit Puts a sentence of one's own back into the input, to be changed; `null` leaves it alone.
 * @param onSendAgain Sends one once more as it is.
 * @param onNotMeant The sentence before was taken for something else than was meant - offered where the
 * answer knows what it was taken for ([AssistantMessage.heard]).
 * @param canSend Whether a sentence would be taken right now. While an answer is on its way, sending one once
 * more is greyed out instead of doing nothing.
 */
@Composable
fun AssistantMessageItem(
    message: AssistantMessage,
    isGrouped: Boolean,
    onChipClick: (AssistantChip) -> Unit,
    onSummaryRowClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    isContinued: Boolean = false,
    onEdit: ((String) -> Unit)? = null,
    onSendAgain: ((String) -> Unit)? = null,
    onNotMeant: ((AssistantMessage) -> Unit)? = null,
    canSend: Boolean = true
) {
    val isUser = message.role == AssistantRole.USER

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Both widths are captured **here**: inside the rows and columns below, `maxWidth` belongs
        // to a different scope, and the compiler rightly refuses to mix them.
        val available = maxWidth
        // Never wider than a column of the app - see [assistantBubbleMaxWidth].
        val bubbleWidth = assistantBubbleMaxWidth(available)

        // The column takes the full width: wrapped around the bubble alone, "End" had no room to act
        // and the user's question stood on the left like an answer.
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            message.divider?.let { divider ->
                AssistantDivider(text = divider.asString())
            }

            if (isUser) {
                UserBubble(
                    text = message.text.asString(),
                    onEdit = onEdit,
                    onSendAgain = onSendAgain,
                    canSend = canSend,
                    modifier = Modifier.widthIn(max = bubbleWidth)
                )
            } else {
                Row(modifier = Modifier.widthIn(max = available)) {
                    Avatar(icon = message.icon, isVisible = !isGrouped)

                    Spacer(modifier = Modifier.width(8.dp))

                    BotBubble(
                        message = message,
                        modifier = Modifier.widthIn(max = bubbleWidth),
                        onSummaryRowClick = onSummaryRowClick,
                        onChipClick = onChipClick
                    )
                }
            }

            if (message.chips.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AssistantChipsRow(
                    chips = message.chips,
                    onChipClick = onChipClick,
                    isSettled = message.isSettled,
                    modifier = Modifier.padding(start = if (isUser) 0.dp else AvatarSize + 8.dp)
                )
            }

            // Copying only under an answer that stands on its own: an answer still being worked on, or
            // one that is only a question back, has nothing worth carrying out of the app yet. And
            // neither of the two under a line the assistant goes on from: the intro of an operation is
            // not worth copying, and the icon tore it away from the first question.
            if (!isUser && !isContinued) {
                val copies = message.chips.isEmpty() && message.summary.isEmpty()
                val corrects = onNotMeant?.takeIf { message.heard != null }
                if (copies || corrects != null) {
                    Row(
                        modifier = Modifier.padding(start = AvatarSize + 8.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (copies) AssistantCopyButton(text = message.text.asString())
                        corrects?.let { AssistantNotMeantButton(onClick = { it(message) }) }
                    }
                }
            }
        }
    }
}

/**
 * The icon to the left of an answer.
 *
 * On a follow-up answer the space stays **empty** rather than disappearing: otherwise the bubbles
 * of one group would sit at different distances from the left.
 */
@Composable
private fun Avatar(icon: AssistantIcon?, isVisible: Boolean) {
    Box(
        modifier = Modifier.size(AvatarSize),
        contentAlignment = Alignment.Center
    ) {
        if (!isVisible) return@Box

        Box(
            modifier = Modifier
                .size(AvatarSize)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(assistantBrandColor, assistantBrandLightColor))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = (icon ?: AssistantIcon.HELP).vector,
                // Decorative: the text next to it says the same thing.
                contentDescription = null,
                tint = assistantOnBrandColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * The user's bubble.
 *
 * **A tap offers to change it.** One word heard or typed wrong used to mean saying the whole sentence
 * again; a long press alone is a gesture somebody has to be told about.
 */
@Composable
private fun UserBubble(
    text: String,
    onEdit: ((String) -> Unit)?,
    onSendAgain: ((String) -> Unit)?,
    canSend: Boolean,
    modifier: Modifier = Modifier
) {
    var isOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(
        topStart = BubbleCorner,
        topEnd = BubbleCorner,
        bottomStart = BubbleCorner,
        bottomEnd = BubbleTail
    )
    val hint = stringResource(R.string.assistant_own_actions)

    Box {
        // Clickable by the modifier, not the surface's own `onClick`: that one makes room for 48 dp
        // around it, and a "Ja" stood further from its answer than a sentence did.
        Surface(
            modifier = modifier
                .clip(shape)
                .then(
                    if (onEdit == null) Modifier
                    else Modifier.clickable(onClickLabel = hint, role = Role.Button) { isOpen = true }
                ),
            shape = shape,
            color = assistantBrandColor
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                // The colour is stated explicitly: the app's text wrapper would otherwise set
                // `onSurface` and write black on the brand green.
                color = assistantOnBrandColor,
                fontSize = 16.sp,
                lineHeight = 22.sp
            )
        }

        if (onEdit == null) return@Box
        val clipboard = LocalClipboard.current
        val scope = rememberCoroutineScope()
        val dismiss = { isOpen = false }

        AssistantMenu(expanded = isOpen, onDismiss = dismiss) {
            AssistantMoreActionsItem(
                text = stringResource(R.string.assistant_action_edit),
                imageVector = Icons.Outlined.Edit,
                dismiss = dismiss,
                onClick = { onEdit(text) }
            )
            if (onSendAgain != null) {
                AssistantMoreActionsItem(
                    text = stringResource(R.string.assistant_action_send_again),
                    imageVector = Icons.Outlined.Refresh,
                    dismiss = dismiss,
                    onClick = { onSendAgain(text) },
                    enabled = canSend
                )
            }
            AssistantMoreActionsItem(
                text = stringResource(R.string.assistant_action_copy_own),
                imageVector = Icons.Outlined.ContentCopy,
                dismiss = dismiss,
                onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(text, text))) } }
            )
        }
    }
}

/** The assistant's answer - with progress, bullet points and summary. */
@Composable
private fun BotBubble(
    message: AssistantMessage,
    onSummaryRowClick: (String) -> Unit,
    onChipClick: (AssistantChip) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(
            topStart = BubbleCorner,
            topEnd = BubbleCorner,
            bottomStart = BubbleTail,
            bottomEnd = BubbleCorner
        ),
        // `surfaceVariant`, not `onPrimaryContainer`. The bubble is a surface, and it was
        // filled with a colour whose role is *content on a container* - it only ever looked
        // right because the host app happens to repurpose that role as a card ground. In any
        // other host the answer bubble came out Material's lilac.
        color = MaterialTheme.colorScheme.surfaceVariant,
        // hairline: the edge of a bubble to read, not of something to tap.
        border = BorderStroke(width = 1.dp, color = assistantBorderColor)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            message.progress?.let { progress ->
                ProgressRow(progress = progress)
                Spacer(modifier = Modifier.height(10.dp))
            }

            Text(
                text = message.text.asString(),
                color = when (message.tone) {
                    AssistantTone.SUCCESS -> assistantStatusPositiveColor
                    AssistantTone.ERROR -> assistantStatusNegativeColor
                    AssistantTone.NEUTRAL, AssistantTone.ANSWER -> MaterialTheme.colorScheme.onSurface
                },
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = if (message.tone == AssistantTone.NEUTRAL) {
                    FontWeight.Normal
                } else {
                    FontWeight.Bold
                }
            )

            if (message.bullets.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))

                message.bullets.forEachIndexed { position, bullet ->
                    if (position > 0) Spacer(modifier = Modifier.height(6.dp))

                    Row(verticalAlignment = Alignment.Top) {
                        // A drawn dot rather than a character: it sits at the same height as the
                        // first line next to it at every font size.
                        Box(
                            modifier = Modifier
                                .padding(top = BulletTopPadding)
                                .size(BulletSize)
                                .clip(CircleShape)
                                .background(assistantBrandColor)
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Text(text = bullet.asString(), lineHeight = 20.sp)
                    }
                }
            }

            message.highlight?.let { highlight ->
                Spacer(modifier = Modifier.height(10.dp))
                AssistantHighlightCard(highlight = highlight)
            }

            // Through the chips of the conversation, not a callback of its own: a tapped row is an
            // "Open" onto its place and "Alle anzeigen" the sheet's chip, and both already do
            // exactly that - with the session checks every chip goes through.
            message.preview?.let { preview ->
                Spacer(modifier = Modifier.height(10.dp))
                AssistantPreviewCard(
                    detail = preview,
                    onOpenRoute = { route ->
                        onChipClick(
                            AssistantChip(
                                id = PREVIEW_ROW_CHIP,
                                label = preview.title,
                                action = AssistantChipAction.OpenTarget(route)
                            )
                        )
                    },
                    onShowAll = {
                        onChipClick(
                            AssistantChip(
                                id = PREVIEW_ALL_CHIP,
                                label = preview.title,
                                action = AssistantChipAction.ShowDetail(preview)
                            )
                        )
                    }
                )
            }

            if (message.summary.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                AssistantSummary(
                    message = message,
                    onRowClick = onSummaryRowClick,
                    onChipClick = onChipClick
                )
            }
        }
    }
}

/**
 * Where in the operation the question stands.
 *
 * A thin bar and one line of text. Both together, because the bar alone does not name the number
 * and the number alone does not show the share.
 */
@Composable
private fun ProgressRow(progress: AssistantProgress) {
    val fraction by animateFloatAsState(
        targetValue = progress.fraction,
        animationSpec = tween(durationMillis = PROGRESS_MILLIS),
        label = PROGRESS_LABEL
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.assistant_progress, progress.current, progress.total),
            color = assistantTextSecondaryColor,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(5.dp))

        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(ProgressHeight)
                .clip(CircleShape),
            color = assistantBrandColor,
            trackColor = assistantBackgroundColor,
            // Without the gap and the end cap, two of seven looks like a fault.
            gapSize = 0.dp,
            drawStopIndicator = {}
        )
    }
}

/**
 * What is about to be sent, before it is sent.
 *
 * **Why a card and not a list.** This is the last moment before something leaves the app - a
 * booking, a leave request. A list of values under a sentence reads like a recap; a bordered card
 * with a name, a state and its own send button reads like a document waiting for a signature. The
 * second is what the moment actually is.
 *
 * **Why the buttons stand inside it.** What is being confirmed and the confirming belong within one
 * border. Under the message they were two of five chips in a row, and the one that sent looked like
 * the one that asked something else.
 *
 * **Why the lines stay tappable.** Whoever mistyped one digit answers that one question again, not
 * all seven. The pencil at the edge is the only hint, deliberately quiet: whoever only reads should
 * not be nudged into changing something.
 *
 * Without [AssistantMessage.summaryTitle] the plain list is drawn - that is the "I have already
 * taken this from your sentence" message, which is a note and not a document.
 */
@Composable
private fun AssistantSummary(
    message: AssistantMessage,
    onRowClick: (String) -> Unit,
    onChipClick: (AssistantChip) -> Unit
) {
    val changeLabel = stringResource(R.string.assistant_action_change)
    val isCard = message.summaryTitle != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (isCard) {
                    // hairline: the edge of a summary to read; its rows are what is tapped.
                    Modifier.border(1.dp, assistantBorderColor, RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .background(assistantBackgroundColor)
            .padding(vertical = if (isCard) 0.dp else 4.dp)
    ) {
        message.summaryTitle?.let { title ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                message.summaryIcon?.let { icon ->
                    Icon(
                        imageVector = icon.vector,
                        // Decorative: the name beside it says what this is.
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = assistantBrandColor
                    )
                }

                Text(
                    text = title.asString(),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = if (message.summaryIcon != null) 8.dp else 0.dp),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                // "Entwurf" is only true while the card waits for its OK. Above "Arbeitszeit wurde
                // gespeichert." it said the opposite of the line under it.
                message.summaryBadge?.takeUnless { message.isSettled }?.let { badge ->
                    Text(
                        text = badge.asString(),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(assistantSoftBrandColor)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        color = assistantHeadingColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            HorizontalDivider(color = assistantBorderColor)
        }

        // A settled summary is a record: nothing in it can be asked again.
        val hasPencils = !message.isSettled && message.summary.any { it.slot != null }
        message.summary.forEach { row ->
            AssistantSummaryRow(
                label = row.label.asString(),
                value = row.value.asString(),
                slot = row.slot.takeUnless { message.isSettled },
                keepsPencilColumn = hasPencils,
                changeLabel = changeLabel,
                onRowClick = onRowClick
            )
        }

        // Buttons and footnote promise something that can still be sent; once the operation is
        // over they are gone instead of greyed out - a card with a dead "Beantragen" in it reads as
        // a request that failed.
        if (message.isSettled) {
            Spacer(modifier = Modifier.height(4.dp))
            return@Column
        }
        if (message.summaryConfirm == null && message.summaryCancel == null) return@Column

        // **One under the other where it is narrow, side by side where there is room.** Side by
        // side in a telephone's card, "Abbrechen" and "+ Beantragen" broke into a ragged stack at
        // the right edge; stacked across a landscape screen, each became a bar as wide as the
        // window. Below [SIDE_BY_SIDE_WIDTH] they stand one under the other, the confirming one
        // first; above it they share the row, the confirming one at the end, where reading ends.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 6.dp)
        ) {
            val confirm: @Composable (Modifier) -> Unit = { modifier ->
                message.summaryConfirm?.let { chip ->
                    Button(
                        onClick = { onChipClick(chip) },
                        // As tall as the button beside it - see [AssistantOutlinedButton].
                        modifier = modifier.defaultMinSize(minHeight = AssistantButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = assistantBrandColor),
                        contentPadding = AssistantButtonPadding
                    ) {
                        // The colour written out: the module's `Text` defaults to `onSurface`.
                        AssistantButtonContent(
                            text = chip.label.asString(),
                            imageVector = Icons.Outlined.Add,
                            color = assistantOnBrandColor
                        )
                    }
                }
            }
            val cancel: @Composable (Modifier) -> Unit = { modifier ->
                message.summaryCancel?.let { chip ->
                    AssistantOutlinedButton(
                        text = chip.label.asString(),
                        onClick = { onChipClick(chip) },
                        modifier = modifier
                    )
                }
            }

            if (maxWidth >= SIDE_BY_SIDE_WIDTH) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    cancel(Modifier.widthIn(min = SIDE_BY_SIDE_BUTTON))
                    confirm(Modifier.widthIn(min = SIDE_BY_SIDE_BUTTON))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    confirm(Modifier.fillMaxWidth())
                    cancel(Modifier.fillMaxWidth())
                }
            }
        }

        message.summaryFootnote?.let { note ->
            Text(
                text = note.asString(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                color = assistantTextSecondaryColor,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * One line of the summary: what it is called and what it says.
 *
 * **Two shapes, and the width decides which.** A date, a time, a cost unit - those belong beside
 * their label, as in a form: seven of them stacked would take twice the height and the eye would
 * have to find the value again on every line. But a flow may put a whole sentence in a value, and a
 * sentence squeezed beside its label and set flush right is not a form entry any more; it is a
 * paragraph pretending to be one. Those get the line to themselves, under their label and read
 * from the left like the sentence they are.
 *
 * Both texts are measured against the real width of the card: side by side only when each fits on
 * one line. Counting characters guessed at it - with a fixed third for the label, "Pause in Minuten"
 * broke beside a lone "0" and "Kostenträger" lost its last letter to a second line beside
 * "4711 · LTE-Ausbau Nord".
 *
 * **Why the whole line is tappable.** Whoever mistyped one digit answers that one question again,
 * not all seven. The pencil is the only hint of it, deliberately quiet: whoever is only reading
 * should not be nudged into changing something.
 *
 * @param keepsPencilColumn Another line of the card has a pencil. A line without one then leaves
 * its place empty, so the values end in one column - "210 · Montage" stood further right than every
 * other value.
 */
@Composable
private fun AssistantSummaryRow(
    label: String,
    value: String,
    slot: String?,
    keepsPencilColumn: Boolean,
    changeLabel: String,
    onRowClick: (String) -> Unit
) {
    val container = Modifier
        .fillMaxWidth()
        .then(
            if (slot != null) {
                Modifier
                    .clickable(role = Role.Button) { onRowClick(slot) }
                    .semantics {
                        contentDescription = "$changeLabel: $label, $value"
                    }
            } else {
                Modifier
            }
        )
        .padding(horizontal = 12.dp, vertical = 9.dp)

    val pencil: @Composable () -> Unit = {
        if (slot == null) {
            if (keepsPencilColumn) Spacer(modifier = Modifier.width(PencilWidth))
        } else {
            Icon(
                imageVector = Icons.Outlined.Edit,
                // The line carries the label; the icon is its hint.
                contentDescription = null,
                tint = assistantTextSecondaryColor,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(15.dp)
            )
        }
    }

    val labelStyle = TextStyle(fontSize = 14.sp, lineHeight = 18.sp)
    val valueStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(modifier = container) {
        val reserved = with(LocalDensity.current) {
            (LabelValueGap + if (slot != null || keepsPencilColumn) PencilWidth else 0.dp).roundToPx()
        }
        val stacked = remember(label, value, constraints.maxWidth, reserved) {
            val labelWidth = measurer.measure(label, labelStyle, maxLines = 1).size.width
            val valueWidth = measurer.measure(value, valueStyle, maxLines = 1).size.width
            labelWidth + valueWidth + reserved > constraints.maxWidth
        }

        if (stacked) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        modifier = Modifier.weight(1f),
                        color = assistantTextSecondaryColor,
                        style = labelStyle
                    )
                    pencil()
                }

                Text(
                    text = value,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    style = valueStyle
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    color = assistantTextSecondaryColor,
                    style = labelStyle,
                    maxLines = 1
                )

                Text(
                    text = value,
                    modifier = Modifier.padding(start = LabelValueGap),
                    style = valueStyle,
                    maxLines = 1,
                    textAlign = TextAlign.End
                )

                pencil()
            }
        }
    }
}

/**
 * The suggestions under a message.
 *
 * A [FlowRow] and not a horizontal list: suggestions have different lengths, and whoever has to
 * swipe to see the last one does not see it.
 *
 * **One colour leads.** "Open" and "Send" carry the brand green, everything else stays quietly
 * outlined. Of five suggestions one is the one that is meant, and it should be findable without
 * reading.
 *
 * @param isSettled The operation is over: its step buttons stand greyed out and do nothing. The
 * harmless ones - open, show, ask - keep working, they never belonged to a step.
 */
@Composable
fun AssistantChipsRow(
    chips: List<AssistantChip>,
    onChipClick: (AssistantChip) -> Unit,
    modifier: Modifier = Modifier,
    isSettled: Boolean = false
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // No extra space between the lines: each chip already keeps the 48 dp touch height around
        // its 37 dp face, and on top of that the lines stood 23 dp apart against 8 dp between two
        // chips side by side.
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // A chip that claims the lead takes it from every other one (see AssistantChip.leads).
        val isClaimed = chips.any { it.leads == true }

        chips.forEach { chip ->
            // "Ja, machen" says yes just like "Senden" does; drawn plain it looked no different from
            // "Abbrechen" beside it. "Öffnen" after a saved operation leads
            // too: onto the booking just created it stood plain, where the same word after a
            // vacation request was green.
            val isDead = isSettled && chip.action.isStepBound
            val isLeading = !isDead && (chip.leads ?: (!isClaimed && (
                    chip.action is AssistantChipAction.Confirm ||
                            chip.action is AssistantChipAction.RunSkill ||
                            chip.action is AssistantChipAction.OpenSkill ||
                            chip.action is AssistantChipAction.OpenTarget
                    )))

            Surface(
                onClick = { onChipClick(chip) },
                enabled = !isDead,
                shape = CircleShape,
                color = when {
                    isLeading -> assistantBrandColor
                    isDead -> Color.Transparent
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                // A chip to tap: the frame of a control, not the hairline.
                border = if (isLeading) null else BorderStroke(1.dp, assistantControlBorderColor)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    chip.icon?.let { icon ->
                        Icon(
                            imageVector = icon.vector,
                            contentDescription = null,
                            modifier = Modifier.size(ChipIconSize),
                            tint = when {
                                isLeading -> assistantOnBrandColor
                                isDead -> assistantTextSecondaryColor
                                else -> assistantBrandColor
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    Text(
                        text = chip.label.asString(),
                        color = when {
                            isLeading -> assistantOnBrandColor
                            isDead -> assistantTextSecondaryColor
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        fontSize = 14.sp,
                        fontWeight = if (isLeading) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

/**
 * The line across the conversation where an operation ended.
 *
 * Dashed, because it is a break and not a border: the conversation goes on below it, the operation
 * above it does not. The label sits in the middle so it reads as a heading of what follows rather
 * than as one more message.
 */
@Composable
private fun AssistantDivider(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DashedLine(modifier = Modifier.weight(1f))
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp),
            color = assistantTextSecondaryColor,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 2,
            textAlign = TextAlign.Center
        )
        DashedLine(modifier = Modifier.weight(1f))
    }
}

/** One half of [AssistantDivider]. */
@Composable
private fun DashedLine(modifier: Modifier) {
    val color = assistantBorderColor
    Canvas(modifier = modifier.height(1.dp)) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH.toPx(), DASH.toPx()))
        )
    }
}

/** Length of one dash of [DashedLine], and of the gap after it. */
private val DASH = 4.dp

private val ProgressHeight = 4.dp
private val ChipIconSize = 16.dp
private val BulletSize = 5.dp

/** This far below the top edge sits the middle of the first line of text. */
private val BulletTopPadding = 7.dp

private const val PROGRESS_MILLIS = 420
private const val PROGRESS_LABEL = "assistant-progress"

@AssistantItemPreviews
@Composable
private fun AssistantMessageItemPreview() {
    AssistantTheme {
        Column(
            modifier = Modifier
                .background(assistantBackgroundColor)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AssistantMessageItem(
                message = AssistantMessage(
                    id = 0,
                    role = AssistantRole.USER,
                    text = UiText.DynamicString("Trag mir morgen um 9 einen Termin ein")
                ),
                isGrouped = false,
                onChipClick = {},
                onSummaryRowClick = {}
            )
            AssistantMessageItem(
                message = AssistantMessage(
                    id = 1,
                    role = AssistantRole.BOT,
                    text = UiText.DynamicString("Wie lange dauert der Termin?"),
                    icon = AssistantPreviewIcons.CLOCK,
                    progress = AssistantProgress(current = 4, total = 7),
                    summary = listOf(
                        AssistantSummaryRow(
                            label = UiText.DynamicString("Datum"),
                            value = UiText.DynamicString("08.09.2026"),
                            slot = "date"
                        )
                    ),
                    chips = listOf(
                        AssistantChip(
                            id = "pick",
                            label = UiText.DynamicString("Auswählen"),
                            action = AssistantChipAction.OpenPicker
                        )
                    )
                ),
                isGrouped = false,
                onChipClick = {},
                onSummaryRowClick = {}
            )
        }
    }
}

/**
 * "Nicht gemeint?" - the way out of a sentence that was taken for something else.
 *
 * **Not a rating.** One needs somewhere to go, and an assistant that collects them without acting on
 * them is asking a question it has no intention of answering. This one asks what was meant instead,
 * does that, and knows it the next time (see `AssistantLessons`).
 */
@Composable
private fun AssistantNotMeantButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 32.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.ThumbDownOffAlt,
            // The words beside it say it.
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = assistantTextSecondaryColor
        )
        Text(
            text = stringResource(R.string.assistant_not_meant),
            modifier = Modifier.padding(start = 6.dp),
            color = assistantTextSecondaryColor,
            fontSize = 12.sp
        )
    }
}

/**
 * Taking an answer with you: it goes into a message, a form, a note.
 *
 * The confirmation is the icon itself: it turns into a tick for a moment. A snackbar over the
 * conversation would cover the very answer that was just copied.
 */
@Composable
private fun AssistantCopyButton(text: String) {
    // `LocalClipboard`, not `LocalClipboardManager`: writing to the clipboard is a suspending call
    // on the newer API, because on some platforms it crosses a process boundary.
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(text) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (!copied) return@LaunchedEffect
        delay(COPIED_MILLIS.milliseconds)
        copied = false
    }

    val copyText = stringResource(
        if (copied) R.string.assistant_copied else R.string.assistant_action_copy
    )
    AssistantTooltip(text = copyText) {
        IconButton(
            onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(text, text)))
                }
                copied = true
            },
            shapes = assistantIconButtonShapes(),
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = if (copied) {
                    Icons.Outlined.Check
                } else {
                    Icons.Outlined.ContentCopy
                },
                // Click target without text: it has to be labelled.
                contentDescription = copyText,
                modifier = Modifier.size(16.dp),
                tint = if (copied) assistantBrandColor else assistantTextSecondaryColor
            )
        }
    }
}

/** How long the tick stands instead of the copy icon. */
private const val COPIED_MILLIS = 1_600L

/** The edge of the calendar leaf in a highlight - square, whatever stands on it. */
private val LEAF_SIZE = 58.dp

/** The least room between a summary label and its value when both stand on one line. */
private val LabelValueGap = 12.dp

/** The pencil of a changeable summary line: its gap and its size (see [AssistantSummaryRow]). */
private val PencilWidth = 21.dp

/** From this width the two buttons of a summary share a row (see the summary card). */
private val SIDE_BY_SIDE_WIDTH = 440.dp

/** How wide each of them is at least when they do. */
private val SIDE_BY_SIDE_BUTTON = 160.dp

/** What still fits the square leaf: a day of the month, at most a short number. */
private const val LEAF_CHARACTERS = 3

/**
 * The one value an answer is about, set apart from the sentence that explains it.
 *
 * **Why the value is split off.** "Der nächste Feiertag ist der Tag der Deutschen Einheit. Er
 * fällt dieses Jahr auf einen Samstag." carries one fact - a date - inside two clauses. Read on a
 * building site between two jobs, the date is what is wanted; the sentence is the part that can
 * wait. So the date stands beside the sentence, not inside it.
 *
 * **Why a block and not a line.** A caption over a large number is read as a date before it is read
 * at all - that is what a calendar leaf looks like. Where there is no date the same block carries a
 * plain number, and the caption is simply left out.
 */
@Composable
private fun AssistantHighlightCard(highlight: AssistantHighlight) {
    val lead = highlight.lead.asString()

    // No indent of its own: the card stands inside the bubble, flush with the sentence above it.
    // The avatar's width it still carried pushed it half a bubble to the right.
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            // A ground of its own, not the bubble's. With only a border the card stood in the same
            // grey as the sentence above it, and a card that shares its background with what it
            // sits on is a rectangle, not a card - the one fact the answer is about needs to lift
            // off the page.
            .background(assistantSheetBackgroundColor)
            // hairline: a card to read, standing off the bubble by its own ground.
            .border(1.dp, assistantBorderColor, RoundedCornerShape(14.dp))
            .padding(6.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        if (lead.length <= LEAF_CHARACTERS) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistantHighlightLeaf(highlight, lead)
                AssistantHighlightText(
                    highlight = highlight,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(start = 12.dp, end = 8.dp)
                )
            }
        } else {
            // **A value longer than a day stands above its name.** Squeezed into the square leaf,
            // "12h 34min" broke after "12h 3"; given the width it needed, it pushed the name
            // beside it to "Überstundenk-onto". A balance is read like a figure on a dashboard:
            // the number first, what it is underneath.
            Column {
                Text(
                    text = lead,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(assistantSoftBrandColor)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    color = assistantHeadingColor,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    // "≈ 12.345,68 Quadratkilometer" is one line on a small phone too.
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 22.sp, stepSize = 2.sp)
                )
                AssistantHighlightText(
                    highlight = highlight,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp, end = 8.dp, bottom = 4.dp)
                )
            }
        }
    }
}

/**
 * The calendar leaf: month over day, square whatever the month.
 *
 * Padding alone made it as wide as its widest line, so "OKT. 3" came out a squat rectangle and "3"
 * alone would have come out a narrow one - the same block in two shapes depending on the month.
 */
@Composable
private fun AssistantHighlightLeaf(highlight: AssistantHighlight, lead: String) {
    Column(
        modifier = Modifier
            .size(LEAF_SIZE)
            .clip(RoundedCornerShape(10.dp))
            .background(assistantSoftBrandColor),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // One line, shrunk to fit: the leaf is square, and a caption longer than a month
        // ("Krankmeldungen", "Wykorzystane") otherwise broke in the middle of the word.
        highlight.caption?.let { caption ->
            Text(
                text = caption.asString(),
                color = assistantHeadingColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 4.dp),
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 6.sp,
                    maxFontSize = 10.sp,
                    stepSize = 2.sp
                )
            )
        }
        Text(
            text = lead,
            color = assistantHeadingColor,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** What the highlighted value is - its name, and a line on it where there is one. */
@Composable
private fun AssistantHighlightText(highlight: AssistantHighlight, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(
            text = highlight.title.asString(),
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold
        )
        highlight.subtitle?.let { subtitle ->
            Text(
                text = subtitle.asString(),
                modifier = Modifier.padding(top = 1.dp),
                color = assistantTextSecondaryColor,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
    }
}