package com.nmd.assistantkit.ui.items

import android.text.format.DateFormat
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantConversation
import com.nmd.assistantkit.core.AssistantDayBucket
import com.nmd.assistantkit.core.assistantDayBucket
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
import com.nmd.assistantkit.ui.AssistantRoundButtonAir
import com.nmd.assistantkit.ui.AssistantRoundIconButton
import com.nmd.assistantkit.ui.AssistantRowTileCorner
import com.nmd.assistantkit.ui.AssistantRowTileIconSize
import com.nmd.assistantkit.ui.AssistantRowTileSize
import com.nmd.assistantkit.ui.AssistantSearchField
import com.nmd.assistantkit.ui.AssistantSheetInset
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.Text
import com.nmd.assistantkit.ui.assistantActionContainerColor
import com.nmd.assistantkit.ui.assistantIconTintColor
import com.nmd.assistantkit.ui.assistantNegativeContainerColor
import com.nmd.assistantkit.ui.assistantOnActionContainerColor
import com.nmd.assistantkit.ui.assistantOnSoftBrandColor
import com.nmd.assistantkit.ui.assistantSoftBrandColor
import com.nmd.assistantkit.ui.assistantStatusNegativeColor
import com.nmd.assistantkit.ui.assistantTextSecondaryColor
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import java.time.Instant
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Every conversation there was, to read again and to go on with.
 *
 * **Why a list and not a second screen.** Looking something up in the history is a step aside, not
 * a place to go: the conversation underneath stays where it was, the sheet closes, and nothing was
 * navigated away from.
 *
 * **Why grouped by day.** "What did I ask yesterday?" is the question this list exists for, and a
 * flat run of entries makes the reader do the date arithmetic themselves. What is older than a week
 * stands under its month.
 *
 * **Why a search field.** The one that is wanted is usually remembered by a word from it, not by its
 * position - and the words of an answer count as well.
 *
 * @param conversations Newest first, and only what [query] was said in. Not all of them at once: more
 * come when [onEnd] says that the last one is on screen.
 * @param onOpen Puts one back on screen, to go on with.
 * @param onAskAgain Asks its question once more, for today's answer.
 * @param onDelete Removes one.
 * @param onClear Removes all of them.
 */
@Composable
fun AssistantHistorySheet(
    conversations: List<AssistantConversation>,
    query: String,
    onSearch: (String) -> Unit,
    onEnd: () -> Unit,
    onOpen: (Long) -> Unit,
    onAskAgain: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    AssistantBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AssistantHistoryContent(
            conversations = conversations,
            query = query,
            onSearch = onSearch,
            onEnd = onEnd,
            onOpen = { id ->
                onDismiss()
                onOpen(id)
            },
            onAskAgain = { id ->
                onDismiss()
                onAskAgain(id)
            },
            onDelete = onDelete,
            onClear = onClear
        )
    }
}

