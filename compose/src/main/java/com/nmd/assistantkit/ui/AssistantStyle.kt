package com.nmd.assistantkit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nmd.assistantkit.core.Assistant

/**
 * The measures and the few tones the assistant takes over from the host app.
 *
 * **Why the host says them.** The assistant is meant to feel like one more screen of the app it is
 * built into: its buttons as tall as the app's buttons, its column as wide as one of the app's
 * pages. Those measures belong to the app's design, so they are handed in here instead of being
 * repeated inside the library, where nothing would keep the two in step.
 *
 * Every value has a default that works on its own, so a host that has decided nothing still gets a
 * finished assistant. The colours default to `null`, which means "derived from the host's
 * `MaterialTheme`".
 *
 * ```kotlin
 * override val style = AssistantStyle(buttonHeight = 56.dp, columnWidth = 600.dp)
 * ```
 *
 * @property buttonHeight The least height of a button - a floor, so it still grows with an
 * enlarged system font.
 * @property columnWidth One column of a page of the host app, and the widest an answer gets. On a
 * tablet or an open foldable the conversation stands in the middle at this width.
 * @property columnGap The gap between two columns, where the window is wide enough for two.
 * @property brandLight The lighter step of the brand colour: the highlight of gradients and of the
 * running border. `null` lightens `colorScheme.primary`.
 * @property brandPale The pale step of the brand colour: soft areas behind a symbol. `null`
 * lightens `colorScheme.primary` further.
 * @property controlBorderLight The frame of something to tap on the light theme - an outlined
 * button, a chip not chosen. It has to reach 3:1 against the page (WCAG 1.4.11). `null` takes a
 * neutral grey that does.
 * @property controlBorderDark The same on the dark theme.
 */
data class AssistantStyle(
    val buttonHeight: Dp = 54.dp,
    val columnWidth: Dp = 560.dp,
    val columnGap: Dp = 24.dp,
    val brandLight: Color? = null,
    val brandPale: Color? = null,
    val controlBorderLight: Color? = null,
    val controlBorderDark: Color? = null
) {
    companion object {
        /** What the assistant looks like when the host says nothing. */
        val Default = AssistantStyle()
    }
}

/** The style of the registered host, or the default for previews, tests and hosts without one. */
internal val assistantStyle: AssistantStyle
    get() = if (Assistant.isInstalled) Assistant.host().style else AssistantStyle.Default

/** The lighter step of the brand - see [AssistantStyle.brandLight]. */
internal val assistantBrandLightColor: Color
    @Composable
    get() = assistantStyle.brandLight
        ?: lerp(MaterialTheme.colorScheme.primary, Color.White, BRAND_LIGHT_FRACTION)

/** The pale step of the brand - see [AssistantStyle.brandPale]. */
internal val assistantBrandPaleColor: Color
    @Composable
    get() = assistantStyle.brandPale
        ?: lerp(MaterialTheme.colorScheme.primary, Color.White, BRAND_PALE_FRACTION)

/**
 * The frame of something to tap: an outlined button, a chip not chosen, a card one opens.
 *
 * Not the hairline `outline`, which sits near 1.2:1 and is right for a line between rows and wrong
 * for a control. The defaults reach 3:1 on the page in both themes.
 */
val assistantControlBorderColor: Color
    @Composable
    get() = if (isSystemInDarkTheme()) {
        assistantStyle.controlBorderDark ?: Color(0xFF6A6E73)
    } else {
        assistantStyle.controlBorderLight ?: Color(0xFF80868B)
    }

private const val BRAND_LIGHT_FRACTION = 0.18f
private const val BRAND_PALE_FRACTION = 0.5f