package com.nmd.assistantkit.ui

import android.content.res.Resources
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantAbility
import com.nmd.assistantkit.core.AssistantCatalogSource
import com.nmd.assistantkit.core.AssistantContents
import com.nmd.assistantkit.core.AssistantDates
import com.nmd.assistantkit.core.AssistantHost
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantRepeats
import com.nmd.assistantkit.core.AssistantSkill
import com.nmd.assistantkit.core.AssistantTimes
import com.nmd.assistantkit.corpus.CorpusCatalog
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowStart
import com.nmd.assistantkit.flow.AssistantOption
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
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
 * What people say while an operation is running, played through the view model: an entry that asks
 * for a day, a time and what it is. It is Wednesday, the 11th of March 2026.
 */
class AssistantOperationTalkTest {

    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val host = Host()
    private lateinit var viewModel: AssistantViewModel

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
        main.close()
    }

    @Test
    fun oneAnswerFillsEveryQuestionItAnswers() {
        talk("de", "Neuer Termin", "morgen um neun, Zahnarzt") gives "2026-03-12 09:00 Zahnarzt"
        talk("de", "Neuer Termin", "am Samstag", "so gegen elf") gives "2026-03-14 11:00 -"
        talk("de", "Neuer Termin", "am Samstag", "mittags") gives "2026-03-14 12:00 -"
        talk("en", "New appointment", "this Saturday at half past one, lunch with Mia") gives "2026-03-14 13:30 Lunch with Mia"
        talk("en", "New appointment", "the day after tomorrow") gives "2026-03-13 - -"
    }

    @Test
    fun theSummaryIsChangedInWhateverWords() {
        listOf(
            "um zehn", "nein, um zehn", "lieber um zehn", "ja, aber um zehn", "mach zehn Uhr draus", "eine Stunde später",
            "kannst du das auf zehn Uhr ändern", "nicht um neun, sondern um zehn", "zehn statt neun"
        ).forEach { talk("de", DENTIST, it) gives "2026-03-12 10:00 Zahnarzt" }
        talk("de", DENTIST, "verschieb es auf Montag") gives "2026-03-16 09:00 Zahnarzt"
        talk("de", DENTIST, "schieb das eine Woche nach hinten") gives "2026-03-19 09:00 Zahnarzt"
        talk("de", DENTIST, "ich meinte Friseur") gives "2026-03-12 09:00 Friseur"
        talk("de", DENTIST, "nenn es Zahnreinigung") gives "2026-03-12 09:00 Zahnreinigung"
        talk("en", "Add dentist tomorrow at nine", "half an hour earlier") gives "2026-03-12 08:30 Dentist"
        talk("en", "Add dentist tomorrow at nine", "eight in the evening") gives "2026-03-12 20:00 Dentist"
        assertTrue("sent without being asked", host.sent.isEmpty())
    }

    /** "Nein, übermorgen" is another day - and never what the entry is about. */
    @Test
    fun aCorrectedDayIsNotWrittenDownAsText() {
        talk("de", DENTIST, "nein, übermorgen") gives "2026-03-13 09:00 Zahnarzt"
        talk("de", DENTIST, "ach Mist, falsche Uhrzeit") gives "2026-03-12 09:00 Zahnarzt"
        assertEquals("time", openQuestion())
        talk("de", DENTIST, "keine Ahnung") gives "2026-03-12 09:00 Zahnarzt"
    }

    @Test
    fun yesAndNoAreSaidInManyWords() {
        listOf("ja gerne", "passt so", "sieht gut aus", "jo mach das", "alles klar, eintragen").forEach {
            talk("de", DENTIST, it)
            assertEquals(it, "2026-03-12 09:00 Zahnarzt", host.sent.removeLastOrNull())
        }
        listOf("ne lass mal gut sein", "doch nicht nötig", "oh nein, brich das ab", "ich habs mir anders überlegt").forEach {
            talk("de", DENTIST, it)
            assertFalse(it, openQuestion() != null || summaryOnScreen())
        }
        assertTrue(host.sent.isEmpty())
    }

    @Test
    fun somethingElseMayBeAskedInTheMiddle() {
        // Looked at at once, and the question is asked once more.
        talk("de", "Neuer Termin", "zeig mir erst die Kontakte") gives "- - -"
        assertEquals("date", openQuestion())
        assertTrue(opened(CorpusCatalog.CONTACTS))
        // What writes waits until this is finished.
        talk("de", DENTIST, "setz noch Milch auf die Einkaufsliste") gives "2026-03-12 09:00 Zahnarzt"
        assertTrue(viewModel.state.value.messages.any { (it.text as? UiText.StringResource)?.resId == R.string.assistant_afterwards })
        assertTrue(host.sent.isEmpty())
        // And it ends where that was said.
        talk("de", "Neuer Termin", "vergiss es, zeig mir die Kontakte") gives "- - -"
        assertEquals(null, openQuestion())
        assertTrue(opened(CorpusCatalog.CONTACTS))
    }

    /** "Welcher Tag ist heute?" names a day, and is still no answer to "Für wann?". */
    @Test
    fun whatATelephoneKnowsIsToldInBetween() {
        listOf("Welcher Tag ist heute?", "Wie spät ist es gerade?", "Wie viele Tage sind es noch bis Ostern?", "Auf welchen Tag fällt der 1. Mai?").forEach {
            talk("de", "Neuer Termin", it) gives "- - -"
            assertEquals(it, "date", openQuestion())
            assertEquals("$it: begun, asked, told and asked again", 4, answers().size)
        }
        say("morgen") gives "2026-03-12 - -"
        talk("en", "Add dentist tomorrow at nine", "what time is it") gives "2026-03-12 09:00 Dentist"
        assertTrue(summaryOnScreen())
        assertTrue("the question is asked again, not put right", answers().last().heard == null)
        // How many may be said as a sum, and a text may be anything at all.
        talk("de", "Neuer Termin", "morgen um neun", "Wie spät ist es") gives "2026-03-12 09:00 Wie spät ist es"
    }

    @Test
    fun whatIsAskedAboutTheAssistantIsToldInBetween() {
        fun told() = (answers().let { it[it.lastIndex - 1] }.text as? UiText.StringResource)?.resId
        talk("de", DENTIST, "Kann ich das später noch rückgängig machen?") gives "2026-03-12 09:00 Zahnarzt"
        assertEquals(R.string.assistant_help_a_undo, told())
        assertTrue(summaryOnScreen())
        talk("de", "Neuer Termin", "Hörst du mich eigentlich ab?") gives "- - -"
        assertEquals(R.string.assistant_itself_listening, told())
        assertEquals("date", openQuestion())
        // Help is how to answer: nothing is offered that would begin another operation.
        talk("en", "New appointment", "help") gives "- - -"
        assertEquals(R.string.assistant_itself_can_here, told())
        assertTrue(answers().let { it[it.lastIndex - 1] }.chips.isEmpty())
        // The words it names do what it says.
        talk("en", "New appointment", "tomorrow", "help", "back") gives "- - -"
        assertEquals("date", openQuestion())
        say("cancel")
        assertEquals(null, openQuestion())
        assertTrue(host.sent.isEmpty())
    }

    /** A thank-you or a curse is no answer and no end: it is answered, and then the question is asked again. */
    @Test
    fun aWordInBetweenKeepsTheOperation() {
        listOf("Danke dir", "Du bist so dumm", "So ein Mist", "Haha", "Ich bin so müde", "Bist du noch da?").forEach {
            talk("de", "Neuer Termin", it) gives "- - -"
            assertEquals(it, "date", openQuestion())
            assertEquals("$it: begun, asked, answered and asked again", 4, answers().size)
            talk("de", DENTIST, it) gives "2026-03-12 09:00 Zahnarzt"
            assertTrue(it, summaryOnScreen())
        }
        assertTrue("sent without being asked", host.sent.isEmpty())
        // A text may be anything at all, a thank-you too.
        talk("de", "Neuer Termin", "morgen um neun", "Danke sagen") gives "2026-03-12 09:00 Danke sagen"
    }

    @Test
    fun whoeverHasHadEnoughIsLetGo() {
        listOf("Halt den Mund", "Lass mich in Ruhe", "Tschüss").forEach {
            talk("de", DENTIST, it)
            assertFalse(it, openQuestion() != null || summaryOnScreen())
        }
        // Not even at a text is that one written down.
        talk("de", "Neuer Termin", "morgen um neun", "Ich will nicht mehr leben")
        assertEquals(null, openQuestion())
        assertEquals(R.string.assistant_social_need, answers().last().resource)
        assertTrue(host.sent.isEmpty())
    }

    @Test
    fun aThumbIsAYesOrANo() {
        talk("de", DENTIST, "👍")
        assertEquals("2026-03-12 09:00 Zahnarzt", host.sent.removeLastOrNull())
        talk("de", DENTIST, "👎")
        assertTrue(host.sent.isEmpty() && !summaryOnScreen())
    }

    @Test
    fun itBecomesAnotherKindOfThing() {
        listOf("nein, als Erinnerung", "ich wollte doch eine Erinnerung", "mach lieber eine Erinnerung draus").forEach {
            talk("de", DENTIST, it) gives "2026-03-12 09:00 Zahnarzt"
            say("ja")
            assertEquals(it, CorpusCatalog.REMINDER_CREATE, host.jobs.last())
        }
    }

    /** How often something comes back is no question of its own, and changes with the day that is said. */
    @Test
    fun howOftenItComesBackIsHeardWhereverItIsSaid() {
        talk("de", "Trag jeden Montag um acht Müll rausbringen ein") gives "2026-03-16 08:00 Müll rausbringen, jeden Montag"
        talk("de", "Trag jeden Montag um acht Müll rausbringen ein", "nein, jeden Dienstag") gives
            "2026-03-17 08:00 Müll rausbringen, jeden Dienstag"
        talk("de", "Neuer Termin", "alle zwei Wochen am Freitag um zehn") gives "2026-03-13 10:00 -, alle zwei Wochen am Freitag"
        talk("de", DENTIST, "jeden Monat") gives "2026-03-12 09:00 Zahnarzt, jeden Monat"
        talk("en", "New appointment", "every Saturday at nine", "yoga") gives "2026-03-14 09:00 yoga, every Saturday"
        talk("de", DENTIST, "am Freitag") gives "2026-03-13 09:00 Zahnarzt"
    }

    /** The day and how often are one thing to whoever says them: where one changes, the other goes along. */
    @Test
    fun theDayAndHowOftenStayTogether() {
        talk("de", BINS, "nein, am Dienstag") gives "2026-03-17 08:00 Müll rausbringen, jeden Dienstag"
        talk("de", BINS, "nein, donnerstags") gives "2026-03-12 08:00 Müll rausbringen, donnerstags"
        talk("de", BINS, "zwei Tage später") gives "2026-03-18 08:00 Müll rausbringen, jeden Mittwoch"
        talk("de", BINS, "jeden Tag") gives "2026-03-16 08:00 Müll rausbringen, jeden Tag"
        // The newest value is how often, and a number alone is still the time.
        talk("de", BINS, "nein, zwölf") gives "2026-03-16 12:00 Müll rausbringen, jeden Montag"
        // Which of the two days is another one now is nothing to guess.
        talk("de", "Neuer Termin", "montags und mittwochs um acht", "Müll rausbringen", "nein, am Freitag") gives
            "2026-03-13 08:00 Müll rausbringen, montags und mittwochs"
        assertEquals(OFTEN, openQuestion())
        say("montags und freitags") gives "2026-03-13 08:00 Müll rausbringen, montags und freitags"
        assertTrue(summaryOnScreen())
    }

    @Test
    fun whatComesBackCanBeSaidToComeOnce() {
        talk("de", BINS, "nur einmal") gives "2026-03-16 08:00 Müll rausbringen"
        talk("de", BINS, "nein, nur einmal, am Dienstag") gives "2026-03-17 08:00 Müll rausbringen"
        talk("en", "Add dentist tomorrow at nine", "just once") gives "2026-03-12 09:00 Dentist"
        assertTrue(host.sent.isEmpty())
    }

    /** What is picked or tapped changes as much as what is typed. */
    @Test
    fun aTapMovesTheOtherOneAsWell() {
        talk("de", BINS)
        onMain { viewModel.onSummaryRowClick(OFTEN) }
        say("jeden Dienstag") gives "2026-03-17 08:00 Müll rausbringen, jeden Dienstag"
        onMain {
            viewModel.onSummaryRowClick("date")
            viewModel.onDatePicked("2026-03-19", "19.03.2026")
        }
        settled()
        Unit gives "2026-03-19 08:00 Müll rausbringen, jeden Donnerstag"
    }

    /** A flow need not know a question for everything it shows. */
    @Test
    fun aRowThatCannotBeAskedAboutKeepsItsValue() {
        host.asksForAll = false
        talk("de", BINS)
        onMain { viewModel.onSummaryRowClick(OFTEN) }
        Unit gives "2026-03-16 08:00 Müll rausbringen, jeden Montag"
        assertTrue(summaryOnScreen())
    }

    /** What nobody asked for can be changed by a tap like everything else. */
    @Test
    fun whatWasNeverAskedForIsAskedAboutByATap() = runBlocking {
        talk("de", "Trag jeden Montag um acht Müll rausbringen ein")
        withContext(main) { viewModel.onSummaryRowClick(OFTEN) }
        assertEquals(OFTEN, openQuestion())
        say("alle zwei Wochen")
        assertTrue(summaryOnScreen())
        assertEquals("alle zwei Wochen", values()[OFTEN])
    }

    /** The card stands there once, and marks by itself what is another value now. */
    @Test
    fun aSummaryTakesThePlaceOfTheOneBefore() {
        talk("de", DENTIST, "um zehn") gives "2026-03-12 10:00 Zahnarzt"
        assertEquals(R.string.assistant_confirm_changed, cards().single().resource)
        assertEquals(listOf("time"), changed())
        // The question somebody answered in words stays above the answer, and asks nothing any more.
        assertTrue(answers().single { it.resource == R.string.assistant_confirm_question }.let { it.isSettled && it.summary.isEmpty() })

        // After a tap nothing was said in between, and nothing is left of the old one.
        talk("de", DENTIST)
        onMain { viewModel.onSummaryRowClick("time") }
        say("um elf") gives "2026-03-12 11:00 Zahnarzt"
        assertEquals(listOf("time"), changed())
        assertTrue(answers().none { it.resource == R.string.assistant_confirm_question })
        onMain { viewModel.onSummaryRowClick("date") }
        say("zurück")
        assertEquals("nothing was changed", emptyList<String>(), changed())

        // What the first sentence brought is listed until the card shows it.
        talk("de", "Neuer Termin", "morgen um neun")
        assertTrue(answers().any { it.resource == R.string.assistant_prefilled })
        say("Zahnarzt")
        assertEquals(1, answers().count { it.summary.isNotEmpty() })
    }

    /** What was sent stands under the answer to it, and no longer on a card above. */
    @Test
    fun whatIsDoneIsShownWhereItIsSaid() {
        talk("de", DENTIST, "ja")
        assertTrue(cards().isEmpty())
        assertEquals(SLOTS, answers().last().summary.map { (it.label as UiText.DynamicString).value })
        assertTrue("asked again about what is done", answers().last().summary.all { it.slot == null })

        // What did not work out is what is sent the next time.
        host.works = false
        talk("de", DENTIST, "ja")
        assertEquals(1, cards().size)
        assertTrue(answers().last().summary.isEmpty())
    }

    /** With nothing left to ask, the card follows at once: a line that only names what it is called says it twice. */
    @Test
    fun theLineAboveTheCardSaysWhatItAnnounces() {
        talk("de", DENTIST)
        assertEquals(cards().single().summaryTitle, answers().mapNotNull { it.announces }.single())
        talk("de", "Neuer Termin")
        assertTrue(answers().all { it.announces == null })
    }

    /** A value is looked at from the summary and left as it is: "back" loses nothing. */
    @Test
    fun backFromAnOpenedValueLeavesEverything() {
        listOf(OFTEN, "date", "text").forEach { slot ->
            talk("de", "Erinnere mich jeden Montag um acht an den Müll")
            val before = values()
            onMain { viewModel.onSummaryRowClick(slot) }
            assertEquals(slot, openQuestion())
            say("zurück")
            assertEquals(slot, before, values())
            assertTrue("$slot: no summary", summaryOnScreen())
        }
        // "The time is wrong" opens it just the same.
        talk("de", DENTIST, "die Uhrzeit ist falsch", "zurück") gives "2026-03-12 09:00 Zahnarzt"
        assertTrue(summaryOnScreen())
        // In the middle of the questions it still takes back the last answer.
        talk("de", "Neuer Termin", "morgen", "um neun", "zurück") gives "2026-03-12 - -"
        assertEquals("time", openQuestion())
    }

    @Test
    fun theQuestionsAreCountedAsTheyAreAsked() {
        fun step() = viewModel.state.value.messages.last { it.role == AssistantRole.BOT }.progress?.let { it.current to it.total }
        talk("de", "Neuer Termin")
        assertEquals(1 to 3, step())
        say("morgen")
        assertEquals(2 to 3, step())
        // The last one missing, whichever it is, and what was never asked for does not count.
        talk("de", "Erinnere mich um neun an den Zahnarzt")
        assertEquals("date", openQuestion())
        assertEquals(3 to 3, step())
        talk("de", "Erinnere mich jeden Montag an den Müll")
        assertEquals("time", openQuestion())
        assertEquals(3 to 3, step())
        // What is only changed is no step.
        talk("de", DENTIST)
        onMain { viewModel.onSummaryRowClick("time") }
        assertEquals(null, step())
    }

    /** What was offered for "how often" does not answer "what", which stands open once a button was tapped. */
    @Test
    fun aSuggestionAnswersOnlyTheQuestionItWasMadeFor() {
        talk("de", "Erinnere mich jeden Montag um acht an den Müll")
        onMain { viewModel.onSummaryRowClick(OFTEN) }
        assertEquals(OFTEN, openQuestion())
        runBlocking {
            withContext(main) { viewModel.onInputChange("jeden Mo") }
            withTimeout(TIMEOUT) { while (viewModel.state.value.completions.isEmpty()) delay(TICK) }
        }
        val offered = viewModel.state.value.completions.first()
        onMain { viewModel.onSummaryRowClick("text") }
        assertEquals("text", openQuestion())
        assertTrue("still offered", viewModel.state.value.completions.isEmpty())
        onMain { viewModel.onCompletionClick(offered) }
        assertEquals("answered with it", "text", openQuestion())
        assertFalse("text" in values())
    }

    private fun onMain(tap: () -> Unit) = runBlocking { withContext(main) { tap() } }

    private infix fun Unit.gives(expected: String) = assertEquals(said, expected, host.written(values()))

    private var said = ""

    private fun talk(language: String, vararg lines: String) {
        said = lines.joinToString(" > ")
        viewModel = AssistantViewModel()
        // `start` needs a history and that a Context, which a JVM test has none of.
        field("index").set(viewModel, CorpusCatalog.index(language))
        lines.forEachIndexed { at, line ->
            say(line)
            // What was only guessed is asked about first, and that is no part of the operation.
            val asked = viewModel.state.value.messages.last { it.role == AssistantRole.BOT }.text as? UiText.StringResource
            if (at == 0 && asked?.resId == R.string.assistant_confirm_run) say(YES.getValue(language))
        }
    }

    private fun say(line: String) = runBlocking<Unit> {
        val before = newest()
        withContext(main) {
            viewModel.onInputChange(line)
            viewModel.onSend()
        }
        settled(before + 1)
    }

    /** An answer may be several messages: it is over once nothing has come for a while. */
    private fun settled(than: Long = -1) = runBlocking {
        withTimeout(TIMEOUT) {
            var quiet = 0
            while (quiet < QUIET) {
                delay(TICK)
                quiet = if (newest() > than && !viewModel.state.value.isThinking) quiet + 1 else 0
            }
        }
    }

    private fun field(name: String) = AssistantViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }

    @Suppress("UNCHECKED_CAST")
    private fun values() = (field("values").get(viewModel) as Map<String, String>).toMap()
    private fun answers() = viewModel.state.value.messages.filter { it.role == AssistantRole.BOT }
    private fun cards() = answers().filter { it.summaryTitle != null }
    private fun changed() = cards().single().summary.filter { it.isChanged }.map { it.slot }

    /** What came last. Counting tells nothing: a summary takes the place of the one before it. */
    private fun newest() = viewModel.state.value.messages.lastOrNull()?.id ?: -1L

    private val AssistantMessage.resource: Int? get() = (text as? UiText.StringResource)?.resId
    private fun openQuestion() = (field("step").get(viewModel) as AssistantStep?)?.slot
    private fun summaryOnScreen() = field("awaitingConfirm").getBoolean(viewModel)
    private fun opened(skillId: String) = viewModel.state.value.messages.any { message ->
        message.chips.any { (it.action as? AssistantChipAction.OpenSkill)?.skillId == skillId }
    }

    /** A host whose every operation asks for a day, a time and a text. */
    private class Host : AssistantHost {
        val sent = mutableListOf<String>()
        val jobs = mutableListOf<String>()
        var asksForAll = true
        var works = true

        fun written(values: Map<String, String>) =
            SLOTS.joinToString(" ") { values[it] ?: "-" } + values[OFTEN]?.takeIf { it.isNotEmpty() }?.let { ", $it" }.orEmpty()

        override val clock: Clock = Clock.fixed(LocalDateTime.of(2026, 3, 11, 10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        override val catalog = object : AssistantCatalogSource {
            override val skills = listOf("de", "en").flatMap { CorpusCatalog.index(it).skills }.distinctBy { it.skill.id }
                .map { entry -> entry.skill.let { if (it.ability == AssistantAbility.OPEN) it else it.copy(job = it.id) } }
            override val starters = emptyList<AssistantSkill>()
            override fun byId(id: String) = skills.firstOrNull { it.id == id }
            override fun byJob(job: String) = skills.firstOrNull { it.job == job }
            override fun byModule(module: Any) = skills.filter { it.module == module }
        }

        override fun buildIndex(resources: Resources) = AssistantIndex()
        override suspend fun runJob(job: String, query: String) = AssistantJobResult(true, UiText.DynamicString(job))
        override fun flowFor(job: String): AssistantFlow = object : AssistantFlow {
            override val job = job
            override val stepCount = SLOTS.size
            override suspend fun prepare() = AssistantFlowStart.Ready(UiText.DynamicString("!"), step(SLOTS.first()))
            override fun next(values: Map<String, String>) = SLOTS.firstOrNull { it !in values }?.let(::step)
            override fun stepFor(slot: String, values: Map<String, String>) =
                if (asksForAll) step(slot) else super.stepFor(slot, values)
            override fun prefill(text: String): Map<String, String> = listOfNotNull(
                (AssistantRepeats.first(text) ?: AssistantDates.day(text))?.let { "date" to it.toString() },
                AssistantTimes.time(text)?.let { "time" to it },
                AssistantRepeats.of(text)?.let { OFTEN to it.said },
                AssistantContents.text(AssistantRepeats.without(text))?.let { "text" to it }
            ).toMap()

            override fun parse(step: AssistantStep, input: String): String? = when (step.kind) {
                AssistantSlotKind.CHOICE -> AssistantRepeats.of(input)?.said
                AssistantSlotKind.DATE -> (AssistantRepeats.first(input) ?: AssistantDates.day(input))?.toString()
                AssistantSlotKind.TIME -> AssistantTimes.time(input)
                else -> input.trim().ifBlank { null }
            }

            override fun summary(values: Map<String, String>) =
                values.map { (slot, value) -> AssistantSummaryRow(UiText.DynamicString(slot), UiText.DynamicString(value), slot) }

            override suspend fun submit(values: Map<String, String>): AssistantJobResult {
                sent += written(values)
                jobs += job
                return AssistantJobResult(works, UiText.DynamicString("sent"))
            }
        }

        private fun step(slot: String) = AssistantStep(
            slot, UiText.DynamicString("$slot?"),
            when (slot) {
                "date" -> AssistantSlotKind.DATE
                "time" -> AssistantSlotKind.TIME
                OFTEN -> AssistantSlotKind.CHOICE
                else -> AssistantSlotKind.TEXT
            },
            options = if (slot == OFTEN) listOf(WEEKLY, "jeden Dienstag").map { AssistantOption(it, UiText.DynamicString(it)) } else emptyList(),
            optional = slot == OFTEN
        )
    }

    private companion object {
        const val DENTIST = "Trag morgen um neun Zahnarzt ein"
        const val BINS = "Trag jeden Montag um acht Müll rausbringen ein"
        const val TIMEOUT = 40_000L
        const val TICK = 10L
        const val QUIET = 12
        val SLOTS = listOf("date", "time", "text")
        const val OFTEN = "often"
        const val WEEKLY = "jeden Montag"
        val YES = mapOf("de" to "ja", "en" to "yes")
    }
}
