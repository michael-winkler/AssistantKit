package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantGroup
import com.nmd.assistantkit.ui.AssistantGroupDivider
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantChevronColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction

/**
 * What can be chosen from, inside the answer that asks for it.
 *
 * **Why a list and not buttons.** "Meintest du eines davon?" used to say what each of them does as a point in the bubble
 * and name the same ones again as buttons under it: everything stood there twice, and which point belonged to which
 * button was left to the reader. Here a name and what it does are one row, and the row is what is tapped.
 */
@Composable
internal fun AssistantChoiceCard(choices: List<AssistantChip>, onChipClick: (AssistantChip) -> Unit, modifier: Modifier = Modifier) {
    val indent = if (choices.any { it.icon != null }) ICON_INDENT else DetailCompactIndent
    AssistantGroup(modifier = modifier) {
        choices.forEachIndexed { index, choice ->
            if (index > 0) AssistantGroupDivider(indent = indent)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onChipClick(choice) }
                    .defaultMinSize(minHeight = DetailCompactRowHeight)
                    .padding(horizontal = DetailCompactIndent, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                choice.icon?.let { icon ->
                    // Decorative: the name beside it says what this is.
                    Icon(imageVector = icon.vector, contentDescription = null, tint = assistantBrandColor, modifier = Modifier.size(ICON_SIZE))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = choice.label.asString(),
                        fontSize = DetailLabelStyle.fontSize, lineHeight = DetailLabelStyle.lineHeight, fontWeight = DetailLabelStyle.fontWeight
                    )
                    choice.description?.asString()?.takeIf { it.isNotBlank() }?.let { description ->
                        Text(
                            text = description,
                            color = assistantTextSecondaryColor,
                            fontSize = DetailNoteStyle.fontSize, lineHeight = DetailNoteStyle.lineHeight,
                            maxLines = DESCRIPTION_LINES, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // That the row leads somewhere is already said by its role.
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null,
                    tint = assistantChevronColor, modifier = Modifier.size(ICON_SIZE)
                )
            }
        }
    }
}

private val ICON_SIZE = 20.dp

/** Where the writing begins behind an icon. */
private val ICON_INDENT = DetailCompactIndent + ICON_SIZE + 12.dp

/** A list to choose from is read at a glance. */
private const val DESCRIPTION_LINES = 2

@AssistantItemPreviews
@Composable
private fun AssistantChoiceCardPreview() {
    AssistantTheme {
        AssistantChoiceCard(
            choices = listOf(
                AssistantChip(
                    id = "a", label = UiText.DynamicString("Notizen zählen"), action = AssistantChipAction.StartSkill("a"),
                    icon = AssistantPreviewIcons.CLOCK, description = UiText.DynamicString("Sagt dir, wie viele Notizen du hast.")
                ),
                AssistantChip(
                    id = "b", label = UiText.DynamicString("Notiz anlegen"), action = AssistantChipAction.StartSkill("b"),
                    icon = AssistantPreviewIcons.CLOCK, description = UiText.DynamicString("Legt eine neue Notiz an.")
                )
            ),
            onChipClick = {}
        )
    }
}
