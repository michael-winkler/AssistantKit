package com.nmd.assistantkit.ui

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.room.Room
import androidx.lifecycle.ViewModelStore
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantAbility
import com.nmd.assistantkit.core.AssistantCatalogSource
import com.nmd.assistantkit.core.AssistantConversation
import com.nmd.assistantkit.core.AssistantDatabase
import com.nmd.assistantkit.core.AssistantHistoryStore
import com.nmd.assistantkit.core.AssistantHost
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantLesson
import com.nmd.assistantkit.core.AssistantLessonStore
import com.nmd.assistantkit.core.AssistantSkill
import com.nmd.assistantkit.core.AssistantStorage
import com.nmd.assistantkit.core.AssistantUsageStore
import com.nmd.assistantkit.corpus.CorpusCatalog
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowStart
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantUiState
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The main thread draws; it neither reads a sentence nor touches the disk.
 *
 * Everything that is watched here writes down the thread it is asked on: the words every reading
 * looks at, the operation that parses an answer, and the files the assistant keeps.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AssistantMainThreadTest {

    private val executor = Executors.newSingleThreadExecutor { Thread(it, MAIN) }
    private val main = executor.asCoroutineDispatcher()

    private val storedOn: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val opened = mutableListOf<AssistantViewModel>()
    private val files = ConcurrentHashMap<String, Preferences>()
    private val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            storedOn += thread()
            return files.getOrPut(name) { Preferences(storedOn) }
        }
        override fun deleteSharedPreferences(name: String): Boolean {
            storedOn += thread()
            return files.remove(name) != null
        }
    }

    /** The database of [context], writing down who asks it. */
    private val database = Room.inMemoryDatabaseBuilder(context, AssistantDatabase::class.java)
        .setQueryCallback(Dispatchers.Unconfined) { _, _ -> storedOn += thread() }.build()

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
        readOn.clear()
        askedOn.clear()
        opened(context to database)
        Assistant.install(Host())
        AssistantLeftConversation.take()
    }

    @After
    fun tearDown() {
        // One still open would take up what the next test leaves behind.
        runBlocking {
            opened.forEach { it.onMain { close() } }
            AssistantStorage.start { database.close() }.await()
        }
        opened(null)
        // The other tests run without a host.
        Assistant::class.java.getDeclaredField("host").apply { isAccessible = true }.set(Assistant, null)
        AssistantLeftConversation.take()
        Dispatchers.resetMain()
        executor.shutdown()
    }

    @Test
    fun aConversationIsReadAndKeptBesideTheMainThread() = runBlocking {
        val viewModel = open()
        viewModel.say("Hallo")
        viewModel.say("Wie viele Notizen habe ich")
        // An operation: what the sentence says already, an answer, a correction, the confirmation.
        viewModel.say("Erinnere mich an die Wäsche")
        viewModel.say("morgen")
        viewModel.say("nein, übermorgen")
        viewModel.say("ja")
        viewModel.say("Xylophonkonzert Quarzuhr")
        viewModel.onMain { onRestartClick() }
        val kept = viewModel.await { it.history.isNotEmpty() }.history.single()

        viewModel.onMain { onHistoryOpen(kept.id) }
        viewModel.say("Zeig mir den Kalender")
        viewModel.onMain { onRestartClick() }
        viewModel.onMain { onHistorySearch("kalender") }
        assertEquals(kept.id, viewModel.await { it.historyFound?.size == 1 }.historyFound?.single()?.id)
        viewModel.onMain { onHistoryClear() }
        viewModel.await { it.history.isEmpty() }

        assertFalse("nothing was read", readOn.isEmpty())
        assertFalse("read on the main thread", MAIN in readOn)
        assertFalse("nothing was kept", storedOn.isEmpty())
        assertFalse("the disk was asked on the main thread", MAIN in storedOn)
    }

    /** The screen goes, and with it everything that hangs on it - the conversation stays. */
    @Test
    fun aConversationIsKeptThoughItsScreenIsGone() = runBlocking {
        val first = open()
        first.say("Wie viele Notizen habe ich")
        val said = first.state.value.messages.map { it.text }
        first.onMain { close() }

        // The next screen takes it up again, and what is on screen is not in the history as well.
        val second = open()
        assertEquals(said, second.await { it.messages.isNotEmpty() }.messages.map { it.text })
        second.onMain { onRestartClick() }
        assertEquals(1, second.await { it.history.isNotEmpty() }.history.size)

        second.onMain { close() }
        assertEquals(1, open().await { it.history.isNotEmpty() }.history.size)
        assertFalse(MAIN in storedOn)
    }

    @Test
    fun deletingTheLastConversationForgetsWhatWasLearnt() = runBlocking {
        val lessons = AssistantLessonStore(context)
        AssistantStorage.start {
            lessons.keep(AssistantLesson("Neu eintragen", CorpusCatalog.SHOPPING, true, listOf("neu", "eintragen")))
        }.await()
        val viewModel = open()
        viewModel.say("Wie viele Notizen habe ich")
        viewModel.onMain { onRestartClick() }
        val kept = viewModel.await { it.history.isNotEmpty() }.history.single()

        viewModel.onMain { onHistoryDelete(kept.id) }
        viewModel.await { it.history.isEmpty() }
        assertTrue(AssistantStorage.start { lessons.read().toList() }.await().isEmpty())
        assertFalse(MAIN in storedOn)
        // Lessons and the icons of the history are shown by what the host brings, and it is asked on one thread.
        assertEquals(setOf(MAIN), askedOn.toSet())
    }

    /** Nothing has to be put away first: what the system closes says no goodbye. */
    @Test
    fun aConversationIsKeptWhileItGoesOn() = runBlocking {
        open().say("Wie viele Notizen habe ich")
        val store = AssistantHistoryStore(context)
        withTimeout(TIMEOUT) { while (AssistantStorage.start { store.count() }.await() == 0) delay(20) }
        assertFalse(MAIN in storedOn)
    }

    /** Opened again, it is the same conversation: what is said is added, and "it" is still known. */
    @Test
    fun aConversationOfTheHistoryIsCarriedOn() = runBlocking {
        val viewModel = open()
        viewModel.say("Setz Milch auf die Einkaufsliste")
        viewModel.say("ja")
        viewModel.onMain { onRestartClick() }
        val first = viewModel.await { it.history.size == 1 }.history.single()
        viewModel.say("Zeig mir den Kalender")
        viewModel.onMain { onRestartClick() }
        viewModel.await { it.historyCount == 2 }

        // Only looked at, it stays where it was.
        viewModel.onMain { onHistoryOpen(first.id) }
        assertEquals(1, viewModel.await { it.historyCount == 1 }.history.size)
        viewModel.onMain { onRestartClick() }
        assertEquals(first.id, viewModel.await { it.historyCount == 2 }.history.last().id)

        viewModel.onMain { onHistoryOpen(first.id) }
        viewModel.say("und Butter")
        val said = viewModel.state.value.messages
        assertTrue("$said", said.last().chips.any { it.action is AssistantChipAction.RunSkill })
        viewModel.onMain { onRestartClick() }
        val now = viewModel.await { it.historyCount == 2 }.history.first()
        assertEquals("one conversation, and the newest", first.id, now.id)
        assertEquals("Setz Milch auf die Einkaufsliste", now.question)
        assertEquals(said.map { it.role }, now.lines.map { it.role })
    }

    /** Asked every day at this time, it is offered - until it was asked today, and no longer than the history is kept. */
    @Test
    fun whatIsUsuallyAskedAtThisTimeIsOffered() = runBlocking {
        val asked = "Wie viele Notizen habe ich"
        val now = Assistant.clock().instant()
        AssistantStorage.start {
            val store = AssistantHistoryStore(context)
            // The whole week, so that it does not matter what day it is today.
            (1L..7L).forEach { days ->
                val text = UiText.DynamicString(asked)
                store.keep(AssistantConversation(now.minus(Duration.ofDays(days)).toEpochMilli(), text, listOf(AssistantMessage(0, AssistantRole.USER, text))))
            }
        }.await()
        val viewModel = open()
        val usual = viewModel.await { it.usual.isNotEmpty() }.usual.single()
        assertEquals(asked, usual.question)

        viewModel.onMain { onUsualClick(usual) }
        val state = viewModel.await { !it.isThinking && it.messages.lastOrNull()?.role == AssistantRole.BOT }
        assertEquals("as if it had been typed", UiText.DynamicString(asked), state.messages.first().text)
        viewModel.onMain { onRestartClick() }
        viewModel.await { it.usual.isEmpty() }

        assertFalse(MAIN in storedOn)
        assertFalse("read on the main thread", MAIN in readOn)
    }

    /** Turned, or back from another screen, it has a new index - and the next sentence does not wait for that one. */
    @Test
    fun everyIndexIsLearntAheadOfTime() = runBlocking {
        val viewModel = open()
        val another = INDEX.copy()
        val learnt = AssistantIndex::class.java.getDeclaredField("subjects\$delegate").apply { isAccessible = true }.get(another) as Lazy<*>
        viewModel.onMain { start(another, canSpeak = false, history = AssistantHistoryStore(context)) }
        withTimeout(TIMEOUT) { while (!learnt.isInitialized()) delay(20) }
    }

    /** Said twice before the first was read, it is said once. */
    @Test
    fun aSecondTapInBetweenDoesNothing() = runBlocking {
        val viewModel = open()
        viewModel.onMain {
            onInputChange("Wie viele Notizen habe ich")
            onSend()
            onInputChange("Zeig mir den Kalender")
            onSend()
        }
        val state = viewModel.await { !it.isThinking && it.messages.any { said -> said.role == AssistantRole.BOT } }
        assertEquals(1, state.messages.count { it.role == AssistantRole.USER })
        assertEquals("the second sentence is lost", "Zeig mir den Kalender", state.input)
    }

    // ------------------------------------------------------------------- helpers

    /** What the app opens itself otherwise. */
    private fun opened(database: Pair<Context, AssistantDatabase>?) =
        AssistantDatabase::class.java.getDeclaredField("opened").apply { isAccessible = true }.set(null, database)

    private suspend fun open() = AssistantViewModel().apply {
        opened += this
        onMain {
            start(
                index = INDEX,
                canSpeak = false,
                history = AssistantHistoryStore(context),
                usage = AssistantUsageStore(context),
                lessons = AssistantLessonStore(context)
            )
        }
    }

    private suspend fun AssistantViewModel.onMain(block: AssistantViewModel.() -> Unit) = withContext(main) { block() }

    private suspend fun AssistantViewModel.say(sentence: String) {
        val before = state.value.messages.size
        onMain {
            onInputChange(sentence)
            onSend()
        }
        await { !it.isThinking && it.messages.size > before + 1 && it.messages.last().role == AssistantRole.BOT }
        // Whatever still follows the answer - the next question, the summary.
        delay(50)
        await { !it.isThinking }
    }

    private suspend fun AssistantViewModel.await(until: (AssistantUiState) -> Boolean): AssistantUiState =
        withTimeout(TIMEOUT) { state.first(until) }

    /** As the system does it: the scope ends first, then the last words. */
    private fun AssistantViewModel.close() = ViewModelStore().let { store ->
        store.put("assistant", this)
        store.clear()
    }

    /** Words that remember who looked them up. */
    private class Watched(private val words: Set<String>) : AbstractSet<String>() {
        override val size get() = words.size
        override fun iterator() = words.iterator()
        override fun contains(element: String): Boolean {
            readOn += thread()
            return element in words
        }
    }

    /** A preferences file in memory that remembers who read and wrote it. */
    private class Preferences(private val threads: MutableSet<String>) : SharedPreferences {
        val values = ConcurrentHashMap<String, Any>()

        @Suppress("UNCHECKED_CAST")
        private fun <T> read(key: String?, other: T): T {
            threads += thread()
            return values[key] as T? ?: other
        }

        override fun getAll(): Map<String, *> = values
        override fun getString(key: String?, other: String?) = read(key, other)
        override fun getStringSet(key: String?, other: MutableSet<String>?) = read(key, other)
        override fun getInt(key: String?, other: Int) = read(key, other)
        override fun getLong(key: String?, other: Long) = read(key, other)
        override fun getFloat(key: String?, other: Float) = read(key, other)
        override fun getBoolean(key: String?, other: Boolean) = read(key, other)
        override fun contains(key: String?) = read(key, null as Any?) != null
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private fun put(key: String?, value: Any?) = apply {
                threads += thread()
                if (value == null) values.remove(key) else values[key!!] = value
            }

            override fun putString(key: String?, value: String?) = put(key, value)
            override fun putStringSet(key: String?, value: MutableSet<String>?) = put(key, value)
            override fun putInt(key: String?, value: Int) = put(key, value)
            override fun putLong(key: String?, value: Long) = put(key, value)
            override fun putFloat(key: String?, value: Float) = put(key, value)
            override fun putBoolean(key: String?, value: Boolean) = put(key, value)
            override fun remove(key: String?) = put(key, null)
            override fun clear() = apply { values.clear() }
            override fun commit() = true
            override fun apply() = Unit
        }
    }

    private class Host : AssistantHost {

        override val catalog = object : AssistantCatalogSource {
            private val all = INDEX.skills.map { entry ->
                entry.skill.let { if (it.ability == AssistantAbility.OPEN) it else it.copy(job = it.id) }
            }
            override val skills get() = all.also { askedOn += thread() }
            override val starters = emptyList<AssistantSkill>()
            override fun byId(id: String) = skills.firstOrNull { it.id == id }
            override fun byJob(job: String) = skills.firstOrNull { it.job == job }
            override fun byModule(module: Any) = skills.filter { it.module == module }
        }

        override fun buildIndex(resources: Resources) = AssistantIndex()
        override suspend fun runJob(job: String, query: String) = AssistantJobResult(true, UiText.DynamicString("3"))
        override fun flowFor(job: String): AssistantFlow = Day(job)

        /** An operation with a single question: which day. */
        private class Day(override val job: String) : AssistantFlow {
            private val step = AssistantStep("day", UiText.DynamicString("Wann?"), AssistantSlotKind.TEXT)

            override suspend fun prepare() = AssistantFlowStart.Ready(UiText.DynamicString("Gern."), step)

            override fun prefill(text: String): Map<String, String> {
                readOn += thread()
                return emptyMap()
            }

            override fun parse(step: AssistantStep, input: String): String {
                readOn += thread()
                return input
            }

            override fun next(values: Map<String, String>) = step.takeIf { it.slot !in values }
            override fun summary(values: Map<String, String>) = values.map { (slot, value) ->
                AssistantSummaryRow(UiText.DynamicString(slot), UiText.DynamicString(value), slot)
            }

            override suspend fun submit(values: Map<String, String>) = AssistantJobResult(true, UiText.DynamicString("ok"))
        }
    }

    private companion object {
        const val MAIN = "test-main"
        const val TIMEOUT = 60_000L

        /** Where sentences were read. Beside the index, which is learnt once for all of the tests. */
        val readOn: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Where the host was asked for its catalogue. */
        val askedOn: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val INDEX = CorpusCatalog.index("de").let {
            it.copy(stopWords = Watched(it.stopWords), greetingWords = Watched(it.greetingWords))
        }

        fun thread(): String = Thread.currentThread().name.substringBefore(" @")
    }
}
