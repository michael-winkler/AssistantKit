package com.nmd.assistantkit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The measure of a column of the host app - one column of a page, and what a page of one column is
 * at most. On a tablet held upright or an open foldable the assistant used to run across the whole
 * window, up to 1144 dp, while every page of the app stands in the middle at this width. The host
 * says it ([AssistantStyle.columnWidth]).
 */
internal val AssistantColumnWidth: Dp
    get() = assistantStyle.columnWidth

/** The gap between the two columns of a page lying down ([AssistantStyle.columnGap]). */
internal val AssistantColumnGap: Dp
    get() = assistantStyle.columnGap

/** From this width on a window has room for two columns - Material's **expanded** width class. */
private val ExpandedWidth = 840.dp

/** From this width on a window is **medium** wide. */
private val MediumWidth = 600.dp

/** Below this height a window is **compact** in height - a telephone lying on its side. */
private val CompactHeight = 480.dp

/**
 * Does the window take two columns - the rule of Material's window size classes.
 *
 * Two columns when the window is expanded wide (840 dp and more), or at least medium wide (600 dp)
 * **and** of compact height (under 480 dp): a telephone lying down gets two on purpose, its height
 * is too small to scroll one long column. One column everywhere else - a telephone upright, a
 * tablet upright, an open foldable, a split-screen half.
 *
 * These are Material's window size classes, so the assistant takes two columns exactly where an
 * adaptive app does; `AssistantWindowTest` walks the rule through its corners.
 */
internal fun isAssistantTwoColumn(width: Dp, height: Dp): Boolean =
    width >= ExpandedWidth || (width >= MediumWidth && height < CompactHeight)

/** The same question, asked of the window - not of the screen, so a split window gets its answer. */
@Composable
internal fun isAssistantTwoColumn(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        isAssistantTwoColumn(size.width.toDp(), size.height.toDp())
    }
}

/**
 * The widest the column of the assistant gets - the host app's page: one column of
 * [AssistantColumnWidth], or two and their gap, **plus** the margin on both sides, which every part
 * of the column (the conversation, the input, the bar) takes off inside it.
 */
internal fun assistantContentMaxWidth(twoColumn: Boolean): Dp =
    (if (twoColumn) AssistantColumnWidth * 2 + AssistantColumnGap else AssistantColumnWidth) +
            AssistantContentInset * 2

/** The same, for the window the assistant stands in. */
@Composable
internal fun assistantContentMaxWidth(): Dp = assistantContentMaxWidth(isAssistantTwoColumn())

/**
 * The widest an answer or a question may get: most of the column on a telephone, never more than a
 * column of the app. Across a tablet lying down an answer ran nearly 1000 dp from its first word to
 * its last - a line the eye does not find its way back across.
 */
internal fun assistantBubbleMaxWidth(available: Dp): Dp =
    minOf(available * BUBBLE_SHARE, AssistantColumnWidth)

/** How much of a narrow column a bubble takes - the rest marks who is speaking. */
private const val BUBBLE_SHARE = 0.86f