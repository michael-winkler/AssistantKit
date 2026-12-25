package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantConversation
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.assistantDayBucket
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantColumnGap
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantControlBorderColor
import com.nmd.assistantkit.ui.assistantHeadingColor
import com.nmd.assistantkit.ui.assistantIconTintColor
import com.nmd.assistantkit.ui.assistantOnSoftBrandColor
import com.nmd.assistantkit.ui.assistantSoftBrandColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantSuggestion

/**
 * The assistant's welcome pane.
 *
 * **Why not an empty list.** Before the first sentence there is no conversation but an open
 * question: what can this thing do? An empty screen with a blinking cursor does not answer it. So
 * the pane answers it several times over, in the order somebody actually needs it:
 *
 * 1. **What you often ask around this time** - for whoever has such habits, the question is one tap away
 *    before it is thought of.
 * 2. **Carry on** - what was asked last, to be read again or gone on with.
 * 3. **For example, ask** - two sentences to tap, so that "you can just type" stops being an empty
 *    invitation and becomes something with a shape. Nobody with habits needs that any more.
 * 4. **All functions** - the whole catalogue, filed by subject and filterable.
 *
 * **The mark at the top** carries the app's own abilities around it and breathes (see
 * [AssistantHero]). It is the only movement at rest and makes the screen a place where something
 * can happen - without blinking or jumping.
 *
 * @param suggestions What the assistant offers before anything has been typed.
 * @param recent The last conversations; the first two are offered to carry on with.
 * @param examples Sentences to tap. Empty leaves the block out.
 * @param functions The whole catalogue, grouped by subject.
 * @param selectedFilter The active category filter; `null` shows everything.
 * @param userName The first name the greeting addresses; empty greets without one.
 * @param usual What this person usually asks at this time, to be asked again. Empty leaves the block out.
 */
@Composable
fun AssistantWelcome(
    suggestions: List<AssistantSuggestion>,
    recent: List<AssistantConversation>,
    examples: List<AssistantSuggestion>,
    functions: List<AssistantFunctionGroup>,
    selectedFilter: String?,
    onSuggestionClick: (AssistantSuggestion) -> Unit,
    onRecentClick: (Long) -> Unit,
    onShowHistory: () -> Unit,
    onSelectFilter: (String?) -> Unit,
    modifier: Modifier = Modifier,
    userName: String = "",
    twoColumn: Boolean = false,
    usual: List<AssistantConversation> = emptyList(),
    onUsualClick: (AssistantConversation) -> Unit = {}
) {
    // **Two columns where the app takes two** (see `isAssistantTwoColumn`): the greeting and what
    // to ask on the left, the whole catalogue on the right - as a page of the app puts its side
    // column beside the main one. In one column the catalogue follows under the examples, as before.
    val lead: @Composable () -> Unit = {

        // The opening suggestions first, then the whole catalogue - and everywhere only the first
        // icon of its kind. Before, the first four suggestions were simply taken, and when those
        // share a symbol (three working-time skills do), the same icon circled four times: the ring
        // is meant to show what the app can do, not how often it can do it.
        val heroIcons = remember(suggestions, functions) {
            (suggestions.map { it.icon } + functions.flatMap { group -> group.entries.map { it.icon } })
                .distinct()
                .take(ORBIT_COUNT)
        }

        // **Smaller when the screen is lying down.** The mark is 176dp tall, and a phone in
        // landscape has barely twice that between the bar and the input row - at full size it took
        // the whole pane and the greeting underneath was the only other thing that fitted. It is
        // scaled on the drawing layer and the box around it reserves exactly the scaled height, so
        // nothing below it moves and the mark keeps every proportion it was drawn with.
        // From the window, not from `Configuration`: the latter is the device's idea of the screen
        // and does not follow a resized or split window.
        val density = LocalDensity.current
        val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
        val compact = windowHeight < COMPACT_HEIGHT
        val heroScale = if (compact) COMPACT_HERO_SCALE else 1f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AssistantHeroSize * heroScale),
            contentAlignment = Alignment.Center
        ) {
            AssistantHero(
                icons = heroIcons.map { it.vector },
                modifier = Modifier.graphicsLayer {
                    scaleX = heroScale
                    scaleY = heroScale
                }
            )
        }

        Text(
            text = if (userName.isEmpty()) {
                stringResource(R.string.assistant_welcome_greeting)
            } else {
                stringResource(R.string.assistant_welcome_greeting_name, userName)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.assistant_welcome_lead),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            color = assistantTextSecondaryColor,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center
        )

        if (usual.isNotEmpty()) {
            Spacer(modifier = Modifier.height(26.dp))

            SectionHeader(title = stringResource(R.string.assistant_section_usual))

            usual.forEach { before ->
                ExampleRow(
                    text = before.title.asString(),
                    icon = before.icon?.vector ?: Icons.Outlined.Schedule,
                    onClick = { onUsualClick(before) }
                )
            }
        }

        // What stands above to be asked again need not stand there twice.
        val others = recent.filterNot { talk -> usual.any { it.question == talk.question } }
        if (others.isNotEmpty()) {
            // The rows above end with a gap of their own.
            Spacer(modifier = Modifier.height(if (usual.isEmpty()) 26.dp else 18.dp))

            SectionHeader(
                title = stringResource(R.string.assistant_section_continue),
                actionLabel = stringResource(R.string.assistant_action_history),
                onAction = onShowHistory
            )

            // Two at most, side by side. A third would push the functions below the fold, and
            // whatever was asked three conversations ago is what the history is for.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                others.take(RECENT_COUNT).forEach { conversation ->
                    RecentCard(
                        conversation = conversation,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onRecentClick(conversation.id) }
                    )
                }

                // An odd number would otherwise stretch the single card across the full width and
                // make one conversation look like a headline.
                repeat(RECENT_COUNT - others.size.coerceAtMost(RECENT_COUNT)) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        if (examples.isNotEmpty() && usual.isEmpty()) {
            Spacer(modifier = Modifier.height(26.dp))

            SectionHeader(title = stringResource(R.string.assistant_section_examples))

            examples.take(EXAMPLE_COUNT).forEach { example ->
                // The question as it stands here is the one that is asked - see
                // AssistantSuggestion.
                val said = example.title.asString()

                ExampleRow(
                    text = said,
                    icon = Icons.Outlined.AutoAwesome,
                    onClick = { onSuggestionClick(example.copy(query = said)) }
                )
            }
        }

    }

    // [beside]: the catalogue opens its own column and keeps no air above its heading.
    val catalogue: @Composable (beside: Boolean) -> Unit = { beside ->
        if (functions.isNotEmpty()) {
            if (!beside) Spacer(modifier = Modifier.height(26.dp))

            SectionHeader(
                title = stringResource(R.string.assistant_section_functions),
                trailing = functions.sumOf { it.entries.size }.toString()
            )

            AssistantFunctionList(
                groups = functions,
                selectedKey = selectedFilter,
                onSelectFilter = onSelectFilter,
                onSelect = onSuggestionClick,
                allLabel = stringResource(R.string.assistant_category_all)
            )
        }
    }

    if (twoColumn) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AssistantColumnGap),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) { lead() }
            Column(modifier = Modifier.weight(1f)) { catalogue(true) }
        }
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            lead()
            catalogue(false)
        }
    }
}

