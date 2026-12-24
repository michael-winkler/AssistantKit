package com.nmd.assistantkit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.nmd.assistantkit.R
import kotlinx.coroutines.delay

/*
 * The handful of building blocks the assistant screen needs - built into the module.
 *
 * **Why copies and not the host's.** A module that reached into the app for its header, its sheet
 * and its buttons would not be portable at all: it would compile only in the one app it was cut
 * out of. These are therefore plain Material3 constructions with no dependency beyond Compose, and
 * they take their colours from [AssistantTheme], which a host can override wholesale.
 *
 * They are deliberately small. Anything a host wants to look different it gets by wrapping the
 * screen in its own `MaterialTheme`; there is no second set of parameters here for the same effect.
 */

/**
 * The header of the assistant: title, one quiet line under it, the way back and the menu.
 *
 * **The title stands on the left and the way back is a chevron.** Both used to be the other way
 * round - a centred heading and Material's arrow - and inside the first host app that made the
 * assistant the one screen that opened differently from every other one. The app has pointed back
 * with a chevron since its first version, and it puts its headings against the left margin; a
 * module that is meant to feel like a part of it follows both.
 *
 * The bar carries the colour of the **page**, not of a card. That is what makes the soft disc under
 * the chevron a shape at all: on a light page that is itself a grey, the disc is white, and on a
 * white bar it would not be there.
 */
@Composable
internal fun AssistantTopBar(
    title: String,
    subtitle: String? = null,
    onNavigationClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    // **The bar keeps to the column of the conversation.** On a wide window it ran from edge to
    // edge while the conversation under it stands in the middle at [assistantContentMaxWidth]: the chevron
    // and the buttons stood far out at the window's edges, every page of the app puts them over the
    // edges of its content. The white stays edge to edge - only the buttons move in.
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val side = ((maxWidth - assistantContentMaxWidth()) / 2).coerceAtLeast(0.dp)
        if (maxWidth >= WideBarMinWidth) {
            CompositionLocalProvider(LocalBarButtonSize provides WideBarButtonSize) {
                AssistantSlimBar(title, subtitle, onNavigationClick, actions, side)
            }
        } else {
            AssistantTopBarRow(title, subtitle, onNavigationClick, actions, Modifier.padding(horizontal = side))
        }
    }
}

/**
 * The bar on a wide window, measured like the host app's slim bar there: 14 dp over and 16 dp
 * under a row of at least 44 dp, discs of 44 dp, the page's margin from the chevron to the title,
 * and a title of 24 sp. Material's bar stood 8 dp higher, kept 20 dp before the title and wrote it
 * smaller - next to any page of the app the assistant looked like a different app.
 */
@Composable
private fun AssistantSlimBar(
    title: String,
    subtitle: String?,
    onNavigationClick: (() -> Unit)?,
    actions: @Composable () -> Unit,
    side: Dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
            )
            .padding(
                start = side + BarMargin,
                end = side + BarMargin,
                top = WideBarTopPadding,
                bottom = WideBarBottomPadding
            )
            .heightIn(min = WideBarButtonSize),
        horizontalArrangement = Arrangement.spacedBy(BarMargin),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onNavigationClick != null) {
            val backText = stringResource(R.string.assistant_action_back)
            AssistantTooltip(text = backText) {
                FilledTonalIconButton(
                    onClick = onNavigationClick,
                    modifier = Modifier.size(WideBarButtonSize),
                    shapes = assistantIconButtonShapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = assistantTopBarIconBackgroundColor,
                        contentColor = assistantIconTintColor
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = backText,
                        modifier = Modifier.size(BackIconSize)
                    )
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = WideTitleSize,
                lineHeight = WideTitleLine,
                fontWeight = FontWeight.Bold,
                color = assistantIconTintColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 14.sp,
                    color = assistantTextSecondaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // The page's margin between two buttons as well - they stood touching.
        Row(
            horizontalArrangement = Arrangement.spacedBy(BarMargin),
            verticalAlignment = Alignment.CenterVertically
        ) { actions() }
    }
}

