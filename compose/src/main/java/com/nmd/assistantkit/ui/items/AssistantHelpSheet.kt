package com.nmd.assistantkit.ui.items

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.ui.AssistantBottomSheet
import com.nmd.assistantkit.ui.AssistantBottomSheetPreview
import com.nmd.assistantkit.ui.AssistantButtonContent
import com.nmd.assistantkit.ui.AssistantButtonHeight
import com.nmd.assistantkit.ui.AssistantButtonPadding
import com.nmd.assistantkit.ui.AssistantGroup
import com.nmd.assistantkit.ui.AssistantGroupDivider
import com.nmd.assistantkit.ui.AssistantGroupIndent
import com.nmd.assistantkit.ui.AssistantGroupRowHeight
import com.nmd.assistantkit.ui.AssistantGroupShape
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantSheetHeader
import com.nmd.assistantkit.ui.AssistantSheetInset
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantHeadingColor
import com.nmd.assistantkit.ui.assistantIconTintColor
import com.nmd.assistantkit.ui.assistantOnBrandColor
import com.nmd.assistantkit.ui.assistantOnSoftBrandColor
import com.nmd.assistantkit.ui.assistantSoftBrandColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor

/**
 * How the assistant is used - and what it does with what it is told.
 *
 * **Why this is not the function list.** The list answers "what can it do"; this answers "how does
 * this work, and can I trust it". Those are two different questions, and the second one is the one
 * a workforce actually asks about a thing that books their working time.
 *
 * **Why three steps and then questions.** The three lines at the top are the whole mechanism -
 * ask, get asked back, confirm. Everything past that is a question somebody has or does not have,
 * which is exactly what an accordion is for: it costs one line each until it is wanted.
 *
 * **Why the answers are so short.** "Nichts wird ohne dein OK ausgeführt" is the sentence that
 * matters, and it survives being read in one glance. A paragraph explaining the same thing gets
 * skipped and then the promise was never made.
 */
@Composable
fun AssistantHelpSheet(
    onShowFunctions: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    AssistantBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AssistantHelpContent(
            onShowFunctions = {
                onDismiss()
                onShowFunctions()
            }
        )
    }
}

/** The content on its own, so the preview has something without a sheet host. */
@Composable
internal fun AssistantHelpContent(onShowFunctions: () -> Unit) {
    LazyColumn {
        item(key = "head") {
            AssistantSheetHeader(
                icon = Icons.Outlined.AutoAwesome,
                title = stringResource(R.string.assistant_help_title),
                subtitle = stringResource(R.string.assistant_help_subtitle)
            )
        }

        item(key = "steps") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AssistantSheetInset, vertical = 8.dp)
                    .clip(AssistantGroupShape)
                    .background(assistantSoftBrandColor)
                    .padding(vertical = 4.dp)
            ) {
                HelpStep(
                    icon = Icons.AutoMirrored.Outlined.Chat,
                    title = stringResource(R.string.assistant_help_step_ask_title),
                    text = stringResource(R.string.assistant_help_step_ask_text)
                )
                HelpStep(
                    icon = Icons.Outlined.FormatListNumbered,
                    title = stringResource(R.string.assistant_help_step_flow_title),
                    text = stringResource(R.string.assistant_help_step_flow_text)
                )
                HelpStep(
                    icon = Icons.Outlined.Shield,
                    title = stringResource(R.string.assistant_help_step_confirm_title),
                    text = stringResource(R.string.assistant_help_step_confirm_text)
                )
            }
        }

        item(key = "faq-head") {
            Text(
                text = stringResource(R.string.assistant_help_faq),
                modifier = Modifier.padding(
                    start = AssistantSheetInset + 4.dp,
                    end = AssistantSheetInset,
                    top = 16.dp,
                    bottom = 6.dp
                ),
                color = assistantHeadingColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // The questions on one card, like every list of the app - they used to stand bare on the
        // sheet with hairlines across the full width.
        item(key = "faq") {
            AssistantGroup(modifier = Modifier.padding(horizontal = AssistantSheetInset)) {
                HelpQuestion(
                    question = stringResource(R.string.assistant_help_q_data),
                    answer = stringResource(R.string.assistant_help_a_data)
                )
                AssistantGroupDivider()
                HelpQuestion(
                    question = stringResource(R.string.assistant_help_q_voice),
                    answer = stringResource(R.string.assistant_help_a_voice)
                )
                AssistantGroupDivider()
                HelpQuestion(
                    question = stringResource(R.string.assistant_help_q_undo),
                    answer = stringResource(R.string.assistant_help_a_undo)
                )
            }
        }

        item(key = "functions") {
            Button(
                onClick = onShowFunctions,
                modifier = Modifier
                    .fillMaxWidth()
                    // Air above only: the sheet host sets the distance at the foot, and a
                    // padding below doubled it.
                    .padding(start = AssistantSheetInset, end = AssistantSheetInset, top = 16.dp)
                    // The host app's buttons - see [AssistantOutlinedButton].
                    .defaultMinSize(minHeight = AssistantButtonHeight),
                colors = ButtonDefaults.buttonColors(containerColor = assistantBrandColor),
                contentPadding = AssistantButtonPadding
            ) {
                // The colour is written out: the module's own `Text` defaults to `onSurface` and
                // does **not** inherit the button's content colour.
                AssistantButtonContent(
                    text = stringResource(R.string.assistant_help_show_functions),
                    imageVector = Icons.AutoMirrored.Outlined.ListAlt,
                    color = assistantOnBrandColor
                )
            }
        }

        item(key = "insets") {
            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
        }
    }
}

/** One of the three steps the assistant works in. */
@Composable
private fun HelpStep(
    icon: ImageVector,
    title: String,
    text: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            // Decorative: the heading beside it says what the step is.
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = assistantOnSoftBrandColor
        )
        // The words take the ordinary colours, not the card's green. Only the symbol is green -
        // a card where the icon, the heading and the sentence are all one colour reads as a smear,
        // and the icon stops distinguishing itself from the text beside it.
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(
                text = title,
                color = assistantIconTintColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = text,
                modifier = Modifier.padding(top = 1.dp),
                color = assistantTextSecondaryColor,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}

/**
 * A question that unfolds.
 *
 * The whole row is the target, not the little arrow: a chevron is a hint about what happens, not a
 * button somebody should have to hit.
 */
@Composable
private fun HelpQuestion(question: String, answer: String) {
    // Saveable: an answer opened before the device was turned is still open afterwards.
    var open by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .defaultMinSize(minHeight = AssistantGroupRowHeight)
                .padding(horizontal = AssistantGroupIndent, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = question,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp,
                lineHeight = 22.sp,
                color = assistantIconTintColor
            )
            Icon(
                imageVector = if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                // The row announces itself as a button; the arrow only shows which way it goes.
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = assistantTextSecondaryColor
            )
        }

        AnimatedVisibility(visible = open) {
            Text(
                text = answer,
                modifier = Modifier.padding(
                    start = AssistantGroupIndent,
                    end = 48.dp,
                    bottom = 16.dp
                ),
                color = assistantTextSecondaryColor,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@AssistantItemPreviews
@Composable
private fun AssistantHelpSheetPreview() {
    AssistantTheme {
        AssistantBottomSheetPreview {
            Box { AssistantHelpContent(onShowFunctions = {}) }
        }
    }
}