/**
 * The heading of a block.
 *
 * @param actionLabel A way on, on the right - "Verlauf" beside the two conversations offered here.
 * @param trailing A plain number instead of an action, for a block that only says how much there is.
 */
@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    trailing: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = assistantTextSecondaryColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )

        when {
            // A target one can hit, not small writing: 13 sp with two pixels of air around it is
            // about 20 dp tall and thereby below anything a thumb hits reliably. The ground of its
            // own also says that it is something to tap at all.
            actionLabel != null && onAction != null -> Row(
                modifier = Modifier
                    .heightIn(min = ACTION_HEIGHT)
                    .clip(RoundedCornerShape(ACTION_HEIGHT / 2))
                    .background(assistantSoftBrandColor)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = actionLabel,
                    color = assistantHeadingColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    // The text beside it already says where this leads.
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = assistantOnSoftBrandColor
                )
            }

            trailing != null -> Text(
                text = trailing,
                color = assistantTextSecondaryColor,
                fontSize = 14.sp
            )
        }
    }
}

/**
 * One conversation to carry on with.
 *
 * It shows what was **asked**, not what was answered: the question is what the user recognises -
 * they wrote it - while the answer is what they have already read.
 *
 * **Above it stands when.** It used to be the question a second time, in grey and cut off after
 * one line, so the card said the same thing twice and neither line said which of two similar
 * conversations this was. Two cards stand next to each other here; the day and the time are what
 * tells them apart.
 */
