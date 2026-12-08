package com.nmd.assistantkit.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.semantics

/**
 * Keeps a text field of the assistant away from autofill.
 *
 * **What it does.** A `BasicTextField` reports `ContentDataType.Text` and tells the platform's
 * `AutofillManager` when it gets the focus - which opens the suggestions of the Google account on the
 * device - on a shared phone somebody else's. `ContentDataType.None` makes the field not autofillable. It stands **in
 * front of** the field's own modifiers: the outer value of one node wins.
 * `AssistantNoAutofillSourceTest` holds every text field of the module to it.
 */
internal fun Modifier.noAutofill(): Modifier = semantics { contentDataType = ContentDataType.None }