/** The content on its own, so the preview has something without a sheet host. */
@Composable
internal fun AssistantHistoryContent(
    conversations: List<AssistantConversation>,
    query: String = "",
    onSearch: (String) -> Unit = {},
    onEnd: () -> Unit = {},
    onOpen: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAskAgain: (Long) -> Unit = {},
    onClear: () -> Unit
) {
    // Every delete asks first (skill `ui/loading-and-feedback`) - a tap on the bin used to throw a
    // conversation away at once, and "Verlauf löschen" all of them. Saveable, so the question
    // survives a rotation.
    var pendingDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isClearPending by rememberSaveable { mutableStateOf(false) }

    val blocks = remember(conversations) { conversations.groupBy { HistoryBlock.of(it.changedAt) } }
    val isEmpty = conversations.isEmpty() && query.isBlank()

    pendingDeleteId?.let { id ->
        val title = conversations.firstOrNull { it.id == id }?.title?.asString().orEmpty()
        AssistantConfirmDeleteDialog(
            title = stringResource(R.string.assistant_history_delete_title),
            text = stringResource(R.string.assistant_history_delete_message, title),
            onConfirm = {
                pendingDeleteId = null
                onDelete(id)
            },
            onDismiss = { pendingDeleteId = null }
        )
    }

    if (isClearPending) {
        AssistantConfirmDeleteDialog(
            title = stringResource(R.string.assistant_history_clear),
            text = stringResource(R.string.assistant_history_clear_message),
            onConfirm = {
                isClearPending = false
                onClear()
            },
            onDismiss = { isClearPending = false }
        )
    }

    Column {
        // No close button: no other sheet of the app carries one - scrim, back and the handle
        // close it as they close every sheet.
        Row(
            modifier = Modifier.padding(
                start = AssistantSheetInset,
                end = AssistantSheetInset - AssistantRoundButtonAir
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.assistant_history_title),
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            // Up here and not under the last row: a list that goes back a year has no end anybody
            // scrolls to.
            if (!isEmpty) {
                AssistantRoundIconButton(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.assistant_history_clear),
                    onClick = { isClearPending = true },
                    tint = assistantStatusNegativeColor,
                    containerColor = assistantNegativeContainerColor
                )
            }
        }

        if (!isEmpty) {
            AssistantSearchField(
                value = query,
                onValueChange = onSearch,
                placeholder = stringResource(R.string.assistant_history_search),
                clearContentDescription = stringResource(R.string.assistant_search_clear),
                modifier = Modifier.padding(horizontal = AssistantSheetInset, vertical = 8.dp)
            )
        }

        LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
            if (isEmpty) {
                item(key = "empty") { AssistantHistoryEmpty() }
            } else if (conversations.isEmpty()) {
                item(key = "no-match") { AssistantHistoryNoMatch() }
            }

            blocks.forEach { (block, entries) ->
                item(key = "head-$block") {
                    Text(
                        text = block.day.labelRes()?.let { stringResource(it) } ?: monthOf(entries.first().changedAt),
                        modifier = Modifier.padding(
                            start = AssistantSheetInset + 4.dp,
                            end = AssistantSheetInset,
                            top = 16.dp,
                            bottom = 6.dp
                        ),
                        color = assistantTextSecondaryColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // **One card per day.** The rows used to lie bare on the sheet; every list of the
                // app stands on a white card with the round of a card and dividers indented to
                // where the writing begins. Every row is an item of its own: a month may hold
                // hundreds, and only those on screen are composed.
                itemsIndexed(entries, key = { _, conversation -> conversation.id }) { index, conversation ->
                    AssistantGroupPart(
                        isFirst = index == 0,
                        isLast = index == entries.lastIndex,
                        modifier = Modifier.padding(horizontal = AssistantSheetInset)
                    ) {
                        // The divider stands **above** a row and not below it: the last row
                        // then needs no special case, and the round of the card is never cut.
                        if (index > 0) AssistantGroupDivider(indent = DIVIDER_INSET)

                        AssistantHistoryRow(
                            conversation = conversation,
                            onOpen = { onOpen(conversation.id) },
                            onAskAgain = { onAskAgain(conversation.id) },
                            onDelete = { pendingDeleteId = conversation.id }
                        )
                    }
                }
            }

            item(key = "end") { LaunchedEffect(conversations.size) { onEnd() } }

            item(key = "insets") {
                Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
            }
        }
    }
}

/**
 * One stored conversation - question, answer, time.
 *
 * **Why the bin stands there.** It was a swipe before, and a swipe is invisible: it needs a line of
 * text under the list to announce itself, and even then it is a gesture somebody has to be told
 * about. A button is simply there. It costs the width of one icon, and in exchange the list says
 * what can be done with it without a footnote.
 *
 * **Why the time moved.** It sits with the answer now instead of at the end of the row - that end
 * belongs to the bin, and a time squeezed between the answer and a button would make both narrow.
 */
@Composable
private fun AssistantHistoryRow(
    conversation: AssistantConversation,
    onOpen: () -> Unit,
    onAskAgain: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()

            .clickable(role = Role.Button, onClick = onOpen)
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
            // The subject it was about - leave, working time, the safety pass - so a long list is
            // scanned by its symbols before a word is read. The speech bubble remains
            // for a conversation that never reached a subject.
            Icon(
                imageVector = conversation.icon?.vector
                    ?: Icons.AutoMirrored.Outlined.Chat,
                // Decorative: the question beside it carries the content.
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
            // Two lines: with two buttons beside it, one line cut the question off after three
            // words, and the question is what the entry is recognised by.
            Text(
                text = conversation.title.asString(),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = assistantIconTintColor
            )

            // The answer, not the number of lines: what is looked up is what came back. The time
            // stands in front of it, because "yesterday at 17:40" is half of recognising an entry.
            val answer = conversation.answer?.asString()
                ?: pluralStringResource(
                    R.plurals.assistant_history_lines,
                    conversation.size,
                    conversation.size
                )

            Text(
                text = momentOf(conversation.changedAt) + SEPARATOR + answer,
                modifier = Modifier.padding(top = 1.dp),
                color = assistantTextSecondaryColor,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Asked again, the question gets today's answer - the overtime of this morning, not of the
        // day it was stored. Only for a question that was typed; a tapped suggestion has none.
        if (conversation.question != null) {
            AssistantRoundIconButton(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = stringResource(R.string.assistant_history_ask_again),
                onClick = onAskAgain,
                tint = assistantOnActionContainerColor,
                // On the white card: the pale disc of the host's row buttons, not the bar's white.
                containerColor = assistantActionContainerColor
            )
        }

        // The same round ground as the close button beside it. A bare icon between two lines of
        // text looks like decoration; only the ground says that it is a button.
        AssistantRoundIconButton(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.assistant_history_delete_one),
            onClick = onDelete,
            tint = assistantStatusNegativeColor,
            containerColor = assistantNegativeContainerColor
        )
    }
}

