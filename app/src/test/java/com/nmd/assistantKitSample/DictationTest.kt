package com.nmd.assistantKitSample

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.nmd.assistantkit.ui.AssistantScreen
import com.nmd.assistantkit.ui.AssistantTheme
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.time.Duration
import com.nmd.assistantkit.R as KitR

/**
 * A dictation from the tap on the microphone to the sentence in the field - the real screen with a
 * recogniser that says what the test tells it to.
 *
 * What a phone's own recogniser does with silence and noise only a phone shows; that a pause ends
 * nothing and no word gets lost between two utterances is shown here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w411dp-h923dp-420dpi")
class DictationTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val recogniser: ShadowSpeechRecognizer
        get() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    @Before
    fun openTheAssistant() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
        shadowOf(context.packageManager).addResolveInfoForIntent(
            Intent(RecognitionService.SERVICE_INTERFACE),
            ResolveInfo().apply {
                serviceInfo = ServiceInfo().apply {
                    packageName = "demo.speech"
                    name = "demo.speech.Recogniser"
                }
            }
        )
        listOf("assistant_history", "assistant_usage").forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        compose.mainClock.autoAdvance = false
        compose.setContent { AssistantTheme { AssistantScreen() } }
        settle()
    }

    @Test
    fun `a pause ends nothing and the tick puts everything into the field`() {
        tap(KitR.string.assistant_action_speak)
        hears("Erinnere mich")
        compose.onNodeWithText("Erinnere mich").assertIsDisplayed()

        ends("Erinnere mich morgen um acht")
        hears("an den")
        compose.onNodeWithText("Erinnere mich morgen um acht an den").assertIsDisplayed()

        tap(KitR.string.assistant_voice_take, rounds = 2)
        ends("an den Zahnarzt")
        field().assertTextEquals("Erinnere mich morgen um acht an den Zahnarzt")
    }

    /** A recogniser that owes its last words does not hold the person up, and may not add them later. */
    @Test
    fun `words that come after the end are not written twice`() {
        tap(KitR.string.assistant_action_speak)
        hears("Milch kaufen")
        tap(KitR.string.assistant_voice_take, rounds = 30)
        field().assertTextEquals("Milch kaufen")

        ends("Milch kaufen")
        field().assertTextEquals("Milch kaufen")
    }

    @Test
    fun `the microphone stays closed once it was closed`() {
        tap(KitR.string.assistant_action_speak)
        hears("Milch kaufen")
        val opened = recogniser.lastRecognizerIntent
        tap(KitR.string.action_cancel)

        // The way some recognisers take being cancelled.
        recogniser.triggerOnError(SpeechRecognizer.ERROR_CLIENT)
        settle()
        assertSame(opened, recogniser.lastRecognizerIntent)
    }

    @Test
    fun `the cross keeps what was typed and drops what was said`() {
        field().performTextInput("Notiz:")
        settle()
        tap(KitR.string.assistant_action_speak)
        hears("Milch kaufen")
        compose.onNodeWithText("Notiz: Milch kaufen").assertIsDisplayed()

        tap(KitR.string.action_cancel)
        field().assertTextEquals("Notiz:")
    }

    /** Day, time and subject are all in the sentence, so nothing is left to ask. */
    @Test
    fun `the arrow sends and a complete sentence goes straight to the summary`() {
        tap(KitR.string.assistant_action_speak)
        hears("Erinnere mich morgen um acht an den Zahnarzt")
        tap(KitR.string.assistant_action_send, rounds = 2)
        ends("Erinnere mich morgen um acht an den Zahnarzt")

        awaits("Zahnarzt")
        compose.onNodeWithText("Zahnarzt").assertIsDisplayed()
        compose.onNodeWithText("08:00").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(KitR.string.assistant_action_create)).assertIsDisplayed()
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun tap(label: Int, rounds: Int = ROUNDS) {
        compose.onNodeWithContentDescription(compose.activity.getString(label)).performClick()
        settle(rounds)
    }

    private fun hears(words: String) {
        recogniser.triggerOnPartialResults(heard(words))
        settle()
    }

    private fun ends(words: String) {
        recogniser.triggerOnResults(heard(words))
        settle()
    }

    /** The first sentence is read in the background, after the models have learnt: as long as that takes. */
    private fun awaits(text: String) {
        var rounds = 0
        while (compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() && rounds++ < MOST_ROUNDS) settle(1)
        settle()
    }

    private fun heard(words: String) =
        Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(words)) }

    /** Lets the index build, the microphone open again and the animations finish - by hand, the wave never rests. */
    private fun settle(rounds: Int = ROUNDS) = repeat(rounds) {
        compose.mainClock.advanceTimeBy(100)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        Thread.sleep(20)
        compose.waitForIdle()
    }

    private companion object {
        const val ROUNDS = 12

        /** Half a minute and more - reached only when the answer never comes. */
        const val MOST_ROUNDS = 1_500
    }
}