@Composable
private fun RecentCard(
    conversation: AssistantConversation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            // A card one opens: the frame of a control, not the hairline.
            .border(1.dp, assistantControlBorderColor, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The subject's symbol, as in the history - the bubble only where there is none.
            Icon(
                imageVector = conversation.icon?.vector
                    ?: Icons.AutoMirrored.Outlined.Chat,
                // Decorative: the question below carries the content.
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = assistantTextSecondaryColor
            )
            Text(
                text = listOfNotNull(
                    assistantDayBucket(conversation.changedAt).labelRes()?.let { stringResource(it) },
                    momentOf(conversation.changedAt)
                ).joinToString(WHEN_SEPARATOR),
                modifier = Modifier.padding(start = 6.dp),
                color = assistantTextSecondaryColor,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = conversation.title.asString(),
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            color = assistantIconTintColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Between the day and the time of day. */
private const val WHEN_SEPARATOR = ", "

/**
 * A sentence to tap - the same as having typed it.
 *
 * **Shaped like the user's own question.** Outlined on the page ground, the examples read as empty
 * input fields. Now they carry the bubble of a sent question -
 * tail at the bottom end - on the quiet soft ground, with the send mark at the end: this is a
 * sentence you could say, and tapping it says it. No border and no strong colour, so the block
 * stands apart without shouting over the greeting above it.
 */
@Composable
private fun ExampleRow(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(
        topStart = BubbleCorner,
        topEnd = BubbleCorner,
        bottomStart = BubbleCorner,
        bottomEnd = BubbleTail
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(shape)
            .background(assistantSoftBrandColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            // Decorative: the sentence beside it is the whole content.
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = assistantBrandColor
        )
        Text(
            text = text,
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 10.dp),
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = assistantIconTintColor
        )
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.Send,
            // Decorative as well: the row is the button and the sentence its label.
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = assistantOnSoftBrandColor
        )
    }
}

/** The height of a section's action - a target a thumb hits without aiming. */
private val ACTION_HEIGHT = 36.dp

/** Below this window height the pane is on a screen lying down and the mark makes room. */
private val COMPACT_HEIGHT = 480.dp

/** How much of itself the mark keeps there. Small enough to leave a pane, large enough to read. */
private const val COMPACT_HERO_SCALE = 0.62f

/** How many conversations are offered to carry on with. */
private const val RECENT_COUNT = 2

/** How many example sentences stand there. */
private const val EXAMPLE_COUNT = 2

@AssistantItemPreviews
@Composable
private fun AssistantWelcomePreview() {
    AssistantTheme {
        AssistantWelcome(
            suggestions = listOf(
                AssistantSuggestion(
                    skillId = "preview_event",
                    title = UiText.DynamicString("Termin eintragen"),
                    description = UiText.DynamicString("Legt einen neuen Termin an."),
                    icon = AssistantPreviewIcons.CLOCK
                ),
                AssistantSuggestion(
                    skillId = "preview_open",
                    title = UiText.DynamicString("Offene Aufgaben"),
                    description = UiText.DynamicString("Was noch zu tun ist."),
                    icon = AssistantPreviewIcons.SUN
                ),
                AssistantSuggestion(
                    skillId = "preview_notes",
                    title = UiText.DynamicString("Notizen"),
                    description = UiText.DynamicString("Deine Notizen."),
                    icon = AssistantPreviewIcons.FOLDER
                ),
                AssistantSuggestion(
                    skillId = "preview_next",
                    title = UiText.DynamicString("Nächster Termin"),
                    description = UiText.DynamicString("In deinem Kalender."),
                    icon = AssistantPreviewIcons.EVENT
                )
            ),
            recent = listOf(
                AssistantConversation(
                    id = 1,
                    title = UiText.DynamicString("Termin für heute eintragen"),
                    lines = emptyList()
                ),
                AssistantConversation(
                    id = 2,
                    title = UiText.DynamicString("Offene Aufgaben abgefragt"),
                    lines = emptyList()
                )
            ),
            examples = listOf(
                AssistantSuggestion(
                    skillId = "preview_open",
                    title = UiText.DynamicString("Wie viele Aufgaben sind noch offen?"),
                    description = UiText.DynamicString(""),
                    icon = AssistantPreviewIcons.SUN
                ),
                AssistantSuggestion(
                    skillId = "next_public_holiday",
                    title = UiText.DynamicString("Wann ist mein nächster Termin?"),
                    description = UiText.DynamicString(""),
                    icon = AssistantPreviewIcons.EVENT
                )
            ),
            functions = listOf(
                AssistantFunctionGroup(
                    key = "preview_events",
                    title = UiText.DynamicString("Termine"),
                    entries = listOf(
                        AssistantSuggestion(
                            skillId = "toggle",
                            title = UiText.DynamicString("Ansehen oder verschieben"),
                            description = UiText.DynamicString("Nächster Termin"),
                            icon = AssistantPreviewIcons.CLOCK
                        )
                    )
                )
            ),
            selectedFilter = null,
            onSuggestionClick = {},
            onRecentClick = {},
            onShowHistory = {},
            onSelectFilter = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}