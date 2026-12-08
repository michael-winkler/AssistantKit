package com.nmd.assistantkit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TimeInputColors
import androidx.compose.material3.TimeInputDefaults
import androidx.compose.material3.TimePickerColors
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/*
 * The colours the assistant brings along.
 *
 * **Why the module carries its own.** It has to look finished in any app: dropped into a host with a bare Material theme it would otherwise fall back on the
 * default palette, and the assistant - a surface that is nothing but chrome around a conversation -
 * would come out in Material's lilac. So it ships a complete set of its own and reads only what a
 * host really owns from [MaterialTheme].
 *
 * **How a host overrides them.** Every value here is a normal `@Composable get()` and reads the
 * scheme of whatever `MaterialTheme` the screen is wrapped in, so a host that has its own look gets
 * it - ground, cards, lines, quiet text and the accent included. The literals of the
 * library's own design fill only the fallback scheme further down, which is what a host that has
 * decided nothing gets.
 *
 * **What stays the module's own.** The aurora. Those five are not roles of any scheme and must not
 * be: motion in a single brand colour reads as a progress bar and not as thinking.
 *
 * **Where the accent is allowed.** The brand colour marks state - a running action, the focused field,
 * the confirmed answer. It is never the colour of the "something is happening" glow: that one runs
 * through the whole aurora, because motion in a single brand colour reads as a progress bar and
 * not as thinking (see [AnimatedBorderPalette]).
 */

/**
 * The brand of the fallback theme - a deep indigo of the library's own.
 *
 * It is only used where no host theme is present: in the previews and in a host that has not
 * wrapped the screen in its own `MaterialTheme`. Everywhere else the brand is the host's
 * `colorScheme.primary` (see [assistantBrandColor]).
 */
internal val AssistantFallbackBrand = Color(0xFF3557C9)

/**
 * The brand at a tone the current ground can carry: the host's `colorScheme.primary`.
 *
 * What fills a button, marks a chosen chip or draws a thin line of brand colour - a host with its
 * own theme gets its own colour here and nothing of the library's.
 */
val assistantBrandColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.primary

/**
 * What goes on top of the brand where it fills. It exists as a name rather than as a literal so
 * that the pairing is stated where it is used.
 */
val assistantOnBrandColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.onPrimary

// The aurora: five colours that carry a running action. Together they read as motion rather than
// as a brand; separately none of them belongs to anything in particular, which is the point.
val AssistantAuroraBlue = Color(0xFF4C8DFF)
val AssistantAuroraViolet = Color(0xFF9B6BFF)
val AssistantAuroraMagenta = Color(0xFFFF5FA2)
val AssistantAuroraAmber = Color(0xFFFFB020)
val AssistantAuroraCyan = Color(0xFF37D6E8)

/** The ground the conversation stands on. */
val assistantBackgroundColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.background

/**
 * The ground of a dialog.
 *
 * Deliberately **not** the sheet colour: a dialog floats over the screen and needs to lift off it,
 * a sheet *is* the screen for as long as it is open. In dark mode the dialog is therefore a step
 * lighter than everything under it. The three-dot menu does not take it: it is drawn as the host
 * app draws its menus, white with a hairline (see `AssistantMoreActions`).
 */
val assistantDialogBackgroundColor: Color
    @Composable
    get() = if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surface
    }

/**
 * The white surface of a sheet - the ground of what lies **on** it.
 *
 * Not the ground of the sheet itself any more: that is [assistantSheetGroundColor]. The name is
 * kept because that is what this colour is used for - the bubble of an answer, a row of the
 * history, the mark of the greeting.
 */
val assistantSheetBackgroundColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.surface

/**
 * The ground a sheet brings with it.
 *
 * **A sheet is a small page.** That is the rule of the host app, and it is the reason its sheets
 * look like its pages: the grey ground underneath, white cards on top of it, rounded and with
 * their dividers indented to where the writing begins. The module used to open its sheets in plain
 * white, which left every list as bare rows parted by hairlines from edge to edge - the one shape
 * that appears nowhere else in the app.
 *
 * So the grey belongs here and the white belongs to the cards ([assistantCardBackgroundColor]).
 * Both come out of the colour scheme, so a host with its own theme keeps its own pair.
 */
val assistantSheetGroundColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.background

/**
 * The round area behind an icon button - in the bar, and beside a row of the history.
 *
 * **A step lighter than what it lies on, not darker.** In the dark theme it was `#131314`, which is
 * the conversation's own background: identical to the top bar it sits in (1.00:1 - the disc simply
 * was not there) and *darker* than the sheet it sits on (1.12:1), so the buttons sank into the page
 * instead of lifting off it. The light theme has always done the right thing with `#F4F4F4`; this
 * is the same gesture the other way round.
 */
val assistantTopBarIconBackgroundColor: Color
    @Composable
    get() = if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        // On a light page that is itself a grey, the disc is **white** - the soft tone would be
        // grey on grey. The host app settles it the same way for its own back button.
        MaterialTheme.colorScheme.surface
    }