/** Between the time and the answer. */
private const val SEPARATOR = " \u00b7 "


/** The divider, one step further in than the rows - as in the function list. */
private val DIVIDER_INSET = 32.dp

/** What stands under one heading: a day, the last week, or a month of what is older. */
private data class HistoryBlock(val day: AssistantDayBucket, val month: YearMonth?) {

    companion object {
        fun of(at: Long): HistoryBlock {
            val day = assistantDayBucket(at)
            return HistoryBlock(day, if (day == AssistantDayBucket.OLDER) YearMonth.from(dateOf(at)) else null)
        }
    }
}

/**
 * When something was said, as short as it stays clear: the time for today and yesterday, the weekday
 * with it for the last week, and the date before that.
 */
@Composable
internal fun momentOf(at: Long): String = written(
    at,
    when (assistantDayBucket(at)) {
        AssistantDayBucket.TODAY, AssistantDayBucket.YESTERDAY -> "Hmm"
        AssistantDayBucket.LAST_WEEK -> "EEEHmm"
        AssistantDayBucket.OLDER -> "dMMMHmm"
    }
)

@Composable
private fun monthOf(at: Long): String = written(at, "yMMMM")

/** [at] with the fields of [skeleton], in the order the language puts them. */
@Composable
private fun written(at: Long, skeleton: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(at, skeleton, locale) {
        dateOf(at).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
    }
}

/** In the zone the days are counted in, see [assistantDayBucket]. */
private fun dateOf(at: Long): ZonedDateTime = Instant.ofEpochMilli(at).atZone(Assistant.clock().zone)

/** What stands there before anything has been asked - and why that is not a fault. */
@Composable
private fun AssistantHistoryEmpty() {
    AssistantEmptyState(
        icon = Icons.Outlined.History,
        title = stringResource(R.string.assistant_history_empty_title),
        text = stringResource(R.string.assistant_history_empty),
        hintIcon = Icons.Outlined.Add,
        hint = stringResource(R.string.assistant_history_empty_hint)
    )
}

/** The search found nothing - which is a different thing from having nothing. */
@Composable
private fun AssistantHistoryNoMatch() {
    Text(
        text = stringResource(R.string.assistant_history_no_match),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 28.dp),
        color = assistantTextSecondaryColor,
        fontSize = 14.sp,
        textAlign = TextAlign.Center
    )
}

@AssistantItemPreviews
@Composable
private fun AssistantHistorySheetPreview() {
    AssistantTheme {
        AssistantBottomSheetPreview {
            AssistantHistoryContent(
                conversations = listOf(
                    AssistantConversation(
                        id = System.currentTimeMillis(),
                        title = UiText.DynamicString("Termin für heute eintragen"),
                        lines = listOf(
                            AssistantMessage(
                                id = 0,
                                role = AssistantRole.USER,
                                text = UiText.DynamicString("Termin für heute eintragen")
                            ),
                            AssistantMessage(
                                id = 1,
                                role = AssistantRole.BOT,
                                text = UiText.DynamicString("Termin 09:00 - 10:00 gespeichert.")
                            )
                        )
                    ),
                    AssistantConversation(
                        id = System.currentTimeMillis() - 86_400_000L,
                        title = UiText.DynamicString("Offene Aufgaben"),
                        lines = listOf(
                            AssistantMessage(
                                id = 1,
                                role = AssistantRole.BOT,
                                text = UiText.DynamicString("Du hast noch 12 offene Aufgaben.")
                            )
                        )
                    )
                ),
                onOpen = {},
                onDelete = {},
                onClear = {}
            )
        }
    }
}

/** The heading of a day block; what is older stands under its month. */
internal fun AssistantDayBucket.labelRes(): Int? = when (this) {
    AssistantDayBucket.TODAY -> R.string.assistant_date_today
    AssistantDayBucket.YESTERDAY -> R.string.assistant_date_yesterday
    AssistantDayBucket.LAST_WEEK -> R.string.assistant_period_last_week
    AssistantDayBucket.OLDER -> null
}