@Composable
private fun AssistantTopBarRow(
    title: String,
    subtitle: String?,
    onNavigationClick: (() -> Unit)?,
    actions: @Composable () -> Unit,
    modifier: Modifier
) {
    TopAppBar(
        modifier = modifier,
        expandedHeight = TOP_BAR_HEIGHT,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        ),
        title = {
            // One line, both of them. The subtitle here carries the user's question, and a question
            // is of any length: wrapped, it pushes itself under the buttons left and right and the
            // bar grows with it. Shortened, it stays a bar.
            Column {
                Text(
                    text = title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = assistantIconTintColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = assistantTextSecondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            if (onNavigationClick != null) {
                // **The disc is the button.** It used to be a box drawn inside a 48 dp
                // `IconButton`, which centred it and left whatever was over - the disc then stood
                // 8 dp from the edge where the app puts its own at 16, and the title followed
                // wherever the slot happened to end. Here the distances are stated: edge, margin,
                // disc, the same margin, title.
                val backText = stringResource(R.string.assistant_action_back)
                AssistantTooltip(text = backText) {
                    FilledTonalIconButton(
                        onClick = onNavigationClick,
                        modifier = Modifier
                            .padding(start = BarMargin - BarSlotPadding, end = BarMargin)
                            .size(BackDiscSize),
                        shapes = assistantIconButtonShapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = assistantTopBarIconBackgroundColor,
                            contentColor = assistantIconTintColor
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            // Click target without text: it has to be labelled.
                            contentDescription = backText,
                            modifier = Modifier.size(BackIconSize)
                        )
                    }
                }
            }
        },
        // **The right edge mirrors the left, and two buttons keep the page's margin between them.**
        // The discs are as big as they are drawn - 44 dp, the host app's - and only Material's
        // 4 dp slot stands before the edge. They used to be 40 dp, stood 12 dp from the edge and
        // touched each other, where every page of the app keeps 16 dp to the edge and between two.
        actions = {
            Row(
                modifier = Modifier.padding(end = BarMargin - BarSlotPadding),
                horizontalArrangement = Arrangement.spacedBy(BarMargin),
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions()
            }
        }
    )
}

/** The bar's height - two short lines plus air, not Material's single-line default. */
private val TOP_BAR_HEIGHT = 60.dp

/** The disc under the chevron, and the chevron on it - the host app's own measurements. */
private val BackDiscSize = 44.dp
private val BackIconSize = 24.dp

/** The margin of a page, and what Material already puts in front of its navigation slot. */
private val BarMargin = 16.dp
private val BarSlotPadding = 4.dp

/** From this width the bar takes the measurements of the host app's slim bar. */
private val WideBarMinWidth = 600.dp
private val WideBarTopPadding = 14.dp
private val WideBarBottomPadding = 16.dp
private val WideBarButtonSize = 44.dp
private val WideTitleSize = 24.sp
private val WideTitleLine = 30.sp


/** The rounding of a menu - the host app's, softer than a card's. */
private val MenuShape = RoundedCornerShape(18.dp)

/** The hairline around a menu - as thin as the line between two rows of a group. */
private val MenuBorderWidth = 1.dp

/** The glyph of a menu entry - the host app's size. */
private val MenuIconSize = 20.dp

/** The disc of the bar's buttons - the host app's 44 dp, on a phone as on a wide window. */
private val LocalBarButtonSize = staticCompositionLocalOf { 44.dp }

/**
 * The three-dot menu.
 *
 * The `dismiss` passed in has to stand first in every entry: a menu that stays open after the
 * choice covers the screen it has just changed.
 */
@Composable
internal fun AssistantMoreActions(
    modifier: Modifier = Modifier,
    content: @Composable (dismiss: () -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val dismiss = { expanded = false }

    Box(modifier = modifier) {
        val moreText = stringResource(R.string.assistant_action_more)
        AssistantTooltip(text = moreText) {
            FilledTonalIconButton(
                onClick = { expanded = true },
                modifier = Modifier.size(LocalBarButtonSize.current),
                shapes = assistantIconButtonShapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = assistantTopBarIconBackgroundColor,
                    contentColor = assistantIconTintColor
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    // Click target without text: it has to be labelled.
                    contentDescription = moreText,
                    tint = assistantIconTintColor
                )
            }
        }

        AssistantMenu(expanded = expanded, onDismiss = dismiss) { content(dismiss) }
    }
}