/** Icons and text that carry the statement. */
val assistantIconTintColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.onSurface

/**
 * Subordinate text - the explanation under the statement.
 *
 * Both values stay clearly above the minimum of 4.5:1 (~6.4:1 light, ~7.5:1 dark): muted means
 * quieter here, not harder to read.
 */
val assistantTextSecondaryColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.onSurfaceVariant

/**
 * The ground of a card - the white surface a list of the app stands on.
 *
 * The page under it is the grey one; the card is what the grey is not. That is the same pair the
 * app keeps everywhere, and the function list of the assistant keeps it too.
 */
val assistantCardBackgroundColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.surface

/** The arrow at the end of a row: quieter than the writing, and still a shape one can make out. */
val assistantChevronColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.onSurfaceVariant

/**
 * The hairline: between rows, and around a card or a bubble that only shows where it ends.
 *
 * **Not the frame of something to tap.** At 1.24:1 on the sheet (1.25:1 dark) it is barely there,
 * which is right for a line between rows and wrong for a button or a chip - see
 * [assistantControlBorderColor].
 */
val assistantBorderColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.outline

/**
 * A soft brand-coloured area - the ground of a badge, a step card, a draft bubble.
 *
 * **It turns over with the theme, and the writing on it turns with it.** Two attempts got this
 * wrong in opposite directions: a *dark* green ground with the *dark* brand green written on it,
 * which was muddy; and then the pale mint in both themes, which put a near-white slab on a
 * near-black sheet and glared. What works is the ordinary tonal rule - a light ground carries dark
 * writing, a dark ground carries light writing - with the same green at both ends.
 */
val assistantSoftBrandColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.surfaceVariant

/**
 * The **symbol** on the soft green.
 *
 * Only the symbol. A heading on that card takes the ordinary text colour and its second line the
 * ordinary muted one - a card where everything is green reads as one green smear, and the icon
 * stops meaning anything because it no longer stands out from the words beside it.
 */
val assistantOnSoftBrandColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.primary

/** A small heading in the brand colour. */
val assistantHeadingColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.primary

/**
 * "It worked."
 *
 * The brand colour of the host - its `primary`, which a theme keeps readable on both grounds.
 */
val assistantStatusPositiveColor: Color
    @Composable
    get() = assistantBrandColor

/** "It did not work." Same reasoning as above. */
val assistantStatusNegativeColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.error

/**
 * The pale disc of a round button that stands **on a card** - the container roles of the host's
 * scheme. The ground of the bar is the card's own
 * white, and a disc of it on a card is no disc at all.
 */
val assistantActionContainerColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.primaryContainer

/** The symbol on [assistantActionContainerColor]. */
val assistantOnActionContainerColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.onPrimaryContainer

/**
 * The grey disc at the end of a field - the clear cross of the search, on
 * `surfaceVariant`; a disc in the bar's white on the white field
 * was not to be seen.
 */
val assistantFieldActionColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.surfaceVariant

/** The pale red disc of a delete on a card - the scheme's `errorContainer`. */
val assistantNegativeContainerColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.errorContainer

/**
 * The date picker. White throughout instead of Material's grey,
 * writing in the writing colour; `primary` marks today, its outline and its writing.
 */
val assistantDatePickerColors: DatePickerColors
    @Composable
    get() = DatePickerDefaults.colors().copy(
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        headlineContentColor = MaterialTheme.colorScheme.onSurface,
        weekdayContentColor = MaterialTheme.colorScheme.onSurface,
        subheadContentColor = MaterialTheme.colorScheme.onSurface,
        navigationContentColor = MaterialTheme.colorScheme.onSurface,
        yearContentColor = MaterialTheme.colorScheme.onSurface,
        dayContentColor = MaterialTheme.colorScheme.onSurface,
        todayContentColor = MaterialTheme.colorScheme.primary,
        todayDateBorderColor = MaterialTheme.colorScheme.primary,
        dividerColor = MaterialTheme.colorScheme.outline
    )

/**
 * The round clock. What is selected carries `primary`, its area
 * the same colour at twelve percent; what is not selected stands on `surfaceVariant`.
 */
val assistantTimePickerColors: TimePickerColors
    @Composable
    get() = TimePickerDefaults.colors().copy(
        clockDialColor = MaterialTheme.colorScheme.surfaceVariant,
        clockDialSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
        clockDialContentColor = MaterialTheme.colorScheme.onSurface,
        selectorColor = MaterialTheme.colorScheme.primary,
        periodSelectorBorderColor = MaterialTheme.colorScheme.onSurface,
        periodSelectorSelectedContainerColor =
            MaterialTheme.colorScheme.primary.copy(alpha = SELECTED_SURFACE_ALPHA),
        periodSelectorContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        periodSelectorSelectedContentColor = MaterialTheme.colorScheme.primary,
        periodSelectorContentColor = MaterialTheme.colorScheme.onSurface,
        timeSelectorSelectedContainerColor =
            MaterialTheme.colorScheme.primary.copy(alpha = SELECTED_SURFACE_ALPHA),
        timeSelectorContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        timeSelectorSelectedContentColor = MaterialTheme.colorScheme.primary,
        timeSelectorContentColor = MaterialTheme.colorScheme.onSurface
    )

