package com.nmd.assistantkit.ui

import android.content.res.Configuration
import androidx.compose.ui.tooling.preview.Preview

/**
 * The renderings every screen of the module is checked against - the devices an adaptive app is
 * checked on.
 *
 * Phone upright and lying down, tablet upright and lying down, each light and dark. Landscape is
 * not optional here: the input row, the jump button and the conversation each take their own side
 * insets, and that is exactly the arrangement a portrait-only preview never shows. Tablets are a
 * use case of the app, so they are checked as well.
 *
 * **Every one of them draws its own ground.** Without `showBackground` a preview renders onto
 * nothing and the tool composites it over whatever the editor happens to be - a dark canvas for a
 * light element, most of the time. Colours judged against that are colours judged against the wrong
 * surface, and a border or a divider that looks wrong there may be perfectly right on the screen.
 * The two values are the module's own [assistantBackgroundColor] in each theme.
 */
@Preview(
    name = "Handy hoch hell",
    device = PHONE_PORTRAIT,
    showBackground = true,
    backgroundColor = PREVIEW_LIGHT
)
@Preview(
    name = "Handy hoch dunkel",
    device = PHONE_PORTRAIT,
    showBackground = true,
    backgroundColor = PREVIEW_DARK,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Preview(
    name = "Handy quer hell",
    device = PHONE_LANDSCAPE,
    showBackground = true,
    backgroundColor = PREVIEW_LIGHT
)
@Preview(
    name = "Handy quer dunkel",
    device = PHONE_LANDSCAPE,
    showBackground = true,
    backgroundColor = PREVIEW_DARK,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Preview(
    name = "Tablet hoch hell",
    device = TABLET_PORTRAIT,
    showBackground = true,
    backgroundColor = PREVIEW_LIGHT
)
@Preview(
    name = "Tablet hoch dunkel",
    device = TABLET_PORTRAIT,
    showBackground = true,
    backgroundColor = PREVIEW_DARK,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Preview(
    name = "Tablet quer hell",
    device = TABLET_LANDSCAPE,
    showBackground = true,
    backgroundColor = PREVIEW_LIGHT
)
@Preview(
    name = "Tablet quer dunkel",
    device = TABLET_LANDSCAPE,
    showBackground = true,
    backgroundColor = PREVIEW_DARK,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
annotation class AssistantScreenPreviews

/**
 * Light and dark for a single element - a bubble, a chip, a row of the sheet.
 *
 * On a ground, for the reason given above: an element seen against nothing is an element whose
 * colours cannot be judged.
 */
@Preview(name = "Komponente hell", showBackground = true, backgroundColor = PREVIEW_LIGHT)
@Preview(
    name = "Komponente dunkel",
    showBackground = true,
    backgroundColor = PREVIEW_DARK,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
annotation class AssistantItemPreviews

/** A phone upright - the same spec as the app's previews. */
private const val PHONE_PORTRAIT = "spec:width=412dp,height=915dp"

/** A phone lying down. */
private const val PHONE_LANDSCAPE = "spec:width=915dp,height=412dp"

/** A tablet upright. */
private const val TABLET_PORTRAIT = "spec:width=800dp,height=1280dp"

/** A tablet lying down. */
private const val TABLET_LANDSCAPE = "spec:width=1280dp,height=800dp"

/** The ground of a light preview - the same white the conversation stands on. */
private const val PREVIEW_LIGHT = 0xFFFFFFFF

/** The ground of a dark preview - the same near-black. */
private const val PREVIEW_DARK = 0xFF131314