package com.nmd.assistantKitSample

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import com.nmd.assistantkit.ui.AssistantScreen
import com.nmd.assistantkit.ui.AssistantTheme
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import com.nmd.assistantkit.R as KitR

/**
 * What stays on the glass when a conversation is left.
 *
 * The old messages once stood behind the greeting, opaque and for good, while the semantics tree
 * held none of them: the list had let go of them, but nothing asked for the picture to be drawn
 * again. So this looks at the picture the screen has kept and at one drawn afresh in the same
 * moment - they have to show the same.
 *
 * It keeps the frames itself, in the order of a phone: compose, draw, and only then what the effects
 * have started. The clock of the Compose test rule runs those effects before anything is drawn, and
 * there the fault cannot be seen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w411dp-h923dp-420dpi")
class LeavingConversationTest {

    private lateinit var controller: ActivityController<ComponentActivity>
    private lateinit var recomposer: Recomposer
    private val activity: ComponentActivity get() = controller.get()
    private val effects = Effects()
    private val clock = BroadcastFrameClock()
    private var now = 0L

    @Before
    fun openTheAssistant() {
        System.setProperty(COPY_MODE, "hardware")
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("assistant_usage", Context.MODE_PRIVATE).edit().clear().commit()
        recomposer = Recomposer(effects + clock)
        CoroutineScope(effects + clock).launch { recomposer.runRecomposeAndApplyChanges() }
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.window.decorView.compositionContext = recomposer
        activity.setContent { AssistantTheme { AssistantScreen() } }
        settle()
        talk(HELP to "Sag mir einfach", NOTES to "Du hast", "Zeig mir meine Notizen" to "Paket", "Danke" to "ern")
    }

    @After
    fun close() {
        recomposer.cancel()
        controller.close()
        System.clearProperty(COPY_MODE)
    }

    @Test
    fun `nothing of a conversation stays behind the greeting`() {
        assertClean("back from a new one") { back() }

        tap(HELP)
        assertClean("back from an old one") { back() }

        tap(HELP)
        assertClean("the arrow") { click(text(KitR.string.assistant_action_back)) }

        tap(HELP)
        assertClean("a new conversation") { click(text(KitR.string.assistant_action_new_chat)) }
    }

    @Test
    fun `nothing of a conversation stays behind another`() {
        tap(text(KitR.string.assistant_action_new_chat))
        talk(REMINDERS to "Du hast", NOTES to "Du hast 3")
        tap(text(KitR.string.assistant_action_more))
        tap(text(KitR.string.assistant_action_history))
        assertClean("another conversation") { click(HELP) }
        assertClean("back from it") { back() }
    }

    private fun assertClean(way: String, leave: () -> Unit) {
        // What was never on the glass cannot stay there.
        picture()
        leave()
        repeat(FRAMES) {
            frame()
            picture()
        }
        val kept = picture()
        val fresh = activity.window.decorView.let { view ->
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        val other = (0 until kept.height).sumOf { y ->
            (0 until kept.width).count { x -> isOther(kept.getPixel(x, y), fresh.getPixel(x, y)) }
        }
        assertTrue("$way: $other pixels of the conversation are still there", other <= MOST_OTHER)
    }

    private fun isOther(one: Int, two: Int) =
        (0..16 step 8).any { abs((one shr it and 0xFF) - (two shr it and 0xFF)) > CLEARLY_OTHER }

    /** The window as the screen holds it: only what asked for it is drawn again. */
    private fun picture(): Bitmap {
        val view = activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(activity.window, picture, {}, Handler(Looper.getMainLooper()))
        return picture
    }

    private fun talk(vararg lines: Pair<String, String>) = lines.forEach { (line, answer) ->
        val _ = nodes().first { SemanticsActions.SetText in it.config }
            .config[SemanticsActions.SetText].action?.invoke(AnnotatedString(line))
        settle(5)
        click(text(KitR.string.assistant_action_send))
        var rounds = 0
        while (nodes().none { node -> node.words().any { answer in it } } && rounds++ < MOST_ROUNDS) {
            Thread.sleep(5)
            frame()
        }
        settle()
    }

    private fun back() = activity.onBackPressedDispatcher.onBackPressed()

    private fun tap(words: String) {
        click(words)
        settle()
    }

    private fun click(words: String) {
        val _ = nodes().first { node -> SemanticsActions.OnClick in node.config && node.words().any { words in it } }
            .config[SemanticsActions.OnClick].action?.invoke()
    }

    /** The topmost window first: a menu, then the sheet, then the screen under them. */
    private fun nodes(): List<SemanticsNode> = WindowInspector.getGlobalWindowViews().reversed()
        .flatMap { it.roots() }
        .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }

    private fun View.roots(): List<RootForTest> = listOfNotNull(this as? RootForTest) +
        (this as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { group.getChildAt(it).roots() } }.orEmpty()

    private fun SemanticsNode.words() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun text(@StringRes id: Int) = activity.getString(id)

    private fun settle(frames: Int = FRAMES) = repeat(frames) { frame() }

    private fun frame() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MILLIS))
        Snapshot.sendApplyNotifications()
        effects.run()
        now += FRAME_MILLIS * 1_000_000
        clock.sendFrame(now)
    }

    /** Holds what the effects start until the next frame, as the main thread does behind the drawing. */
    private class Effects : CoroutineDispatcher() {
        private val waiting = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            synchronized(waiting) { waiting.addLast(block) }
        }

        fun run() {
            while (true) {
                val next = synchronized(waiting) { waiting.removeFirstOrNull() } ?: return
                next.run()
            }
        }
    }

    private companion object {
        const val COPY_MODE = "robolectric.pixelCopyRenderMode"
        const val HELP = "Wie kannst du mir helfen?"
        const val NOTES = "Wie viele Notizen habe ich?"
        const val REMINDERS = "Wie viele Erinnerungen habe ich?"
        const val FRAME_MILLIS = 16L
        const val FRAMES = 50

        /** Edges come out a little different when they are drawn by another way. */
        const val CLEARLY_OTHER = 64
        const val MOST_OTHER = 500
        const val MOST_ROUNDS = 2_000
    }
}
