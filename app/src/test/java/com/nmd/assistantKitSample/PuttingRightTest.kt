package com.nmd.assistantKitSample

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantHost
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.ui.AssistantScreen
import com.nmd.assistantkit.ui.AssistantTheme
import java.time.Duration
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.nmd.assistantkit.R as KitR

/**
 * What a person can do about a sentence besides saying it: finish it with one tap, change it, say that
 * it meant something else and call off what takes too long - on the real screen, tap by tap.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w411dp-h923dp-420dpi")
class PuttingRightTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun openTheAssistant() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences("assistant_usage", Context.MODE_PRIVATE).edit().clear().commit()
        Assistant.install(SampleAssistantHost)
        compose.mainClock.autoAdvance = false
        compose.setContent { AssistantTheme { AssistantScreen() } }
        settle()
    }

    @After
    fun tearDown() = Assistant.install(SampleAssistantHost)

    @Test
    fun `what is typed is finished by a tap`() {
        field().performTextInput("Notizen zä")
        awaits(string(R.string.note_count_title))
        // The one above the field, not the row of the overview behind it.
        tapText(string(R.string.note_count_title))
        awaits(COUNTED)
        field().assertTextEquals("")
    }

    @Test
    fun `a sentence is put back into the field to be changed`() {
        send(QUESTION)
        awaits(COUNTED)
        compose.onAllNodesWithText(QUESTION).onFirst().performClick()
        settle()
        tapText(string(KitR.string.assistant_action_edit))
        field().assertTextEquals(QUESTION).assertIsFocused()
    }

    @Test
    fun `what was not meant is asked for and learnt and can be forgotten`() {
        send(QUESTION)
        awaits(COUNTED)
        tapText(string(KitR.string.assistant_not_meant))
        awaits(string(KitR.string.assistant_not_meant_question))
        tapText(string(R.string.reminder_create_title))
        settle()

        openLearnt()
        compose.onNodeWithText(string(KitR.string.assistant_learnt_means, string(R.string.reminder_create_title))).assertIsDisplayed()

        compose.onNodeWithContentDescription(string(KitR.string.assistant_learnt_forget_one)).performClick()
        settle()
        tapText(string(KitR.string.assistant_action_delete))
        awaits(string(KitR.string.assistant_learnt_empty_title))
    }

    @Test
    fun `what takes long can be called off`() {
        Assistant.install(object : AssistantHost by SampleAssistantHost {
            override suspend fun runJob(job: String, query: String): AssistantJobResult = awaitCancellation()
        })
        send(QUESTION)
        val stop = string(KitR.string.assistant_action_stop)
        awaits { compose.onAllNodesWithContentDescription(stop).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(stop).performClick()
        awaits(string(KitR.string.assistant_stopped))
        // And everything is as before: the microphone or the arrow, and a field to write in.
        awaits { compose.onAllNodesWithContentDescription(stop).fetchSemanticsNodes().isEmpty() }
    }

    /** A keyboard on a tablet: its Enter sent every sentence, but no answer to a question. */
    @Test
    fun `enter answers a question as well`() {
        send(string(R.string.note_create_example))
        awaits(string(R.string.note_create_ask_text))
        field().performTextInput("Blumen gießen")
        settle(4)
        field().performKeyInput { pressKey(Key.Enter) }
        awaits(string(KitR.string.assistant_action_create))
        field().assertTextEquals("")
    }

    private fun openLearnt() {
        compose.onNodeWithContentDescription(string(KitR.string.assistant_action_more)).performClick()
        settle()
        tapText(string(KitR.string.assistant_learnt_title))
        settle()
    }

    private fun send(text: String) {
        field().performTextInput(text)
        settle(4)
        compose.onNodeWithContentDescription(string(KitR.string.assistant_action_send)).performClick()
        settle(4)
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun tapText(text: String) {
        compose.onAllNodesWithText(text).onLast().performClick()
        settle()
    }

    private fun string(id: Int, vararg values: Any) = compose.activity.getString(id, *values)

    private fun awaits(text: String) = awaits { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** The first sentence is read in the background, after the models have learnt: as long as that takes. */
    private fun awaits(isThere: () -> Boolean) {
        var rounds = 0
        while (!isThere() && rounds++ < MOST_ROUNDS) settle(1)
        check(isThere()) { "it never came" }
        settle()
    }

    /** Lets the answers arrive and the animations finish - by hand, the border never rests. */
    private fun settle(rounds: Int = ROUNDS) = repeat(rounds) {
        compose.mainClock.advanceTimeBy(100)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        Thread.sleep(20)
        compose.waitForIdle()
    }

    private companion object {
        const val QUESTION = "Wie viele Notizen habe ich?"
        const val COUNTED = "Du hast 3 Notizen."
        const val ROUNDS = 12

        /** Half a minute and more - reached only when the answer never comes. */
        const val MOST_ROUNDS = 1_500
    }
}
