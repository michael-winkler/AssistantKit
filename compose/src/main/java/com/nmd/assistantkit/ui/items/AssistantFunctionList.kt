package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantContentInset
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantRowTileCorner
import com.nmd.assistantkit.ui.AssistantRowTileIconSize
import com.nmd.assistantkit.ui.AssistantRowTileSize
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBorderColor
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantCardBackgroundColor
import com.nmd.assistantkit.ui.assistantChevronColor
import com.nmd.assistantkit.ui.assistantControlBorderColor
import com.nmd.assistantkit.ui.assistantHeadingColor
import com.nmd.assistantkit.ui.assistantIconTintColor
import com.nmd.assistantkit.ui.assistantOnBrandColor
import com.nmd.assistantkit.ui.assistantOnSoftBrandColor
import com.nmd.assistantkit.ui.assistantSoftBrandColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantSuggestion

/**
 * One block of the function list - everything filed under one category.
 *
 * @property key What the filter chips compare by. The label alone would collapse two categories
 * that happen to read the same in one language and not in another.
 * @property title The name of the category.
 * @property entries What is in it.
 */
data class AssistantFunctionGroup(
    val key: String,
    val title: UiText,
    val entries: List<AssistantSuggestion> = emptyList()
)

/**
 * Every function the assistant has, grouped and filterable.
 *
 * **Why grouped by subject and not by what it does.** A first version sorted these into "I do this
 * for you" / "I show you this" / "I take you there". That is the honest distinction from the
 * assistant's side - and the wrong one from the user's: somebody looking for the holiday request
 * is thinking "holiday", not "is this carried out or opened". Filing by subject puts everything
 * about one topic in one place, and the chip row lets a user cut the list down to the topic they
 * came for.
 *
 * **Why the whole list is offered at all.** Six cards fit on a welcome pane before people stop
 * reading; the catalogue has five times that. Without this list, everything past the sixth would
 * only be found by guessing the right word.
 *
 * **Why it looks exactly like a list of the app.** The assistant is a module of its own, and it was
 * built with a language of its own: a flat list under small grey headings, rows a third smaller
 * than the app's. Nothing about it was wrong, and all of it was different - and a user does not
 * care which module a screen comes out of. A green heading over a white card with rows of 68 dp is
 * what every other list of this app looks like, and this one now does too.
 *
 * @param groups The blocks, in the order they should stand.
 * @param selectedKey The active filter; `null` shows everything.
 * @param onSelectFilter A tapped chip.
 * @param onSelect A tapped function - the same as having typed it.
 */
@Composable
fun AssistantFunctionList(
    groups: List<AssistantFunctionGroup>,
    selectedKey: String?,
    onSelectFilter: (String?) -> Unit,
    onSelect: (AssistantSuggestion) -> Unit,
    modifier: Modifier = Modifier,
    allLabel: String
) {
    val shown = groups.filter { selectedKey == null || it.key == selectedKey }

    Column(modifier = modifier.fillMaxWidth()) {
        // The chips scroll sideways rather than wrapping onto a second line: a filter row that
        // grows downwards pushes the list it filters off the screen.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // The row reaches through the page margin to the edge of the screen, and carries
                // the margin inside instead: the first chip still starts flush with the text, but
                // the ones that scroll are no longer cut off mid-pill a margin short of the edge.
                .layout { measurable, constraints ->
                    val bleed = AssistantContentInset.roundToPx()
                    val placeable = measurable.measure(constraints.offset(horizontal = bleed * 2))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
                }
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = AssistantContentInset),
            horizontalArrangement = Arrangement.spacedBy(ChipSpacing)
        ) {
            AssistantFilterChip(
                text = allLabel,
                selected = selectedKey == null,
                onClick = { onSelectFilter(null) }
            )
            groups.forEach { group ->
                AssistantFilterChip(
                    text = group.title.asString(),
                    selected = selectedKey == group.key,
                    onClick = { onSelectFilter(group.key) }
                )
            }
        }

        shown.forEach { group ->
            if (group.entries.isEmpty()) return@forEach

            // The heading of a block, as on every page of the app: small, half bold, in the brand
            // colour, and it keeps its own air to what stands above it. Chosen alone, the block is
            // named by the filled chip right over it.
            if (selectedKey == null) {
                Text(
                    text = group.title.asString(),
                    modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 6.dp),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = assistantHeadingColor
                )
            } else {
                Spacer(modifier = Modifier.height(16.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CardCorner))
                    .background(assistantCardBackgroundColor)
            ) {
                group.entries.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = AssistantFunctionDividerInset),
                            color = assistantBorderColor
                        )
                    }

                    AssistantFunctionRow(
                        suggestion = entry,
                        onClick = { onSelect(entry) }
                    )
                }
            }
        }
    }
}

