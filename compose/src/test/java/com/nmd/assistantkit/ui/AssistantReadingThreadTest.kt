package com.nmd.assistantkit.ui

import android.content.res.Resources
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantAbility
import com.nmd.assistantkit.core.AssistantCatalogSource
import com.nmd.assistantkit.core.AssistantFixture
import com.nmd.assistantkit.core.AssistantHelpEntry
import com.nmd.assistantkit.core.AssistantHost
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantSkill
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantSuggestion
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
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
 * A sentence is read off the main thread.
 *
 * **Why.** The first one trains the models of the index. Read on the main thread, that froze the
 * screen - the thinking animation included. The host, on the other hand, is still asked on the main
 * thread, and a conversation put away in the meantime gets no late answer.
 */
class AssistantReadingThreadTest {

    private val executor = Executors.newSingleThreadExecutor { Thread(it, MAIN) }
    private val main = executor.asCoroutineDispatcher()
    private val host = Host()

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
        Assistant.install(host)
    }

    @After
    fun tearDown() {
        // The other tests run without a host.
        Assistant::class.java.getDeclaredField("host").apply { isAccessible = true }.set(Assistant, null)
        Dispatchers.resetMain()
        executor.shutdown()
    }

    @Test
    fun theSentenceIsReadOffTheMainThreadAndTheHostAskedOnIt() = runBlocking {
        val help = WatchedHelp()
        val viewModel = viewModel(help)

        ask(viewModel)
        withTimeout(TIMEOUT) {
            viewModel.state.first { state ->
                !state.isThinking && state.messages.any { it.role == AssistantRole.BOT }
            }
        }

        assertTrue("the help entries were never read", help.threads.isNotEmpty())
        assertFalse("read on the main thread", MAIN in help.threads)
        assertEquals(setOf(MAIN), host.threads.toSet())
    }

    @Test
    fun aConversationPutAwayMeanwhileGetsNoAnswer() = runBlocking {
        val help = WatchedHelp(gate = CountDownLatch(1))
        val viewModel = viewModel(help)

        ask(viewModel)
        assertTrue(help.reached.await(TIMEOUT, TimeUnit.MILLISECONDS))
        // Only possible at all because the main thread is free.
        withTimeout(TIMEOUT) { withContext(main) { viewModel.onRestartClick() } }
        help.gate?.countDown()

        val state = withTimeout(TIMEOUT) { viewModel.state.first { !it.isThinking } }
        assertTrue("answered into the new conversation: ${state.messages}", state.messages.isEmpty())
        assertTrue(state.isInputEnabled)
    }

    @Test
    fun aResultLookedUpForAConversationPutAwayIsNotToldToTheNext() = runBlocking {
        val viewModel = viewModel(emptyList())
        val lookup = host.catalog.skills.first { it.ability == AssistantAbility.RUN && !it.writes }

        withContext(main) { viewModel.onSuggestionClick(suggestion(lookup)) }
        withTimeout(TIMEOUT) { host.running.await() }
        withContext(main) {
            // A second tap while the first is still at work runs nothing twice.
            viewModel.onSuggestionClick(suggestion(lookup))
            viewModel.onRestartClick()
        }
        host.result.complete(AssistantJobResult(success = true, text = UiText.DynamicString("12")))

        val state = withTimeout(TIMEOUT) { viewModel.state.first { !it.isThinking } }
        assertTrue("told to the new conversation: ${state.messages}", state.messages.isEmpty())
        assertEquals(1, host.runs)
    }

    private fun suggestion(skill: AssistantSkill) = AssistantSuggestion(
        skillId = skill.id,
        title = UiText.DynamicString(skill.id),
        description = UiText.DynamicString(""),
        icon = skill.icon
    )

    private suspend fun ask(viewModel: AssistantViewModel) = withContext(main) {
        viewModel.onInputChange("Urlaub")
        viewModel.onSend()
    }

    /** `start` needs a history and that a Context, which a JVM test has none of. */
    private fun viewModel(help: List<AssistantHelpEntry>) = AssistantViewModel().also {
        AssistantViewModel::class.java.getDeclaredField("index").apply { isAccessible = true }
            .set(it, AssistantFixture.index.copy(help = help))
    }

    /** The help entries of the index, remembering who reads them - and waiting for [gate]. */
    private class WatchedHelp(val gate: CountDownLatch? = null) : AbstractList<AssistantHelpEntry>() {
        val threads: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val reached = CountDownLatch(1)

        override val size: Int
            get() {
                threads += Thread.currentThread().name.substringBefore(" @")
                reached.countDown()
                gate?.await(TIMEOUT, TimeUnit.MILLISECONDS)
                return 1
            }

        override fun get(index: Int) = AssistantHelpEntry(
            id = "printer", group = "Office", title = "Drucker", lines = listOf("Papier")
        )
    }

    private class Host : AssistantHost {
        val threads: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        override val catalog = object : AssistantCatalogSource {
            override val skills = AssistantFixture.index.skills.map { entry ->
                entry.skill.let { if (it.ability == AssistantAbility.RUN) it.copy(job = it.id) else it }
            }
            override val starters = emptyList<AssistantSkill>()
            override fun byId(id: String) = skills.firstOrNull { it.id == id }
            override fun byJob(job: String) = skills.firstOrNull { it.job == job }
            override fun byModule(module: Any) = skills.filter { it.module == module }
        }

        override fun isSkillAvailable(skill: AssistantSkill): Boolean {
            threads += Thread.currentThread().name.substringBefore(" @")
            return true
        }

        override fun buildIndex(resources: Resources) = AssistantIndex()
        val running = CompletableDeferred<Unit>()
        val result = CompletableDeferred<AssistantJobResult>()
        var runs = 0

        override suspend fun runJob(job: String, query: String): AssistantJobResult {
            runs++
            running.complete(Unit)
            return result.await()
        }

        override fun flowFor(job: String): AssistantFlow? = null
    }

    private companion object {
        const val MAIN = "test-main"
        const val TIMEOUT = 20_000L
    }
}