/**
 * A menu that opens at what it belongs to.
 *
 * **The host app's menu, not Material's.** The apps draw every menu alike: the white of a card, a
 * rounding of 18 dp, a hairline in the colour of the dividers and no shadow or tonal lift. The
 * module's menu stood in the dialog colour with Material's rounding and shadow - beside the app's own
 * menus a foreign body, which a module must not be.
 */
@Composable
internal fun AssistantMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        // The disc of the three dots is the whole button, so the menu's edge is the disc's - on the
        // page margin.
        offset = DpOffset(x = 0.dp, y = 0.dp),
        properties = PopupProperties(focusable = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MenuShape,
        // Neither of the two - the hairline alone sets the white menu off the white cards.
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(MenuBorderWidth, MaterialTheme.colorScheme.outlineVariant)
    ) {
        content()
    }
}

/** One entry of the three-dot menu. The icon is decorative - the label says the same. */
@Composable
internal fun AssistantMoreActionsItem(
    text: String,
    imageVector: ImageVector,
    dismiss: () -> Unit,
    onClick: () -> Unit,
    enabled: Boolean = true,
    supporting: String? = null,
    trailing: String? = null
) {
    DropdownMenuItem(
        text = {
            Column {
                Text(
                    text = text,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    color = if (enabled) assistantIconTintColor else assistantTextSecondaryColor
                )
                if (!supporting.isNullOrBlank()) {
                    Text(
                        text = supporting,
                        color = assistantTextSecondaryColor,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        },
        trailingIcon = trailing?.let {
            {
                Text(text = it, color = assistantTextSecondaryColor, fontSize = 14.sp)
            }
        },
        // **The glyphs of a menu are quiet**, as in the host app: recognised in passing, not seen
        // first - so the softer tone and 20 dp, not the writing's colour at 24 dp.
        leadingIcon = {
            Icon(
                imageVector = imageVector,
                contentDescription = null,
                modifier = Modifier.size(MenuIconSize),
                tint = assistantTextSecondaryColor
            )
        },
        enabled = enabled,
        onClick = {
            dismiss()
            onClick()
        }
    )
}

/** A secondary button - the shape the sheet uses for "open". */
@Composable
internal fun AssistantOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageVector: ImageVector? = null,
    enabled: Boolean = true,
    contentColor: Color? = null
) {
    OutlinedButton(
        onClick = onClick,
        // A floor, not a fixed height: it grows with an enlarged system font - like the host app's
        // own buttons.
        modifier = modifier.defaultMinSize(minHeight = AssistantButtonHeight),
        enabled = enabled,
        colors = if (contentColor == null) {
            ButtonDefaults.outlinedButtonColors()
        } else {
            ButtonDefaults.outlinedButtonColors(contentColor = contentColor)
        },
        // Said, not Material's own: that is the hairline `outline` (1.24:1). A button to tap takes
        // the frame of a control - see [assistantControlBorderColor].
        // hairline: only while disabled - a disabled control is exempt from the 3:1.
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) assistantControlBorderColor else assistantBorderColor
        ),
        contentPadding = AssistantButtonPadding
    ) {
        AssistantButtonContent(text = text, imageVector = imageVector)
    }
}

/** What a button of the assistant is at least - the host app's buttons ([AssistantStyle.buttonHeight]). */
internal val AssistantButtonHeight: Dp
    get() = assistantStyle.buttonHeight

/** The air at the sides of a button - the host app's buttons. */
internal val AssistantButtonPadding = PaddingValues(horizontal = 24.dp)

/**
 * The inside of a button, as a Material 3 app's buttons draw it: the
 * mark keeps the start, the writing the middle of what is left beside it - so two buttons under
 * each other start their marks at the same place.
 */
