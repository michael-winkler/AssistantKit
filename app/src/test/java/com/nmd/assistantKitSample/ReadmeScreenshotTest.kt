package com.nmd.assistantKitSample

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Looper
import android.speech.RecognitionService
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellular4Bar
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.nmd.assistantkit.ui.AssistantScreen
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.models.AssistantExamples
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Renders the pictures of the README from the sample app - on the JVM, not on a phone.
 *
 * Robolectric draws the real `AssistantScreen` with the demo host and its in-memory notes; the
 * conversation is typed and tapped like a person would. The window is a Pixel 10a (1080 x 2424 px,
 * 420 dpi) with the phone's bar insets, and the status bar is a **demo bar** painted here - 12:00,
 * full signal, full battery, no notifications. Nothing of a real device or a real account can
 * appear.
 *
 * Runs only with `-Pscreenshots` (record into `images/`) or `-Pscreenshots=verify` (compare):
 * ```
 * ./gradlew :app:testDebugUnitTest --tests "*ReadmeScreenshotTest" -Pscreenshots
 * ```
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w411dp-h923dp-420dpi")
open class ReadmeScreenshotTest(private val scene: Scene) {

    /** What the file names end in: nothing for German, the original pictures; "_en" for English. */
    protected open val suffix: String = ""

    /** What the dentist is called in the language of the pictures. */
    protected open val subject: String = "Zahnarzt"

    /** One picture of the README, and how the conversation gets there. */
    enum class Scene(val file: String, val dark: Boolean = false) {
        WELCOME("screenshot_welcome"),
        FLOW("screenshot_flow"),
        SUMMARY("screenshot_summary"),
        RESULT("screenshot_result"),
        DARK("screenshot_dark", dark = true)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun scenes(): List<Array<Any>> = Scene.entries.map { arrayOf(it) }

        /** The Pixel 10a's bars in pixels. */
        private const val STATUS_BAR_PX = 152
        private const val NAVIGATION_BAR_PX = 63

        /** The same two example sentences on every run. */
        private const val EXAMPLE_SEED = 1
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val dir: String? = System.getProperty("screenshots.dir")

    @Before
    fun prepare() {
        assumeTrue("README pictures are rendered only with -Pscreenshots", dir != null)
        AssistantExamples.fixedSeed = EXAMPLE_SEED
        SampleStore.reminders.clear()
        forgetEarlierConversations()
        offerSpeechRecognition()
    }

    @After
    fun tearDown() {
        AssistantExamples.fixedSeed = null
    }

    @Test
    fun rendersThePicture() {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            val activity = compose.activity
            val page = ComposeView(activity).apply { setContent { DemoPhone(dark = scene.dark) } }
            activity.setContentView(DeviceBars(activity).apply { addView(page) })
        }
        settle()

        if (scene >= Scene.FLOW && scene != Scene.DARK) {
            // The example sentence of the welcome pane, tapped as a person would.
            compose.onNodeWithText(compose.activity.getString(R.string.reminder_create_example)).performClick()
            settle()
        }
        if (scene >= Scene.SUMMARY && scene != Scene.DARK) send(subject)
        if (scene == Scene.RESULT) {
            compose.onNodeWithText(compose.activity.getString(com.nmd.assistantkit.R.string.assistant_action_create)).performClick()
            settle()
        }

        // The keyboard is gone on a picture, and with it the focus of the field.
        compose.runOnUiThread { focusManager?.clearFocus(force = true) }
        settle()

