package com.nmd.assistantkit.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.lifecycle.ViewModelStore
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantAbility
import com.nmd.assistantkit.core.AssistantCatalogSource
import com.nmd.assistantkit.core.AssistantHistoryStore
import com.nmd.assistantkit.core.AssistantHost
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantLessonStore
import com.nmd.assistantkit.core.AssistantSkill
import com.nmd.assistantkit.core.AssistantUsageStore
import com.nmd.assistantkit.corpus.CorpusCatalog
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowStart
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantUiState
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

/**
 * The main thread draws; it neither reads a sentence nor touches the disk.
 *
 * Everything that is watched here writes down the thread it is asked on: the words every reading
 * looks at, the operation that parses an answer, and the files the assistant keeps.
 */
class AssistantMainThreadTest {

    private val executor = Executors.newSingleThreadExecutor { Thread(it, MAIN) }
    private val main = executor.asCoroutineDispatcher()

    private val storedOn: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val opened = mutableListOf<AssistantViewModel>()
    private val files = ConcurrentHashMap<String, Preferences>()
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            storedOn += thread()
            return files.getOrPut(name) { Preferences(storedOn) }
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
        readOn.clear()
        Assistant.install(Host())
        AssistantLeftConversation.take()
    }

    @After
    fun tearDown() {
        // One still open would take up what the next test leaves behind.
        runBlocking { opened.forEach { it.onMain { close() } } }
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
        viewModel.await { state -> state.history.any { it.id != kept.id } }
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
        files["assistant_lessons"] = Preferences(storedOn).apply { values["lessons"] = "[]" }
        val viewModel = open()
        viewModel.say("Wie viele Notizen habe ich")
        viewModel.onMain { onRestartClick() }
        val kept = viewModel.await { it.history.isNotEmpty() }.history.single()

        viewModel.onMain { onHistoryDelete(kept.id) }
        viewModel.await { it.history.isEmpty() }
        withTimeout(TIMEOUT) { while (files["assistant_lessons"]!!.values.isNotEmpty()) delay(5) }
        assertFalse(MAIN in storedOn)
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

    private suspend fun open() = AssistantViewModel().apply {
        opened += this
        onMain {
            start(
                index = INDEX,
                canSpeak = false,
                history = AssistantHistoryStore(context, buildStamp = 1),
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
            override val skills = INDEX.skills.map { entry ->
                entry.skill.let { if (it.ability == AssistantAbility.OPEN) it else it.copy(job = it.id) }
            }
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
        val INDEX = CorpusCatalog.index("de").let {
            it.copy(stopWords = Watched(it.stopWords), greetingWords = Watched(it.greetingWords))
        }

        fun thread(): String = Thread.currentThread().name.substringBefore(" @")
    }
}