/**
 * One function: tile, name, and one line saying what it does.
 *
 * Also the row of the capabilities sheet, which lists the same functions: it had a row of its
 * own with a regular title, a smaller line and a smaller arrow.
 */
@Composable
internal fun AssistantFunctionRow(
    suggestion: AssistantSuggestion,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = RowMinHeight)
            .padding(horizontal = RowPaddingHorizontal, vertical = RowPaddingVertical),
        horizontalArrangement = Arrangement.spacedBy(RowSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(AssistantRowTileSize)
                .clip(AssistantRowTileCorner)
                .background(assistantSoftBrandColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = suggestion.icon.vector,
                // Decorative: the name beside it says what this is.
                contentDescription = null,
                modifier = Modifier.size(AssistantRowTileIconSize),
                tint = assistantOnSoftBrandColor
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = suggestion.title.asString(),
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = assistantIconTintColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = suggestion.description.asString(),
                color = assistantTextSecondaryColor,
                fontSize = 14.sp,
                lineHeight = 18.sp
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            // Decorative: that the row leads somewhere is already said by its role.
            contentDescription = null,
            modifier = Modifier.size(ChevronSize),
            tint = assistantChevronColor
        )
    }
}

/** The round of a card - the same as every card of the app. */
private val CardCorner = 22.dp

/** How far the divider sits inside the row: up to where the writing begins. */
internal val AssistantFunctionDividerInset = 68.dp

/** The measurements of a row - the same a row of the app keeps. */
private val RowMinHeight = 68.dp
private val RowPaddingHorizontal = 14.dp
private val RowPaddingVertical = 12.dp
private val RowSpacing = 14.dp

/** The arrow at the end of a row. */
private val ChevronSize = 22.dp

/** The gap between two filter chips. */
private val ChipSpacing = 8.dp

/**
 * A filter chip.
 *
 * Chosen is said by the fill **and** by the announced selected state - not by colour alone, which
 * a part of the users cannot tell apart and a screen reader does not see at all.
 *
 * Round, not softly rounded: that is the shape a chip has everywhere else in this app.
 */
@Composable
private fun AssistantFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) assistantBrandColor else assistantCardBackgroundColor)
            .then(
                if (selected) {
                    Modifier
                } else {
                    // A chip not chosen: the frame of a control, not the hairline.
                    Modifier.border(1.dp, assistantControlBorderColor, CircleShape)
                }
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) assistantOnBrandColor else assistantIconTintColor
        )
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantFunctionListPreview() {
    AssistantTheme {
        AssistantFunctionList(
            groups = listOf(
                AssistantFunctionGroup(
                    key = "preview_events",
                    title = UiText.DynamicString("Termine"),
                    entries = listOf(
                        AssistantSuggestion(
                            skillId = "toggle",
                            title = UiText.DynamicString("Ansehen oder verschieben"),
                            description = UiText.DynamicString("Nächster Termin"),
                            icon = AssistantPreviewIcons.CLOCK
                        ),
                        AssistantSuggestion(
                            skillId = "create",
                            title = UiText.DynamicString("Termin eintragen"),
                            description = UiText.DynamicString("Ich frage Schritt für Schritt"),
                            icon = AssistantPreviewIcons.CLOCK
                        )
                    )
                ),
                AssistantFunctionGroup(
                    key = "absence",
                    title = UiText.DynamicString("Aufgaben"),
                    entries = listOf(
                        AssistantSuggestion(
                            skillId = "preview_tasks",
                            title = UiText.DynamicString("Aufgabe anlegen"),
                            description = UiText.DynamicString("Mit Titel und Datum"),
                            icon = AssistantPreviewIcons.SUN
                        )
                    )
                )
            ),
            selectedKey = null,
            onSelectFilter = {},
            onSelect = {},
            allLabel = "Alle",
            modifier = Modifier.padding(16.dp)
        )
    }
}