@Composable
internal fun AssistantButtonContent(text: String, imageVector: ImageVector?, color: Color = LocalContentColor.current) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (imageVector != null) {
            Icon(
                imageVector = imageVector,
                // Decorative: the label beside it already carries the meaning.
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(20.dp),
                tint = color
            )
        }
        // One line. Where these stand two to a row the row itself gives way (see the summary
        // card), so the label never has to be squeezed.
        Text(
            text = text,
            modifier = Modifier.padding(start = if (imageVector != null) 30.dp else 0.dp),
            color = color,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

/**
 * A round icon button, as the sheets of the module use it.
 *
 * **Why it is one thing and not three.** The history had a close cross with no ground at all and,
 * two rows below it, a bin sitting in a grey circle - the same kind of button, drawn two different
 * ways, a centimetre apart. On a screen that reads as two different *kinds* of thing, and the
 * reader spends a moment working out which. The picker had a third variant again.
 *
 * The size is settled here as well: the icon looked smaller in the circle than the bare one beside
 * it, because a bare `IconButton` draws at 24dp and the one in the circle had been given 20.
 *
 * @param tint The symbol's colour. Grey for what a row offers in passing, the text colour for what
 * closes a sheet.
 */
@Composable
internal fun AssistantRoundIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = assistantIconTintColor,
    containerColor: Color = assistantTopBarIconBackgroundColor
) {
    // **The disc is the button, not a circle drawn inside one.** It used to be a `Box` with a grey
    // background inside a plain `IconButton`, and a button built that way cannot take part in the
    // pressed shape: what Material deforms is the container of the button, and the container was
    // transparent - the deformation would have happened to the ripple behind a disc that stayed
    // round. As the container itself, the disc gives way under the finger like every other icon
    // button of the app.
    //
    // The 48 dp of a touch target are said out loud here. A plain `IconButton` reserves them by
    // itself; the filled one is a `Surface` and is exactly as big as it is told to be, so without
    // the first modifier the disc would lose the ten dp of air that keep two buttons in a row
    // apart.
    AssistantTooltip(text = contentDescription) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = assistantIconButtonShapes(),
            modifier = modifier
                .minimumInteractiveComponentSize()
                .size(RoundButtonSize),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = containerColor,
                contentColor = tint
            )
        ) {
            Icon(
                imageVector = imageVector,
                // Click target without text: it has to be labelled.
                contentDescription = contentDescription,
                modifier = Modifier.size(RoundButtonIconSize)
            )
        }
    }
}

/**
 * The long-press hint every icon button of the assistant carries - with the same text as its
 * `contentDescription`, so an icon says to a sighted user what it says to a screen reader.
 */
@Composable
internal fun AssistantTooltip(text: String, content: @Composable () -> Unit) {
    TooltipBox(
        // Named rather than left to the default: the default overload is gone, and above the
        // button is where the hints of this module appear.
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            TooltipAnchorPosition.Above
        ),
        tooltip = { PlainTooltip { Text(text = text) } },
        state = rememberTooltipState(),
        content = content
    )
}

/** The ground of a round icon button. */
private val RoundButtonSize = 38.dp

/**
 * The air the 48 dp touch target leaves on each side of the disc.
 *
 * It is invisible, and that is the trap: a button set flush with a padding ends that much short of
 * every edge beside it. A row that ends in one subtracts it, so the disc and not the touch target
 * lines up with the content above and below.
 */
internal val AssistantRoundButtonAir = (48.dp - RoundButtonSize) / 2

/** The symbol on it - the same everywhere, so two of them side by side are the same size. */
private val RoundButtonIconSize = 21.dp

/** One entry of the search picker. */
data class AssistantPickerItem(val key: String, val title: String)

/**
 * The picker a multi-step operation opens when a step has more choices than fit into chips.
 *
 * With a search field, because the lists it shows are cost units and activities - hundreds of
 * entries, of which the user knows the one they want.
 */
