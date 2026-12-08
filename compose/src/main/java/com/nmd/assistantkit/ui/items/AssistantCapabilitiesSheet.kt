package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantBottomSheet
import com.nmd.assistantkit.ui.AssistantBottomSheetPreview
import com.nmd.assistantkit.ui.AssistantGroup
import com.nmd.assistantkit.ui.AssistantGroupDivider
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantSheetHeader
import com.nmd.assistantkit.ui.AssistantSheetInset
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantSuggestion

/**
 * One block of the capability list.
 *
 * @property title What the block is called - "Was ich für dich erledige", "Wohin ich dich bringe".
 * @property hint One line saying what the entries of this block have in common.
 * @property entries The skills themselves.
 */
data class AssistantCapabilityGroup(
    val title: UiText,
    val hint: UiText? = null,
    val entries: List<AssistantSuggestion> = emptyList()
)

/**
 * Everything the assistant can do, in full.
 *
 * **Why this exists beside the welcome pane.** The welcome pane shows six cards, because six is
 * what fits before a user stops reading. The catalogue has five times that. Whoever wants to know
 * what is in there was until now told it in a chat message with thirty chips under it - a wall of
 * words that scrolled away the moment the next answer arrived, and that could not be searched,
 * grouped or read at leisure.
 *
 * **Why grouped by what it does to you.** Not by module: a user looking for what the assistant can
 * do is not asking "which screen is this in", they are asking "can it do it for me, or does it just
 * take me there". So the first block is what it carries out, the second what it opens.
 *
 * **Why a tap starts it.** The list is not a manual. Every entry is the thing itself - tapping it
 * is the same as having typed it, and the sheet closes behind it.
 */
@Composable
fun AssistantCapabilitiesSheet(
    groups: List<AssistantCapabilityGroup>,
    onSelect: (AssistantSuggestion) -> Unit,
    onDismiss: () -> Unit
) {
    // The same two states as every other sheet of the module: shown or gone. A half-open sheet is
    // a third state somebody has to get out of again, and none of these has anything to show at
    // half height.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    AssistantBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AssistantCapabilitiesContent(
            groups = groups,
            onSelect = { suggestion ->
                onDismiss()
                onSelect(suggestion)
            }
        )
    }
}

/** The content on its own, so the preview has something without a sheet host. */
@Composable
internal fun AssistantCapabilitiesContent(
    groups: List<AssistantCapabilityGroup>,
    onSelect: (AssistantSuggestion) -> Unit
) {
    // No padding at the end: the sheet host sets the distance at the foot (B49).
    LazyColumn {
        item(key = "head") {
            AssistantSheetHeader(
                icon = Icons.Outlined.AutoAwesome,
                title = stringResource(R.string.assistant_capabilities_title),
                subtitle = stringResource(R.string.assistant_capabilities_subtitle)
            )
        }

        groups.forEach { group ->
            if (group.entries.isEmpty()) return@forEach

            item(key = "group-" + group.title.hashCode()) {
                Column(
                    modifier = Modifier.padding(
                        start = AssistantSheetInset + 4.dp,
                        end = AssistantSheetInset,
                        top = 20.dp,
                        bottom = 6.dp
                    )
                ) {
                    Text(
                        text = group.title.asString(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = assistantTextSecondaryColor
                    )
                    group.hint?.let { hint ->
                        Text(
                            text = hint.asString(),
                            modifier = Modifier.padding(top = 2.dp),
                            color = assistantTextSecondaryColor,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // One card per subject, with the round and the indented dividers of every list in the
            // app. The rows used to lie bare on the sheet, which is the one list shape the app
            // uses nowhere.
            item(key = "card-" + group.title.hashCode()) {
                AssistantGroup(
                    modifier = Modifier.padding(horizontal = AssistantSheetInset)
                ) {
                    group.entries.forEachIndexed { index, suggestion ->
                        if (index > 0) AssistantGroupDivider(indent = AssistantFunctionDividerInset)

                        AssistantFunctionRow(
                            suggestion = suggestion,
                            onClick = { onSelect(suggestion) }
                        )
                    }
                }
            }
        }

        item(key = "insets") {
            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
        }
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantCapabilitiesSheetPreview() {
    AssistantTheme {
        AssistantBottomSheetPreview {
            AssistantCapabilitiesContent(
                groups = listOf(
                    AssistantCapabilityGroup(
                        title = UiText.DynamicString("Das erledige ich für dich"),
                        hint = UiText.DynamicString("Ich frage nach, was ich brauche, und sende erst dann."),
                        entries = listOf(
                            AssistantSuggestion(
                                skillId = "preview_event_create",
                                title = UiText.DynamicString("Termin eintragen"),
                                description = UiText.DynamicString("Tag, Uhrzeit, Ort - ich frage der Reihe nach."),
                                icon = AssistantPreviewIcons.CLOCK
                            ),
                            AssistantSuggestion(
                                skillId = "preview_task_create",
                                title = UiText.DynamicString("Aufgabe anlegen"),
                                description = UiText.DynamicString("Titel nennen, ich lege sie für dich an."),
                                icon = AssistantPreviewIcons.SUN
                            )
                        )
                    ),
                    AssistantCapabilityGroup(
                        title = UiText.DynamicString("Dahin bringe ich dich"),
                        entries = listOf(
                            AssistantSuggestion(
                                skillId = "preview_notes",
                                title = UiText.DynamicString("Notizen"),
                                description = UiText.DynamicString("Alles, was du dir notiert hast."),
                                icon = AssistantPreviewIcons.FOLDER
                            )
                        )
                    )
                ),
                onSelect = {}
            )
        }
    }
}