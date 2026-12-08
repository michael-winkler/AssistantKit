package com.nmd.assistantKitSample

import androidx.annotation.StringRes

/**
 * The screens of the demo app. The assistant never looks inside a route: it hands the value back
 * through `onOpenRoute`, and the app navigates.
 */
enum class SampleRoute(@param:StringRes val titleRes: Int) {
    NOTES(R.string.screen_notes),
    REMINDERS(R.string.screen_reminders),
    SETTINGS(R.string.screen_settings)
}