@Composable
internal fun AssistantPickerSheet(
    title: String,
    items: List<AssistantPickerItem>,
    onSelect: (AssistantPickerItem) -> Unit,
    onDismiss: () -> Unit,
    selectedKey: String? = null
) {
    // The same two states as every other sheet of the module: shown or gone. A half-open sheet is
    // a third state somebody has to get out of again, and none of these has anything to show at
    // half height.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    // Saveable: the sheet stays open across a rotation (its state is the ViewModel's), and the
    // search typed into it should stay with it.
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(items, query) {
        if (query.isBlank()) items else items.filter { it.title.contains(query, true) }
    }
    // The marked entry stands in view on opening - in a list of hundreds it would otherwise be
    // marked where nobody sees it.
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    )

    AssistantBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // No close button, as on every sheet of the app: scrim, back and the handle close it.
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = AssistantSheetInset, vertical = 8.dp),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = assistantIconTintColor
        )

        // A **placeholder**, and one that says searching. It was a label reading "Auswählen"
        // before - the name of the action the sheet performs, not of what the field does, so the
        // one thing on screen that could be typed into looked like a heading.
        AssistantSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.assistant_picker_search),
            clearContentDescription = stringResource(R.string.assistant_search_clear),
            modifier = Modifier.padding(horizontal = AssistantSheetInset, vertical = 8.dp)
        )

        // **The list stands on a card, not on the sheet.** Bare rows running from edge to edge and
        // parted by hairlines across the full width are the one list shape the host app uses
        // nowhere; every list of a page and of a sheet is a white group with the round of a card.
        AssistantGroup(modifier = Modifier.padding(horizontal = AssistantSheetInset)) {
            LazyColumn(state = listState, modifier = Modifier.heightIn(max = PickerListHeight)) {
                // Nothing found is a different thing from nothing there, and both used to be a
                // blank sheet - which reads as a fault in the search rather than an answer from it.
                if (shown.isEmpty()) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(PickerEmptyHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(
                                    if (items.isEmpty()) {
                                        R.string.assistant_picker_empty
                                    } else {
                                        R.string.assistant_picker_no_match
                                    }
                                ),
                                modifier = Modifier.padding(horizontal = 32.dp),
                                color = assistantTextSecondaryColor,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                itemsIndexed(shown, key = { _, item -> item.key }) { index, item ->
                    // The divider stands **above** the row and not below it, the way a group draws
                    // it: the last row then needs no special case, and the round of the card is
                    // never cut by a line.
                    if (index > 0) AssistantGroupDivider()

                    AssistantPickerRow(
                        item = item,
                        isSelected = item.key == selectedKey,
                        onClick = { onSelect(item) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
    }
}

/**
 * One row of the choice - the row of a group, with a tick at its end.
 *
 * The measurements are those of a group row of the host app - 68 dp high, 18 dp from the edge - so
 * a list in a sheet of the assistant reads at the same pace as a list on one of its pages. The
 * current choice is marked twice over, by the tick and by the half-bold type: colour alone would
 * carry no statement.
 */
@Composable
private fun AssistantPickerRow(
    item: AssistantPickerItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val brand = assistantBrandColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AssistantGroupRowHeight)
            // **The same mark the app's own picker carries.** The chosen row gets a bar at its
            // start edge, the half-bold type in the brand colour and the tick - three signals, none
            // of which is colour on its own. It needs no rounding: `AssistantGroup` clips its
            // content to the card, so on the first and the last row the bar takes that corner with
            // it. Before the click, so the touch feedback runs over the mark instead of under it.
            .drawBehind {
                if (isSelected) {
                    drawRect(color = brand, size = Size(SelectedBarWidth.toPx(), size.height))
                }
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = AssistantGroupIndent, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = item.title,
            modifier = Modifier.weight(1f),
            color = if (isSelected) brand else assistantIconTintColor,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
        )

        if (isSelected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                // The row is the operating target; the tick only repeats its state.
                contentDescription = null,
                tint = brand,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * How tall the list may become.
 *
 * A fixed ceiling rather than a `weight`: it keeps the sheet at a calm size instead of letting it
 * jump with the number of hits, which is how the same choice in the app's own forms behaves.
 */
private val PickerListHeight = 420.dp

/** How wide the mark at the start edge of the chosen row is - as in the app's own picker. */
private val SelectedBarWidth = 3.dp

/** What the card keeps while it holds nothing but the remark that there is nothing. */
private val PickerEmptyHeight = 120.dp


/** Below this window height a month grid or a clock face no longer fits - see [isShortWindow]. */
private val SHORT_WINDOW_HEIGHT = 480.dp

/**
 * The question before something is deleted - every delete of the module asks first, as every
 * delete of the host app does (skill `ui/loading-and-feedback`). The confirm button carries the
 * red of a delete and says what it does.
 */
@Composable
internal fun AssistantConfirmDeleteDialog(
    title: String,
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = assistantDialogBackgroundColor,
        title = { Text(text = title) },
        text = { Text(text = text) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = assistantStatusNegativeColor
                )
            ) {
                Text(text = stringResource(R.string.assistant_action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * The date picker of a step that asks for a day - the host app's calendar dialog, rebuilt.
 *
 * **It looks like the one of the app because it is the same construction.** It used to be a plain
 * dialog around the calendar: the platform's width, narrower on a phone than the 360 dp a month grid
 * needs, so the Sunday column was cut in half; Material's grey under a white row of buttons; its
 * "Datum auswählen" and pencil; green answers. The app's dialog is white throughout, names the field,
 * has no pencil and answers in the writing colour.
 *
 * In a short window it switches to the input variant, as the app's does: a month grid does not fit
 * between the system bars of a phone lying on its side.
 */
@Composable
internal fun AssistantDatePickerDialog(
    datePickerState: DatePickerState,
    onDismissRequest: () -> Unit,
    onConfirm: (Long?) -> Unit
) {
    // Asked here, before the dialog opens: inside it the window would be the dialog's own.
    val shortWindow = isShortWindow()

    LaunchedEffect(shortWindow) {
        datePickerState.displayMode = if (shortWindow) DisplayMode.Input else DisplayMode.Picker
    }

    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            // "Übernehmen", not "Absenden". Nothing is sent by picking a date - what is sent is
            // the operation at the end, and using the same word for both promises something here
            // that does not happen.
            AssistantDialogButton(
                text = stringResource(R.string.assistant_action_apply),
                onClick = { onConfirm(datePickerState.selectedDateMillis) }
            )
        },
        dismissButton = {
            AssistantDialogButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismissRequest
            )
        },
        colors = assistantDatePickerColors
    ) {
        DatePicker(
            state = datePickerState,
            colors = assistantDatePickerColors,
            title = {
                Text(
                    text = stringResource(R.string.assistant_picker_date),
                    // The padding Material gives its own title - without it the heading would
                    // stand against the edge of the dialog.
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                    style = MaterialTheme.typography.labelMedium
                )
            },
            showModeToggle = false
        )
    }
}

/**
 * The time picker of a step that asks for an hour - the host app's time dialog, rebuilt for the
 * same reason as [AssistantDatePickerDialog]: it had a dial of the default colours on the sheet
 * white and green answers, the app's has its own grey dial, a title and answers in the writing
 * colour.
 */
@Composable
internal fun AssistantTimePickerDialog(
    timePickerState: TimePickerState,
    onDismissRequest: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    // **The dial or the two fields, depending on the room.** The clock face needs the height of a
    // portrait phone; lying on its side there is not enough, and Material does not fall back on its
    // own - it simply draws past the edge. Two fields fit anywhere and are no worse for typing
    // "07:30", which is what most people do here anyway.
    val shortWindow = isShortWindow()

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            AssistantDialogButton(
                text = stringResource(R.string.assistant_action_apply),
                onClick = { onConfirm(timePickerState.hour, timePickerState.minute) }
            )
        },
        dismissButton = {
            AssistantDialogButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismissRequest
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.assistant_picker_time),
                style = MaterialTheme.typography.labelMedium
            )
        },
        text = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (shortWindow) {
                    TimeInput(state = timePickerState, colors = assistantTimeInputColors)
                } else {
                    TimePicker(state = timePickerState, colors = assistantTimePickerColors)
                }
            }
        }
    )
}

