package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantDetail
import com.nmd.assistantkit.core.AssistantDetailGroup
import com.nmd.assistantkit.core.AssistantDetailRow
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantBottomSheet
import com.nmd.assistantkit.ui.AssistantBottomSheetPreview
import com.nmd.assistantkit.ui.AssistantGroup
import com.nmd.assistantkit.ui.AssistantGroupDivider
import com.nmd.assistantkit.ui.AssistantGroupIndent
import com.nmd.assistantkit.ui.AssistantGroupRowHeight
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantOutlinedButton
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantSectionLabel
import com.nmd.assistantkit.ui.AssistantSheetHeader
import com.nmd.assistantkit.ui.AssistantSheetInset
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantChevronColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor

/**
 * What the assistant shows instead of saying it.
 *
 * **Why a sheet.** An answer that is a table does not belong in a chat bubble: it would be a wall
 * of text that scrolls away as soon as the next message arrives, and it would have to be read
 * sideways. Here it stands still, scrolls on its own and closes without taking anything with it -
 * the conversation underneath is exactly where it was.
 *
 * **Why one sheet for everything.** Every read-only answer of the assistant has the same shape:
 * a heading, a line of context, groups of rows. Written once, every future "show me ..." skill
 * gets its presentation for free and they all look alike - which is what makes them readable
 * without being learned twice.
 *
 * **Rows can lead somewhere.** A row that stands for one booking opens that booking. Reading it
 * here and then hunting for it in the list is the detour the assistant exists to remove; the
 * arrow on the right is the only thing that says which rows do it.
 *
 * @param detail What to show.
 * @param onOpenRoute Opens a screen - a row's target, or the module behind the whole sheet.
 * @param onDismiss The sheet was closed.
 */
@Composable
fun AssistantDetailSheet(
    detail: AssistantDetail,
    onOpenRoute: (Any) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    AssistantBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        AssistantDetailContent(
            detail = detail,
            onOpenRoute = { route ->
                onDismiss()
                onOpenRoute(route)
            }
        )
    }
}

/** The content of the sheet, separate so the preview has something without a sheet host. */
@Composable
private fun AssistantDetailContent(
    detail: AssistantDetail,
    onOpenRoute: (Any) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // The same head every sheet of the module wears: the badge, the heading, one quiet line
        // under it. It used to be a smaller disc of its own here, so the one sheet that opens out
        // of an answer looked like it came from somewhere else.
        AssistantSheetHeader(
            icon = detail.icon?.vector,
            title = detail.title.asString(),
            subtitle = detail.subtitle?.asString()
        )

        LazyColumn(modifier = Modifier.weight(weight = 1f, fill = false)) {
            detail.groups.forEachIndexed { position, group ->
                if (group.rows.isEmpty()) return@forEachIndexed

                group.heading?.let { heading ->
                    item(key = "heading-$position") {
                        AssistantSectionLabel(text = heading.asString())
                    }
                }

                // **The rows stand on a card, not on the sheet.** One card per group, with the
                // round and the indented dividers of every list in the app - see `AssistantGroup`.
                item(key = "group-$position") {
                    AssistantGroup(
                        modifier = Modifier.padding(
                            start = AssistantSheetInset,
                            end = AssistantSheetInset,
                            top = if (group.heading == null) 12.dp else 0.dp
                        )
                    ) {
                        group.rows.forEachIndexed { index, row ->
                            if (index > 0) AssistantGroupDivider()

                            DetailRow(row = row, onOpenRoute = onOpenRoute)
                        }
                    }
                }
            }

            detail.route?.let { route ->
                item(key = "open") {
                    AssistantOutlinedButton(
                        text = stringResource(R.string.assistant_action_open),
                        onClick = { onOpenRoute(route) },
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = AssistantSheetInset,
                                end = AssistantSheetInset,
                                top = 20.dp
                            )
                    )
                }
            }

            item(key = "insets") {
                Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
            }
        }
    }
}

/**
 * One row of a group.
 *
 * The measurements are those of a group row of the host app - 68 dp high, 18 dp from the edge, the
 * quiet chevron at the end - so that a list in a sheet of the assistant reads at the same pace as
 * a list on one of its pages.
 *
 * **Two shapes, and the width decides which.** Label and value stand side by side only when each of
 * them fits on one line there. On a phone "07:00–16:00 · 8h 30min" took its whole width and left
 * the date so little that it broke after its "·" and the project after its first word; then the value gets its own line under the label and reads from the left.
 *
 * **A row with a link** hands it to the system - the dialler for `tel:`, the map for `geo:` - and
 * wears the same chevron: to the reader it leads somewhere just like a row with a route.
 *
 * @param compact The smaller measures of a row inside an answer (see [AssistantPreviewCard]): the
 * 68 dp of a sheet's row made three rows of a bubble taller than the screen it sits in.
 */
