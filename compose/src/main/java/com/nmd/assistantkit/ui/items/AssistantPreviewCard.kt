package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.nmd.assistantkit.ui.AssistantItemPreviews
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantDetail
import com.nmd.assistantkit.core.AssistantDetailGroup
import com.nmd.assistantkit.core.AssistantDetailRow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantGroup
import com.nmd.assistantkit.ui.AssistantGroupDivider
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBrandColor

/** How many rows an answer shows of what it found before "Alle anzeigen" takes over. */
internal const val PREVIEW_ROWS = 3

/**
 * The rows of [detail] an answer shows, at most [PREVIEW_ROWS], taken across its groups in order.
 * Internal for the test: which rows a glimpse picks is the part worth pinning down.
 */
internal fun previewRows(detail: AssistantDetail): List<AssistantDetailRow> =
    detail.groups.flatMap { it.rows }.take(PREVIEW_ROWS)

/** How many rows [detail] has in all. */
internal fun rowCount(detail: AssistantDetail): Int = detail.groups.sumOf { it.rows.size }

/**
 * The first rows of what an answer found, inside the answer.
 *
 * **Why in the bubble.** "Which notes are due today?" is answered by a list, and the
 * conversation used to answer it with a sentence and a chip: the two or three entries the question
 * was about waited behind a tap and a sheet. Most questions of that kind want exactly those few -
 * the next one, the newest, whether there is anything at all. So they stand here, on the same card
 * a list of the sheet wears, and each one opens where it leads.
 *
 * **Why only a few.** A bubble is read in passing and scrolls away with the next message; a list
 * of twenty in it is the wall of text the sheet was made to avoid. Three rows answer the common
 * case, and the last line of the card leads to all of them in the sheet, where a long list belongs.
 *
 * @param onOpenRoute A row with a route was tapped.
 * @param onShowAll "Alle anzeigen" was tapped - the whole of [detail] in the sheet.
 */
@Composable
internal fun AssistantPreviewCard(
    detail: AssistantDetail,
    onOpenRoute: (Any) -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = previewRows(detail)
    val total = rowCount(detail)
    if (rows.isEmpty()) return

    AssistantGroup(modifier = modifier) {
        // One layout for the whole card: a value beside its label in one row and under it in the
        // next made the card look uneven. When one row has to put its value underneath, all do.
        val texts = rows.map { Triple(it.label.asString(), it.value.asString(), it.note?.asString()) }
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val width = constraints.maxWidth - with(density) { (DetailCompactIndent * 2).roundToPx() }
            val stack = rows.indices.any { index ->
                val (label, value, note) = texts[index]
                val leads = rows[index].route != null || !rows[index].link.isNullOrBlank()
                val reserved = with(density) { reservedWidth(leads).roundToPx() }
                needsStack(measurer, label, value, note, width, reserved)
            }

            Column {
                rows.forEachIndexed { index, row ->
                    if (index > 0) AssistantGroupDivider(indent = DetailCompactIndent)
                    DetailRow(row = row, onOpenRoute = onOpenRoute, compact = true, stack = stack)
                }
            }
        }

        // Only when the card does not already hold everything: "Alle 2 anzeigen" under two rows
        // promises something the sheet would not add.
        if (total > rows.size) {
            AssistantGroupDivider(indent = DetailCompactIndent)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onShowAll)
                    .defaultMinSize(minHeight = 44.dp)
                    .padding(horizontal = DetailCompactIndent, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = pluralStringResource(R.plurals.assistant_preview_all, total, total),
                    color = assistantBrandColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = assistantBrandColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantPreviewCardPreview() {
    AssistantTheme {
        AssistantPreviewCard(
            detail = AssistantDetail(
                title = UiText.DynamicString("Heute"),
                groups = listOf(
                    AssistantDetailGroup(
                        rows = listOf(
                            AssistantDetailRow(
                                label = UiText.DynamicString("Einkaufsliste"),
                                value = UiText.DynamicString("09:00"),
                                note = UiText.DynamicString("3 Punkte offen"),
                                route = "a"
                            ),
                            AssistantDetailRow(
                                label = UiText.DynamicString("Telefon"),
                                value = UiText.DynamicString("0911 123456"),
                                link = "tel:0911123456"
                            ),
                            AssistantDetailRow(
                                label = UiText.DynamicString("Notiz"),
                                value = UiText.DynamicString("gestern")
                            ),
                            AssistantDetailRow(
                                label = UiText.DynamicString("Weitere"),
                                value = UiText.DynamicString("")
                            )
                        )
                    )
                )
            ),
            onOpenRoute = {},
            onShowAll = {}
        )
    }
}