/**
 * Whether the window is too short for a month grid or a clock face - under 480 dp, the height a
 * phone lying on its side has. From the window, not from `Configuration`: the latter is the
 * device's idea of the screen and does not follow a resized or split window.
 */
@Composable
private fun isShortWindow(): Boolean {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return height < SHORT_WINDOW_HEIGHT
}

/**
 * An answer of a dialog - a pill that changes shape under the
 * finger, written in the writing colour and not in the accent.
 */
@Composable
private fun AssistantDialogButton(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(
            shape = CircleShape,
            pressedShape = ButtonDefaults.pressedShape
        ),
        colors = ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        Text(text = text)
    }
}

/**
 * Clears the input focus as soon as the keyboard disappears.
 *
 * Without it the input field keeps standing there with a coloured border and a blinking cursor
 * after the keyboard has gone - the row looks as if it were waiting for something that can no
 * longer be typed.
 *
 * **A moment's patience - the keyboard blinks when the window turns.** Turning the device tears the
 * input connection down and builds it up again; for a frame or two the system reports no keyboard
 * at all. Answered at once, that took the focus off the field, and the keyboard closed under the
 * typing hand with every turn. The report counts once it has held for [IME_SETTLE_MILLIS]; a
 * keyboard that comes back sooner restarts the effect and cancels the wait.
 *
 * Needs `android:windowSoftInputMode="adjustResize"` in the host's manifest; without it the system
 * reports no reliable IME insets.
 */