@Composable
internal fun DetailRow(
    row: AssistantDetailRow,
    onOpenRoute: (Any) -> Unit,
    compact: Boolean = false,
    stack: Boolean? = null
) {
    val route = row.route
    val link = row.link?.takeIf { route == null && it.isNotBlank() }
    val uriHandler = LocalUriHandler.current
    val leads = route != null || link != null
    val label = row.label.asString()
    val value = row.value.asString()
    val note = row.note?.asString()

    val labelStyle = DetailLabelStyle
    val valueStyle = DetailValueStyle
    val noteStyle = DetailNoteStyle
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                // Only a row that leads somewhere is a control. Making every row clickable would
                // announce a button to a screen reader where there is nothing to press.
                when {
                    route != null -> Modifier.clickable(role = Role.Button) { onOpenRoute(route) }
                    // A link the system cannot open (no dialler on a tablet) must not crash the
                    // conversation; the row then simply does nothing.
                    link != null -> Modifier.clickable(role = Role.Button) {
                        val _ = runCatching { uriHandler.openUri(link) }
                    }
                    else -> Modifier
                }
            )
            .defaultMinSize(minHeight = if (compact) DetailCompactRowHeight else AssistantGroupRowHeight)
            .padding(
                horizontal = if (compact) DetailCompactIndent else AssistantGroupIndent,
                vertical = if (compact) 8.dp else 12.dp
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        val reserved = with(LocalDensity.current) { reservedWidth(leads).roundToPx() }
        val stacked = stack ?: remember(label, value, note, constraints.maxWidth, reserved) {
            needsStack(measurer, label, value, note, constraints.maxWidth, reserved)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DetailGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = label,
                    fontSize = labelStyle.fontSize,
                    lineHeight = labelStyle.lineHeight,
                    fontWeight = labelStyle.fontWeight
                )

                if (stacked) {
                    Text(
                        text = value,
                        fontSize = valueStyle.fontSize,
                        lineHeight = valueStyle.lineHeight
                    )
                }

                note?.let {
                    Text(
                        text = it,
                        color = assistantTextSecondaryColor,
                        fontSize = noteStyle.fontSize,
                        lineHeight = noteStyle.lineHeight
                    )
                }
            }

            if (!stacked) {
                Text(
                    text = value,
                    fontSize = valueStyle.fontSize,
                    lineHeight = valueStyle.lineHeight,
                    maxLines = 1,
                    textAlign = TextAlign.End
                )
            }

            if (leads) {
                Icon(
                    imageVector = linkIcon(link),
                    // The row's own text is the label; the sign only says what a tap does.
                    contentDescription = null,
                    tint = if (link != null) assistantBrandColor else assistantChevronColor,
                    modifier = Modifier.size(DetailChevronSize)
                )
            }
        }
    }
}

/**
 * What stands at the end of a row that leads somewhere: a handset for a number, a letter for an
 * address, a pin for a place - the system app it hands over to. A chevron only for a page of the
 * app; on a number it promised another screen and then rang the dialler.
 */
internal fun linkIcon(link: String?): ImageVector = when (link?.substringBefore(':')?.lowercase()) {
    null -> Icons.AutoMirrored.Outlined.KeyboardArrowRight
    "tel" -> Icons.Outlined.Call
    "mailto" -> Icons.Outlined.Email
    "geo" -> Icons.Outlined.Directions
    else -> Icons.AutoMirrored.Outlined.OpenInNew
}

/** The texts of a row: the label, the value beside or under it, the note under the label. */
internal val DetailLabelStyle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
internal val DetailValueStyle = TextStyle(fontSize = 16.sp, lineHeight = 20.sp)
internal val DetailNoteStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)

/** What a row keeps free beside its texts: the gap, and the chevron of a row that leads on. */
internal fun reservedWidth(leads: Boolean) = DetailGap + if (leads) DetailGap + DetailChevronSize else 0.dp

/**
 * Whether the value of a row has to go under its label: label (or note) and value side by side
 * do not fit into [maxWidth] beside the [reserved] space.
 */
internal fun needsStack(
    measurer: TextMeasurer,
    label: String,
    value: String,
    note: String?,
    maxWidth: Int,
    reserved: Int
): Boolean {
    val labelWidth = maxOf(
        measurer.measure(label, DetailLabelStyle, maxLines = 1).size.width,
        note?.let { measurer.measure(it, DetailNoteStyle, maxLines = 1).size.width } ?: 0
    )
    val valueWidth = measurer.measure(value, DetailValueStyle, maxLines = 1).size.width

    return labelWidth + valueWidth + reserved > maxWidth
}

/** The gap between the texts of a row and between them and the chevron. */
private val DetailGap = 12.dp

/** The chevron of a row that leads somewhere. */
private val DetailChevronSize = 20.dp

/** The height of a row inside an answer - see the `compact` of [DetailRow]. */
internal val DetailCompactRowHeight = 52.dp

/** Where the writing of a row inside an answer begins. */
internal val DetailCompactIndent = 14.dp

@AssistantItemPreviews
@Composable
private fun AssistantDetailSheetPreview() {
    AssistantTheme {
        AssistantBottomSheetPreview(modifier = Modifier.height(520.dp)) {
            AssistantDetailContent(
                detail = AssistantDetail(
                    title = UiText.DynamicString("Übersicht"),
                    subtitle = UiText.DynamicString("Diese Woche · 6 Termine"),
                    icon = AssistantPreviewIcons.CLOCK,
                    route = "preview",
                    groups = listOf(
                        AssistantDetailGroup(
                            rows = listOf(
                                AssistantDetailRow(
                                    label = UiText.DynamicString("Mo · 08.09.2026"),
                                    value = UiText.DynamicString("09:00–10:00"),
                                    note = UiText.DynamicString("Besprechung · Raum 2"),
                                    route = "preview/1"
                                ),
                                AssistantDetailRow(
                                    label = UiText.DynamicString("Di · 09.09.2026"),
                                    value = UiText.DynamicString("14:00–15:30"),
                                    note = UiText.DynamicString("Besprechung · Raum 2"),
                                    route = "preview/2"
                                )
                            )
                        )
                    )
                ),
                onOpenRoute = {}
            )
        }
    }
}