        captureScreenRoboImage(
            File(dir, "${scene.file}$suffix.png").path,
            RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.002f))
        )
    }

    /** Types a sentence into the input bar and taps send. */
    private fun send(text: String) {
        compose.onNode(hasSetTextAction()).performTextInput(text)
        settle()
        compose.onNodeWithContentDescription(compose.activity.getString(com.nmd.assistantkit.R.string.assistant_action_send)).performClick()
        settle()
    }

    /**
     * Lets the index build (on a real IO thread), the answers arrive and the animations finish.
     * The clock is moved by hand: the greeting's orbit runs forever and would never let an
     * automatic clock come to rest.
     */
    private fun settle() {
        repeat(24) {
            compose.mainClock.advanceTimeBy(250)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            Thread.sleep(25)
            compose.waitForIdle()
        }
    }

    /** Every picture starts on a fresh install: no stored conversation, no "continue". */
    private fun forgetEarlierConversations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(context.filesDir, context.noBackupFilesDir, context.cacheDir, File(context.applicationInfo.dataDir, "shared_prefs"))
            .forEach { dir -> dir.listFiles()?.forEach { it.deleteRecursively() } }
        // The conversation the previous scene left lives on in memory for a moment, so that the
        // assistant picks it up when it is opened again. Every scene starts without one.
        val left = Class.forName("com.nmd.assistantkit.ui.AssistantLeftConversation")
        val instance = left.getField("INSTANCE").get(null)
        left.declaredMethods.first { it.name.startsWith("take") && it.parameterCount == 0 }
            .apply { isAccessible = true }
            .invoke(instance)
        // Robolectric keeps preferences in memory across the scenes of one run.
        listOf("assistant_history", "assistant_usage").forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    /** The page's focus manager, to close the field before a picture is taken. */
    private var focusManager: FocusManager? = null

    /** A JVM has no speech recogniser; one is registered so the microphone shows as on a phone. */
    private fun offerSpeechRecognition() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val recogniser = ResolveInfo().apply {
            serviceInfo = ServiceInfo().apply {
                packageName = "demo.speech"
                name = "demo.speech.Recogniser"
            }
        }
        shadowOf(context.packageManager)
            .addResolveInfoForIntent(Intent(RecognitionService.SERVICE_INTERFACE), recogniser)
    }

    /** The assistant as the sample shows it, under a demo status bar and over a gesture handle. */
    @Composable
    private fun DemoPhone(dark: Boolean) {
        val base = LocalConfiguration.current
        val configuration = Configuration(base).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        CompositionLocalProvider(LocalConfiguration provides configuration) {
            AssistantTheme {
                focusManager = LocalFocusManager.current
                Box(Modifier.fillMaxSize()) {
                    AssistantScreen()
                    val density = LocalDensity.current
                    DemoStatusBar(
                        height = with(density) { STATUS_BAR_PX.toDp() },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                    GestureHandle(
                        height = with(density) { NAVIGATION_BAR_PX.toDp() },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    /** Android's demo mode, painted: 12:00, full signal and Wi-Fi, a full battery, nothing else. */
    @Composable
    private fun DemoStatusBar(height: Dp, modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.onBackground
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "12:00", color = color, fontSize = 15.sp, style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Filled.SignalCellular4Bar, null, Modifier.size(17.dp), tint = color)
                Icon(Icons.Filled.Wifi, null, Modifier.size(17.dp), tint = color)
                Icon(Icons.Filled.BatteryFull, null, Modifier.size(17.dp), tint = color)
            }
        }
    }

    /** The gesture handle of the navigation bar. */
    @Composable
    private fun GestureHandle(height: Dp, modifier: Modifier = Modifier) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .width(108.dp)
                    .height(4.dp)
                    .background(MaterialTheme.colorScheme.onBackground, RoundedCornerShape(2.dp))
            )
        }
    }

    /**
     * Hands the page the insets of the phone's status and navigation bar instead of the empty ones
     * Robolectric has, so the page keeps clear of them as it does on a device.
     */
    private class DeviceBars(context: Context) : FrameLayout(context) {
        private val phone: WindowInsets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, STATUS_BAR_PX, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NAVIGATION_BAR_PX))
            .setInsets(WindowInsetsCompat.Type.systemGestures(), Insets.of(0, STATUS_BAR_PX, 0, NAVIGATION_BAR_PX))
            .build()
            .toWindowInsets()!!

        override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets =
            super.dispatchApplyWindowInsets(phone)

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            requestApplyInsets()
        }
    }
}