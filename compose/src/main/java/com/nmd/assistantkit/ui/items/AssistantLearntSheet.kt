package com.nmd.assistantkit.ui.items

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ThumbDownOffAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantLesson
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.AssistantBottomSheet
import com.nmd.assistantkit.ui.AssistantBottomSheetPreview
import com.nmd.assistantkit.ui.AssistantConfirmDeleteDialog
import com.nmd.assistantkit.ui.AssistantEmptyState
import com.nmd.assistantkit.ui.AssistantGroupDivider
import com.nmd.assistantkit.ui.AssistantGroupIndent
import com.nmd.assistantkit.ui.AssistantGroupPart
import com.nmd.assistantkit.ui.AssistantGroupRowHeight
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantRoundButtonAir
import com.nmd.assistantkit.ui.AssistantRoundIconButton
import com.nmd.assistantkit.ui.AssistantRowTileCorner
import com.nmd.assistantkit.ui.AssistantRowTileIconSize
import com.nmd.assistantkit.ui.AssistantRowTileSize
import com.nmd.assistantkit.ui.AssistantSheetInset
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantIconTintColor
import com.nmd.assistantkit.ui.assistantNegativeContainerColor
import com.nmd.assistantkit.ui.assistantOnSoftBrandColor
import com.nmd.assistantkit.ui.assistantSoftBrandColor
import com.nmd.assistantkit.ui.assistantStatusNegativeColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantLearnt

/**
 * What the assistant learnt from the person's own choices: a sentence, and what it means.
 *
 * **Why it can be looked at.** Something that learns in silence cannot be put right. A sentence that
 * suddenly leads somewhere else has one reason - and here it stands, with a bin beside it.
 *
 * @param learnt Newest first.
 * @param onForget Takes one of them back: its sentence is read as on the first day.
 * @param onForgetAll Takes back all of them.
 */
@Composable
fun AssistantLearntSheet(
    learnt: List<AssistantLearnt>,
    onForget: (AssistantLesson) -> Unit,
    onForgetAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    AssistantBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AssistantLearntContent(learnt = learnt, onForget = onForget, onForgetAll = onForgetAll)
    }
}

/** The content on its own, so the preview has something without a sheet host. */
@Composable
internal fun AssistantLearntContent(
    learnt: List<AssistantLearnt>,
    onForget: (AssistantLesson) -> Unit,
    onForgetAll: () -> Unit
) {
    // Every delete asks first, as in the history. By its words, so the question survives a rotation.
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var isAllPending by rememberSaveable { mutableStateOf(false) }

    pending?.let { sentence ->
        AssistantConfirmDeleteDialog(
            title = stringResource(R.string.assistant_learnt_forget_title),
            text = stringResource(R.string.assistant_learnt_forget_message, sentence),
            onConfirm = {
                pending = null
                learnt.firstOrNull { it.lesson.sentence == sentence }?.let { onForget(it.lesson) }
            },
            onDismiss = { pending = null }
        )
    }

    if (isAllPending) {
        AssistantConfirmDeleteDialog(
            title = stringResource(R.string.assistant_learnt_forget_all),
            text = stringResource(R.string.assistant_learnt_forget_all_message),
            onConfirm = {
                isAllPending = false
                onForgetAll()
            },
            onDismiss = { isAllPending = false }
        )
    }

    Column {
        Row(
            modifier = Modifier.padding(
                start = AssistantSheetInset,
                end = AssistantSheetInset - AssistantRoundButtonAir
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.assistant_learnt_title),
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            if (learnt.isNotEmpty()) {
                AssistantRoundIconButton(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.assistant_learnt_forget_all),
                    onClick = { isAllPending = true },
                    tint = assistantStatusNegativeColor,
                    containerColor = assistantNegativeContainerColor
                )
            }
        }

        if (learnt.isNotEmpty()) {
            Text(
                text = stringResource(R.string.assistant_learnt_lead),
                modifier = Modifier.padding(start = AssistantSheetInset, end = AssistantSheetInset, bottom = 12.dp),
                color = assistantTextSecondaryColor,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }

        LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
            if (learnt.isEmpty()) {
                item(key = "empty") {
                    AssistantEmptyState(
                        icon = Icons.Outlined.School,
                        title = stringResource(R.string.assistant_learnt_empty_title),
                        text = stringResource(R.string.assistant_learnt_empty),
                        hintIcon = Icons.Outlined.ThumbDownOffAlt,
                        hint = stringResource(R.string.assistant_learnt_empty_hint)
                    )
                }
            }

            itemsIndexed(learnt, key = { _, it -> it.lesson.words.joinToString(" ") }) { index, item ->
                AssistantGroupPart(
                    isFirst = index == 0,
                    isLast = index == learnt.lastIndex,
                    modifier = Modifier.padding(horizontal = AssistantSheetInset)
                ) {
                    if (index > 0) AssistantGroupDivider(indent = DIVIDER_INSET)
                    AssistantLearntRow(item = item, onForget = { pending = item.lesson.sentence })
                }
            }

            item(key = "insets") {
                Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
            }
        }
    }
}

/** One sentence and what it means - with the symbol of that, as every list here has one. */
@Composable
private fun AssistantLearntRow(item: AssistantLearnt, onForget: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AssistantGroupRowHeight)
            .padding(
                start = AssistantGroupIndent,
                end = AssistantGroupIndent - AssistantRoundButtonAir,
                top = 12.dp,
                bottom = 12.dp
            ),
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
                imageVector = item.icon.vector,
                // Decorative: the name of it stands beside it.
                contentDescription = null,
                modifier = Modifier.size(AssistantRowTileIconSize),
                tint = assistantOnSoftBrandColor
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                text = item.lesson.sentence,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = assistantIconTintColor
            )
            Text(
                text = stringResource(R.string.assistant_learnt_means, item.title.asString()),
                modifier = Modifier.padding(top = 1.dp),
                color = assistantTextSecondaryColor,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        AssistantRoundIconButton(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.assistant_learnt_forget_one),
            onClick = onForget,
            tint = assistantStatusNegativeColor,
            containerColor = assistantNegativeContainerColor
        )
    }
}

/** The divider, one step further in than the rows - as in the history. */
private val DIVIDER_INSET = 32.dp

@AssistantItemPreviews
@Composable
private fun AssistantLearntSheetPreview() {
    AssistantTheme {
        AssistantBottomSheetPreview {
            AssistantLearntContent(
                learnt = remember {
                    listOf("Was geht heute ab?" to "Termine", "Setz das auf meinen Zettel" to "Notiz anlegen").map { (said, title) ->
                        AssistantLearnt(
                            lesson = AssistantLesson(said, skillId = "", isSure = true, words = said.split(' ')),
                            title = UiText.DynamicString(title),
                            icon = AssistantPreviewIcons.CLOCK
                        )
                    }
                },
                onForget = {},
                onForgetAll = {}
            )
        }
    }
}