@Composable
internal fun AssistantClearFocusOnKeyboardHide() {
    val imeVisible = WindowInsets.isImeVisible
    val focusManager = LocalFocusManager.current
    var wasVisible by remember { mutableStateOf(false) }

    LaunchedEffect(imeVisible) {
        val keyboardWasSeen = wasVisible
        wasVisible = imeVisible
        clearFocusOnceKeyboardStaysGone(
            imeVisible = imeVisible,
            keyboardWasSeen = keyboardWasSeen,
            clearFocus = { focusManager.clearFocus(force = true) }
        )
    }
}

/**
 * The decision of [AssistantClearFocusOnKeyboardHide], apart from Compose so a test can hold the
 * clock: only a keyboard that was there can have gone, and only once its absence has held for
 * [IME_SETTLE_MILLIS]. Cancelled - the keyboard came back - it clears nothing.
 */
internal suspend fun clearFocusOnceKeyboardStaysGone(
    imeVisible: Boolean,
    keyboardWasSeen: Boolean,
    clearFocus: () -> Unit
) {
    if (imeVisible || !keyboardWasSeen) return
    delay(IME_SETTLE_MILLIS)
    clearFocus()
}

/**
 * How long the report "no keyboard" has to hold before it is believed: long enough for a turn of
 * the device or the change from one field to the next, short enough that nobody notices the focus
 * going after the keyboard has really been closed.
 */
internal const val IME_SETTLE_MILLIS = 250L

/**
 * A single action in the header - a round, tinted button with a long-press hint.
 *
 * From two actions onwards [AssistantMoreActions] applies instead. The hint text and the
 * `contentDescription` are the same string on purpose: an icon without a label says as little to a
 * sighted user as it does to a screen reader.
 */
@Composable
internal fun AssistantTooltipAction(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    TooltipBox(
        // The position is named rather than left to the default: the default overload is gone, and
        // above the button is where this tooltip has always appeared.
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            TooltipAnchorPosition.Above
        ),
        tooltip = { PlainTooltip { Text(text = contentDescription) } },
        state = rememberTooltipState()
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier.size(LocalBarButtonSize.current),
            shapes = assistantIconButtonShapes(),
            enabled = enabled,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = assistantTopBarIconBackgroundColor,
                contentColor = assistantIconTintColor,
                // Material dims a disabled tonal button by lightening its own container. Here the
                // container is the header's own grey, so the fade has to be said explicitly -
                // otherwise a blocked button looks exactly like a working one.
                disabledContainerColor = assistantTopBarIconBackgroundColor
                    .copy(alpha = DISABLED_ALPHA),
                disabledContentColor = assistantIconTintColor.copy(alpha = DISABLED_ALPHA)
            )
        ) {
            Icon(imageVector = imageVector, contentDescription = contentDescription)
        }
    }
}

/**
 * A heading inside the three-dot menu.
 *
 * **Why a menu needs headings at all.** Five entries under each other are five decisions: does this
 * one change what is on screen, or does it leave it alone? Two words above each block answer that
 * before the question is asked - and the block that changes the conversation is then visibly not
 * the block that only explains something.
 *
 * It is not a menu entry: it cannot be tapped, and a screen reader announces it as a heading rather
 * than as a sixth option that does nothing.
 */
@Composable
internal fun AssistantMenuSection(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp)
            .semantics { heading() },
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = assistantTextSecondaryColor
    )
}

/** Material's own value for something that is there but cannot be used. */
private const val DISABLED_ALPHA = 0.38f