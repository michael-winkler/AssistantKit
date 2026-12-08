package com.nmd.assistantkit.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.WbSunny
import com.nmd.assistantkit.core.AssistantIcon

/**
 * Neutral icons for the module's previews.
 *
 * The module knows no subject of any app (see [AssistantIcon]), so its previews do not borrow one
 * either: a clock, a sun, a folder - shapes that read as "a function" without being one of them.
 */
internal object AssistantPreviewIcons {
    val CLOCK = AssistantIcon("preview_clock", Icons.Outlined.Schedule)
    val SUN = AssistantIcon("preview_sun", Icons.Outlined.WbSunny)
    val FOLDER = AssistantIcon("preview_folder", Icons.Outlined.Folder)
    val EVENT = AssistantIcon("preview_event", Icons.Outlined.Event)
    val STAR = AssistantIcon("preview_star", Icons.Outlined.Star)
}