/** Entering the time on the keyboard - the same mappings as the clock. */
val assistantTimeInputColors: TimeInputColors
    @Composable
    get() = TimeInputDefaults.colors().copy(
        periodSelectorBorderColor = MaterialTheme.colorScheme.onSurface,
        periodSelectorSelectedContainerColor =
            MaterialTheme.colorScheme.primary.copy(alpha = SELECTED_SURFACE_ALPHA),
        periodSelectorContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        periodSelectorSelectedContentColor = MaterialTheme.colorScheme.primary,
        periodSelectorContentColor = MaterialTheme.colorScheme.onSurface,
        timeTextFieldColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor =
                MaterialTheme.colorScheme.primary.copy(alpha = SELECTED_SURFACE_ALPHA),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedTextColor = MaterialTheme.colorScheme.primary,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
        )
    )

/** The opacity at which a selection colour becomes an area. */
private const val SELECTED_SURFACE_ALPHA = 0.12f

/**
 * The theme the module falls back on when it is previewed or dropped into a host that has none.
 *
 * A host with its own `MaterialTheme` simply wraps the screen; then this one is never used. It
 * exists so that the module's previews render the way the screen really looks, and so that a
 * first integration shows something finished before the host has decided anything.
 */
@Composable
fun AssistantTheme(content: @Composable () -> Unit) {
    // **A page is grey, what lies on it is white.** The conversation, the function list and the
    // sheets stand on `background`; cards, bubbles and the input bar are `surface`; the field in
    // the bar and the round buttons are `surfaceVariant`. With white on white the cards and the
    // field disappear, so the fallback keeps the three steps apart. `surfaceTint` is the surface
    // itself: no tonal elevation, a card keeps the colour it was given.
    val scheme = if (isSystemInDarkTheme()) {
        androidx.compose.material3.darkColorScheme(
            // The brand lifted to a light tone, with dark writing on it. The deep indigo of the
            // light theme sits near 3:1 on this ground - a link, a heading or a small glyph in it
            // disappears. The light tone carries about 9:1, as fill and as thin line alike.
            primary = Color(0xFFA9BCFF),
            onPrimary = Color(0xFF111213),
            // Filled in rather than left to Material's default: unset, they fall back to the
            // default lilac, and anything drawn on them comes out purple.
            primaryContainer = Color(0xFF2A3A6E),
            onPrimaryContainer = Color(0xFFDCE3FF),
            secondary = Color(0xFF9DB1F2),
            onSecondary = Color(0xFF0F2366),
            secondaryContainer = Color(0xFF2A2C2F),
            onSecondaryContainer = Color(0xFFE8E9EA),
            background = Color(0xFF111213),
            onBackground = Color(0xFFE8E9EA),
            surface = Color(0xFF1E1F21),
            onSurface = Color(0xFFE8E9EA),
            surfaceVariant = Color(0xFF2A2C2F),
            onSurfaceVariant = Color(0xFFA6A9AD),
            surfaceTint = Color(0xFF1E1F21),
            outline = Color(0xFF2E3033),
            outlineVariant = Color(0xFF2E3033),
            surfaceBright = Color(0xFF3A3C3F),
            surfaceDim = Color(0xFF111213),
            surfaceContainerLowest = Color(0xFF0B0C0D),
            surfaceContainerLow = Color(0xFF1A1B1D),
            surfaceContainer = Color(0xFF1E1F21),
            surfaceContainerHigh = Color(0xFF26282A),
            surfaceContainerHighest = Color(0xFF2A2C2F)
        )
    } else {
        androidx.compose.material3.lightColorScheme(
            primary = AssistantFallbackBrand,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE3E8FA),
            onPrimaryContainer = Color(0xFF0F2366),
            secondary = Color(0xFF3557C9),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE3E8FA),
            onSecondaryContainer = Color(0xFF0F2366),
            background = Color(0xFFF2F3F5),
            onBackground = Color(0xFF1A1C1E),
            surface = Color.White,
            onSurface = Color(0xFF1A1C1E),
            surfaceVariant = Color(0xFFE7E9EC),
            onSurfaceVariant = Color(0xFF5E6368),
            surfaceTint = Color.White,
            outline = Color(0xFFE3E5E8),
            outlineVariant = Color(0xFFE3E5E8),
            surfaceBright = Color.White,
            surfaceDim = Color(0xFFDDE0E3),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFFAFBFC),
            surfaceContainer = Color(0xFFF2F3F5),
            surfaceContainerHigh = Color(0xFFECEEF1),
            surfaceContainerHighest = Color(0xFFE7E9EC)
        )
    }

    // The expressive theme, as a current Material 3 app uses it: a button must not feel different
    // in the assistant from one page further on.
    MaterialExpressiveTheme(colorScheme = scheme, content = content)
}