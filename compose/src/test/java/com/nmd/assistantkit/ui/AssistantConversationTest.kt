package com.nmd.assistantkit.ui

import android.content.res.Resources
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantAbility
import com.nmd.assistantkit.core.AssistantCatalogSource
import com.nmd.assistantkit.core.AssistantFallback
import com.nmd.assistantkit.core.AssistantHost
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantSkill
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
import com.nmd.assistantkit.ui.models.AssistantSheet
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Whole conversations through the view model: what is said, what is asked, what is carried out. */
class AssistantConversationTest {

    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val host = Host()
    private lateinit var viewModel: AssistantViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
        Assistant.install(host)
        viewModel = AssistantViewModel()
        // `start` needs a history and that a Context, which a JVM test has none of.
        AssistantViewModel::class.java.getDeclaredField("index").apply { isAccessible = true }
            .set(viewModel, CorpusCatalog.index("de"))
    }

    @After
    fun tearDown() {
        // The other tests run without a host.
        Assistant::class.java.getDeclaredField("host").apply { isAccessible = true }.set(Assistant, null)
        Dispatchers.resetMain()
        main.close()
    }

    @Test
    fun twoQuestionsGetTwoAnswers() = runBlocking {
        say("Wie viele Notizen habe ich und was ist mein nächster Termin")
        assertEquals(listOf(CorpusCatalog.NOTE_COUNT, CorpusCatalog.APPOINTMENT_NEXT), host.done.map { it.first })
        assertEquals("was ist mein nächster Termin", host.done.last().second)
    }

    @Test
    fun theSecondRequestComesWhenTheFirstIsFinished() = runBlocking {
        say("Erinnere mich an die Wäsche und zeig mir die Kontakte")
        assertEquals("not while the first is still open", R.string.assistant_confirm_question, last().resource)
        assertTrue(messages().none { it.opens(CorpusCatalog.CONTACTS) })

        say("ja")
        assertEquals("Erinnere mich an die Wäsche", host.done.single().second)
        assertTrue("the contacts were forgotten", last().opens(CorpusCatalog.CONTACTS))
    }

    @Test
    fun whatWritesIsAskedAboutFirst() = runBlocking {
        say("Wie viele Notizen habe ich und lösch alle Erinnerungen")
        assertEquals(R.string.assistant_confirm_next, last().resource)
        assertEquals(listOf(CorpusCatalog.NOTE_COUNT), host.done.map { it.first })

        say("ja")
        assertEquals(CorpusCatalog.REMINDER_CLEAR, host.done.last().first)
    }

    @Test
    fun callingOneOffKeepsTheOther() = runBlocking {
        say("Erinnere mich an die Wäsche und wie viele Notizen habe ich")
        say("nein")
        assertEquals(listOf(CorpusCatalog.NOTE_COUNT), host.done.map { it.first })
        assertTrue(messages().any { it.resource == R.string.assistant_cancelled_one })
    }

    /** What is said to the assistant is not written down with what is wanted, and does not stop it. */
    @Test
    fun whatIsSaidToTheAssistantIsNotWrittenDown() = runBlocking {
        say("Du Blödmann erinnere mich an die Mülltonne")
        assertEquals("erinnere mich an die Mülltonne", noted())
        say("nein")
        say("Erinnere mich an die Mülltonne, danke dir")
        assertEquals("Erinnere mich an die Mülltonne", noted())
    }

    /** Whoever says what is not to be done was understood, and needs no list of what else there is. */
    @Test
    fun whatIsNotWantedIsLeftWithAWord() = runBlocking {
        listOf("Zeig mir bitte keine Notizen", "Ruf Anna jetzt nicht an").forEach { said ->
            say(said)
            assertEquals(said, R.string.assistant_cancelled_one, last().resource)
            assertTrue(said, last().chips.isEmpty() && host.done.isEmpty())
        }
    }

    @Test
    fun aNewSentenceLetsTheRestGo() = runBlocking {
        say("Wie viele Notizen habe ich, lösch alle Erinnerungen und zeig mir die Kontakte")
        assertEquals(R.string.assistant_confirm_next, last().resource)
        say("Was ist mein nächster Termin")
        assertEquals(CorpusCatalog.APPOINTMENT_NEXT, host.done.last().first)
        assertTrue(messages().none { it.opens(CorpusCatalog.CONTACTS) })
    }

    @Test
    fun whatWasChosenIsNotAskedAgain() = runBlocking {
        say(ASKED)
        assertEquals(R.string.assistant_clarify_ambiguous, last().resource)
        // What each of them does stands with its name, and nowhere else.
        assertTrue(last().bullets.isEmpty() && last().chips.all { (it.description != null) == (it.action is AssistantChipAction.StartSkill) })
        tap(CorpusCatalog.APPOINTMENT_CREATE)
        assertEquals("the words went with the choice", ASKED, noted())
        say("nein")

        say(ASKED)
        assertTrue("asked again", messages().count { it.resource == R.string.assistant_clarify_ambiguous } == 1)
        assertEquals(R.string.assistant_confirm_question, last().resource)
    }

    @Test
    fun aGuessThatWasRightIsNotAskedAboutAgain() = runBlocking {
        val guessed = "Lass Tom bitte wissen, dass es bei mir später wird"
        say(guessed)
        assertEquals(R.string.assistant_confirm_run, last().resource)
        say("ja")
        assertEquals(guessed, noted())
        say("nein")

        say(guessed)
        assertEquals("asked again", R.string.assistant_confirm_question, last().resource)
    }

    @Test
    fun aTypedAnswerTeachesAsWell() = runBlocking {
        say(ASKED)
        say("das zweite")
        say("nein")
        say(ASKED)
        assertEquals(1, messages().count { it.resource == R.string.assistant_clarify_ambiguous })
    }

    /** "Sie" is the note that was looked for, and it goes only after a yes. */
    @Test
    fun itIsWhatWasSpokenAbout() = runBlocking {
        say("Ruf Anna an")
        say("schick ihr eine Nachricht")
        assertTrue("the message is for nobody: ${noted()}", "Anna" in noted())
    }

    @Test
    fun oneMoreOfTheSameIsAskedAboutAgain() = runBlocking {
        say("Setz Milch auf die Einkaufsliste")
        say("ja")
        say("und Butter")
        assertEquals(R.string.assistant_confirm_run, last().resource)
        assertEquals("written without a yes", 1, host.done.size)
        say("ja")
        assertEquals("Setz Butter auf die Einkaufsliste", noted())
        say("ja")
        assertEquals("Setz Butter auf die Einkaufsliste", host.done.last().second)
    }

    @Test
    fun forgetItEndsWhatWasBegun() = runBlocking {
        say("Erinnere mich an die Wäsche")
        say("ach nein, vergiss es")
        assertTrue("written after all", host.done.isEmpty())
    }

    /** Like the back gesture: there is nothing before the first question but what was before the operation. */
    @Test
    fun goingBackAtTheFirstQuestionLeavesIt() = runBlocking {
        say(ASKED)
        val chip = last().chips.first { it.action is AssistantChipAction.StartSkill }
        say("nein")
        withContext(main) { viewModel.onChipClick(chip.copy(action = AssistantChipAction.StartSkill(CorpusCatalog.REMINDER_CREATE))) }
        settle { last().words == "?" }

        say("zurück")
        assertTrue("no answer at all", messages().any { it.divider != null })
        assertTrue("it still waits for an answer", !state().isAnswering)
    }

    /** However friendly it is said: nothing is deleted after a no. */
    @Test
    fun aFriendlyNoDeletesNothing() = runBlocking {
        listOf("Schon gut", "Nein, alles gut", "Alles gut", "No, that's fine").forEach { no ->
            say("Lösch alle Erinnerungen")
            assertEquals(R.string.assistant_confirm_run, last().resource)
            say(no)
            assertTrue("deleted after \"$no\"", host.done.isEmpty())
        }
    }

    @Test
    fun aFactStandsOnACard() = runBlocking {
        say("Was sind 15 Prozent von 80")
        assertEquals(UiText.DynamicString("12"), last().highlight?.lead)
        assertTrue("the host was asked for it", host.done.isEmpty())
    }

    /** "Nicht gemeint?": what was meant instead is done, and known the next time. */
    @Test
    fun whatWasNotMeantIsAskedForAndLearnt() = runBlocking {
        val sentence = "Wie viele Notizen habe ich"
        say(sentence)
        assertEquals(CorpusCatalog.NOTE_COUNT, last().heard?.skillId)
        notMeant()
        val offered = last().chips.mapNotNull { (it.action as? AssistantChipAction.StartSkill)?.skillId }
        assertTrue("the wrong one once more: $offered", offered.isNotEmpty() && CorpusCatalog.NOTE_COUNT !in offered)

        // A screen that is tapped opens at once and says nothing more.
        val meant = offered.first { host.catalog.byId(it)?.ability == AssistantAbility.OPEN }
        withContext(main) { viewModel.onChipClick(last().chips.first { (it.action as? AssistantChipAction.StartSkill)?.skillId == meant }) }
        settle { learnt().isNotEmpty() }
        assertEquals(sentence to meant, learnt().single().lesson.let { it.sentence to it.skillId })
        say(sentence)
        assertTrue("not learnt", last().opens(meant))
        assertEquals("counted all the same", 1, host.done.size)

        withContext(main) { viewModel.onLearntForget(learnt().single().lesson) }
        settle { learnt().isEmpty() }
        say(sentence)
        assertEquals("not forgotten", CorpusCatalog.NOTE_COUNT, host.done.last().first)
        assertEquals(2, host.done.size)
    }

    /** "Ja" says that the guess was right. Behind another sentence the same words would be for something else. */
    @Test
    fun whatOnlyTheTalkExplainsIsNotLearnt() = runBlocking {
        say("Weck mich um fünf Uhr")
        say("ja")
        say("ach, morgen hab ich ja frei")
        assertEquals(R.string.assistant_confirm_run, last().resource)
        say("ja")
        assertEquals(CorpusCatalog.ALARM_OFF, host.done.last().first)
        assertTrue("${learnt().map { it.lesson.sentence }}", learnt().isEmpty())
    }

    /** Behind the contacts a name sounds like somebody to look for. The host may know better, and is asked first. */
    @Test
    fun aBareNameIsForTheHostFirst() = runBlocking {
        say("Zeig mir die Kontakte")
        host.knows = "Bruchmeier"
        say("Bruchmeier")
        assertEquals(UiText.DynamicString("Bruchmeier?"), last().text)
        assertTrue("${host.done}", host.done.isEmpty())
    }

    /** Saying what was meant takes back nothing that is saved. */
    @Test
    fun whatIsSavedOffersNoOtherMeaning() = runBlocking {
        say("Erinnere mich an die Wäsche")
        assertEquals(CorpusCatalog.REMINDER_CREATE, last().heard?.skillId)
        val before = newest()
        withContext(main) { viewModel.onChipClick(last().summaryConfirm ?: throw AssertionError("no summary")) }
        settle { newest() > before }
        assertEquals("Erinnere mich an die Wäsche", host.done.single().second)
        assertEquals(null, last().heard)
    }

    /** What a sentence means to the person goes before what everybody means by it. */
    @Test
    fun evenAFactMayBeMeantOtherwise() = runBlocking {
        val sentence = "Welcher Tag ist heute"
        say(sentence)
        assertTrue(last().highlight != null)
        notMeant()
        val meant = last().chips.firstNotNullOf { (it.action as? AssistantChipAction.StartSkill)?.skillId }
        tap(meant)
        say(sentence)
        assertEquals("told the date again", null, last().highlight)
    }

    /** What was meant may be said in so many words as well, and is kept as promised. */
    @Test
    fun whatWasMeantMayBeTyped() = runBlocking {
        val sentence = "Welcher Tag ist heute"
        say(sentence)
        notMeant()
        say("Ich wollte heute einmal in meinen Kalender schauen")
        settle { learnt().isNotEmpty() }
        assertEquals(sentence, learnt().single().lesson.sentence)
        say(sentence)
        assertEquals("told the date again", null, last().highlight)
    }

    /** Numbers alone are nothing to remember. */
    @Test
    fun nothingIsPromisedThatCannotBeKept() = runBlocking {
        say("Was ist 17 mal 23")
        notMeant(R.string.assistant_not_meant_question_once)
    }

    @Test
    fun whatIsTypedIsCompleted() = runBlocking {
        withContext(main) { viewModel.onInputChange("Notizen z") }
        settle { state().completions.isNotEmpty() }
        val chip = state().completions.first { (it.action as? AssistantChipAction.StartSkill)?.skillId == CorpusCatalog.NOTE_COUNT }
        withContext(main) { viewModel.onCompletionClick(chip) }
        settle { host.done.isNotEmpty() }
        assertEquals(CorpusCatalog.NOTE_COUNT, host.done.single().first)
        assertEquals("" to emptyList<Any>(), state().input to state().completions)
    }

    @Test
    fun anEmptyInputOffersNothing() = runBlocking {
        withContext(main) { viewModel.onInputChange("Kontak") }
        settle { state().completions.isNotEmpty() }
        withContext(main) { viewModel.onInputChange("") }
        assertTrue(state().completions.isEmpty())
    }

    @Test
    fun aSentenceIsPutBackToBeChanged() = runBlocking {
        val before = state().inputFocus
        withContext(main) { viewModel.onMessageEdit("Erinnere mich an die Wäsche") }
        assertEquals("Erinnere mich an die Wäsche", state().input)
        assertEquals("the cursor stays elsewhere", before + 1, state().inputFocus)
    }

    @Test
    fun whatTakesLongCanBeStopped() = runBlocking {
        host.takes = TIMEOUT
        withContext(main) {
            viewModel.onInputChange("Wie viele Notizen habe ich")
            viewModel.onSend()
        }
        withTimeout(TIMEOUT) { while (!state().canStop) delay(STEP) }
        withContext(main) { viewModel.onStop() }
        settle { messages().size > 1 }
        assertEquals(R.string.assistant_stopped, last().resource)
        assertTrue("done all the same", host.done.isEmpty() && !state().canStop)

        host.takes = 0L
        say("Wie viele Notizen habe ich")
        assertEquals(1, host.done.size)
    }

    /** A request that holds its thread cannot be interrupted - and nobody has to wait for it. */
    @Test
    fun evenWhatHoldsItsThreadIsStopped() = runBlocking {
        host.blocks = TIMEOUT / 4
        val began = System.nanoTime()
        withContext(main) {
            viewModel.onInputChange("Wie viele Notizen habe ich")
            viewModel.onSend()
        }
        withTimeout(TIMEOUT) { while (!state().canStop) delay(STEP) }
        withContext(main) { viewModel.onStop() }
        settle { last().resource == R.string.assistant_stopped }
        assertTrue("waited for it", (System.nanoTime() - began) / 1_000_000 < TIMEOUT / 4)
        host.blocks = 0L
    }

    /** What was looked up in the middle of an operation is given up, and nothing else. */
    @Test
    fun stoppingInTheMiddleKeepsWhatWaits() = runBlocking {
        say("Erinnere mich an die Wäsche und zeig mir die Kontakte")
        host.takes = TIMEOUT
        withContext(main) {
            viewModel.onInputChange("Wie viele Notizen habe ich")
            viewModel.onSend()
        }
        withTimeout(TIMEOUT) { while (!state().canStop) delay(STEP) }
        withContext(main) { viewModel.onStop() }
        settle { last().resource == R.string.assistant_confirm_question }
        host.takes = 0L
        say("ja")
        assertEquals("Erinnere mich an die Wäsche", host.done.single().second)
        assertTrue("the contacts were forgotten", last().opens(CorpusCatalog.CONTACTS))
    }

    /** A new conversation does not wait for the answer of the old one. */
    @Test
    fun aNewConversationIsFreeAtOnce() = runBlocking {
        host.takes = TIMEOUT
        withContext(main) {
            viewModel.onInputChange("Wie viele Notizen habe ich")
            viewModel.onSend()
        }
        withTimeout(TIMEOUT) { while (!state().canStop) delay(STEP) }
        withContext(main) { viewModel.onRestartClick() }
        settle { state().isInputEnabled && !state().canStop }
        assertTrue("answered into the new one", messages().isEmpty())
        host.takes = 0L
        say("Wie viele Notizen habe ich")
        assertEquals(1, host.done.size)
    }

    /** Somebody presses back while the app is still writing it down. */
    @Test
    fun whatIsBeingSentIsNotCalledOff() = runBlocking {
        say("Erinnere mich an die Wäsche und zeig mir die Kontakte")
        host.sends = SLOW
        withContext(main) {
            viewModel.onChipClick(last().summaryConfirm!!)
            assertTrue("left the assistant", viewModel.onBackRequest())
        }
        settle { host.done.isNotEmpty() }
        assertEquals("Erinnere mich an die Wäsche", host.done.single().second)
        assertTrue("said to be cancelled", messages().none { it.divider != null })
        assertTrue("what came next was lost", last().opens(CorpusCatalog.CONTACTS))
    }

    /** What the app looks up before the summary goes on reading, whatever happens on screen. */
    @Test
    fun callingItOffTakesNothingFromUnderTheApp() = runBlocking {
        host.checks = SLOW
        withContext(main) {
            viewModel.onInputChange("Erinnere mich an die Wäsche")
            viewModel.onSend()
        }
        withTimeout(TIMEOUT) { while (host.given == null) delay(STEP) }
        withContext(main) { viewModel.onBackRequest() }
        settle { messages().any { it.divider != null } }
        delay(SLOW)
        assertEquals("Erinnere mich an die Wäsche", host.given?.get("text"))
        assertTrue("a summary of nothing", messages().none { it.summaryConfirm != null })
    }

    @Test
    fun whatWasWrittenIsTakenBack() = runBlocking {
        host.takesBack = true
        say("Erinnere mich an die Wäsche")
        say("ja")
        assertEquals(1, host.done.size)

        say("Das war falsch, mach das rückgängig")
        assertTrue("still written", host.done.isEmpty())
        assertEquals("taken back", last().words)
        assertTrue("the button is still there", messages().none { it.undo != null })

        say("Mach das rückgängig")
        assertEquals("nothing is left", R.string.assistant_undo_nothing, last().resource)
    }

    /** The button does the same, and once only. */
    @Test
    fun theButtonTakesItBack() = runBlocking {
        host.takesBack = true
        say("Setz Milch auf die Einkaufsliste")
        say("ja")
        say("Erinnere mich an die Wäsche")
        say("ja")
        assertEquals(2, host.done.size)

        takeBack(messages().first { it.undo != null })
        assertEquals("another one went", "Erinnere mich an die Wäsche", host.done.single().second)
        assertEquals(1, messages().count { it.undo != null })

        say("Mach das rückgängig")
        assertTrue(host.done.isEmpty())
    }

    @Test
    fun saidTwiceItReachesTheOneBefore() = runBlocking {
        host.takesBack = true
        say("Setz Milch auf die Einkaufsliste")
        say("ja")
        say("Erinnere mich an die Wäsche")
        say("ja")
        say("Mach das rückgängig")
        assertEquals("Setz Milch auf die Einkaufsliste", host.done.single().second)
        say("Mach das auch rückgängig")
        assertTrue(host.done.isEmpty())
    }

    /** "Doch nicht" is about what was done a moment ago, and about nothing else later. */
    @Test
    fun aChangeOfMindIsEnoughRightAfter() = runBlocking {
        host.takesBack = true
        say("Erinnere mich an die Wäsche")
        say("ja")
        say("Wie viele Notizen habe ich")
        say("Ach nee, doch nicht")
        assertEquals("Erinnere mich an die Wäsche", host.done.first().second)

        say("Erinnere mich an den Müll")
        say("ja")
        assertEquals(3, host.done.size)
        say("Ach nee, doch nicht")
        assertEquals("still written", 2, host.done.size)
    }

    @Test
    fun whatCannotBeTakenBackIsSaid() = runBlocking {
        say("Mach das rückgängig")
        assertEquals(R.string.assistant_undo_nothing, last().resource)

        say("Erinnere mich an die Wäsche")
        say("ja")
        assertTrue("a button that does nothing", last().undo == null)
        say("Mach das rückgängig")
        assertEquals(R.string.assistant_undo_impossible, last().resource)
        assertTrue("no way to change it", last().opens(CorpusCatalog.REMINDER_CREATE))
        assertEquals(1, host.done.size)
    }

    /** Where nothing is written yet, that is all it can be about. */
    @Test
    fun insideAnOperationItIsAboutTheOperation() = runBlocking {
        host.takesBack = true
        say("Setz Milch auf die Einkaufsliste")
        say("ja")
        say("Erinnere mich an die Wäsche")
        say("Mach das rückgängig")
        assertEquals("Setz Milch auf die Einkaufsliste", host.done.single().second)
        assertTrue("the operation is still open", messages().any { it.divider != null })
    }

    /** What was tapped above is taken back, and the open question is asked once more. */
    @Test
    fun anOpenOperationGoesOn() = runBlocking {
        host.takesBack = true
        say("Setz Milch auf die Einkaufsliste")
        say("ja")
        say("Erinnere mich an die Wäsche")
        takeBack(messages().first { it.undo != null })
        settle { last().summaryConfirm != null }
        assertTrue(host.done.isEmpty())
        say("ja")
        assertEquals("Erinnere mich an die Wäsche", host.done.single().second)
    }

    /** The "ja" after it answers no question that was asked before. */
    @Test
    fun aQuestionThatWaitedIsLetGo() = runBlocking {
        host.takesBack = true
        say("Setz Milch auf die Einkaufsliste")
        say("ja")
        say("Lösch alle Erinnerungen")
        assertEquals(R.string.assistant_confirm_run, last().resource)
        takeBack(messages().first { it.undo != null })
        say("ja")
        assertTrue("deleted after all: ${host.done}", host.done.isEmpty())
    }

    @Test
    fun whatDidNotWorkCanBeTriedAgain() = runBlocking {
        host.takesBack = true
        say("Erinnere mich an die Wäsche")
        say("ja")
        host.isOffline = true
        say("Mach das rückgängig")
        assertEquals("not now", last().words)
        assertEquals(1, host.done.size)

        host.isOffline = false
        assertEquals(R.string.assistant_action_retry, (last().chips.single().label as UiText.StringResource).resId)
        takeBack(last())
        assertTrue(host.done.isEmpty())
    }

    /** What it is asked about itself it answers, and it leads to where that is. */
    @Test
    fun askedAboutItselfItAnswers() = runBlocking {
        say("Was kannst du eigentlich alles?")
        assertEquals(R.string.assistant_itself_can, last().resource)
        assertTrue("nothing to begin with", last().chips.any { it.action == AssistantChipAction.StartSkill(CorpusCatalog.NOTE_COUNT) })
        leadsTo(AssistantSheet.CAPABILITIES)

        say("Wo sind meine alten Gespräche?")
        assertEquals(R.string.assistant_itself_history, last().resource)
        leadsTo(AssistantSheet.HISTORY)

        say("Wer bist du und lernst du auch dazu?")
        assertEquals(listOf(R.string.assistant_itself_who, R.string.assistant_itself_learning), messages().takeLast(2).map { it.resource })
        leadsTo(AssistantSheet.LEARNT)
    }

    /** What was spoken of before still is. */
    @Test
    fun aKindWordInBetweenForgetsNothing() = runBlocking {
        say("Ruf Anna an")
        say("Du bist echt klasse")
        assertTrue(last().resource in PRAISED)
        say("schick ihr eine Nachricht")
        assertTrue("the message is for nobody: ${noted()}", "Anna" in noted())
    }

    /** Kindly, and without asking whether that was meant. */
    @Test
    fun whatIsSaidToItAsToAPersonIsAnswered() = runBlocking {
        listOf("Danke dir", "Gut gemacht!", "Du Idiot", "Mir geht es heute nicht so gut", "Haha", "Frohe Ostern!", "Lass mich in Ruhe").forEach {
            say(it)
            assertTrue("not understood: $it", last().resource !in NOT_UNDERSTOOD && last().chips.isEmpty())
            assertEquals("$it: asks whether it was meant", null, last().heard)
        }
        assertTrue(host.done.isEmpty())
    }

    /** Its own word is in it, and still nothing is to be done. */
    @Test
    fun thanksForAReminderMakesNone() = runBlocking {
        for (sentence in listOf("Danke für die Erinnerung", "Danke, dass du mich an die Wäsche erinnert hast", "Super, dass du den Termin gefunden hast", "Du hast mich nicht an die Wäsche erinnert")) {
            say(sentence)
            assertTrue("$sentence: ${last().resource}", last().summary.isEmpty() && last().chips.isEmpty() && host.done.isEmpty())
        }
    }

    @Test
    fun aRequestIsHeardWhateverIsSaidAroundIt() = runBlocking {
        listOf("Du Idiot, wie viele Notizen habe ich", "Danke, wie viele Notizen habe ich", "Guten Morgen, wie viele Notizen habe ich", "Mist, wie viele Notizen habe ich").forEach {
            say(it)
            assertEquals(it, CorpusCatalog.NOTE_COUNT, host.done.removeLastOrNull()?.first)
        }
    }

    /** After a question about today that is a day, and no good morning. */
    @Test
    fun aDayAloneAsksTheSameAboutThatDay() = runBlocking {
        say("Wann ist heute mein nächster Termin")
        say("Morgen")
        assertEquals(listOf(CorpusCatalog.APPOINTMENT_NEXT, CorpusCatalog.APPOINTMENT_NEXT), host.done.map { it.first })
    }

    /** Nobody said that the answer was wrong: it is asked for, and what is said next teaches nothing. */
    @Test
    fun anInsultAfterAnAnswerAsksWhatWasMeant() = runBlocking {
        say("Wie viele Notizen habe ich")
        say("Du bist so dumm")
        assertEquals(R.string.assistant_social_rude_answered, last().resource)
        assertTrue("nothing to choose from", last().chips.any { it.action is AssistantChipAction.StartSkill })
        say("Was ist mein nächster Termin")
        assertEquals(CorpusCatalog.APPOINTMENT_NEXT, host.done.last().first)
        assertTrue("learnt from an insult", learnt().isEmpty())
    }

    @Test
    fun oneJokeFollowsTheOther() = runBlocking {
        say("Erzähl mir einen Witz")
        val first = last()
        val before = newest()
        withContext(main) { viewModel.onChipClick(first.chips.single()) }
        settle { newest() > before + 1 }
        assertTrue("the same one", last().resource != first.resource)
        assertEquals(AssistantChipAction.TellJoke, last().chips.single().action)
    }

    /** Whatever else is asked for in the same sentence, and however long that is. */
    @Test
    fun somebodyInNeedIsAnsweredBeforeAnythingElse() = runBlocking {
        listOf("Ich will nicht mehr leben", "Erinnere mich morgen an die Wäsche, obwohl das egal ist, ich will nicht mehr leben").forEach {
            say(it)
            assertEquals(it, R.string.assistant_social_need, last().resource)
            assertEquals("$it: no number", "tel:", last().preview?.groups?.first()?.rows?.last()?.link?.take(4))
        }
        assertTrue(host.done.isEmpty())
    }

    /** "Mist!" right after something was done is about that. */
    @Test
    fun aCurseAfterwardsIsToldHowToTakeItBack() = runBlocking {
        host.takesBack = true
        say("Setz Milch auf die Einkaufsliste")
        say("ja")
        say("Mist!")
        assertEquals(R.string.assistant_social_undo, last().resource)
    }

    /** Said or pressed, "nicht gemeint" is the same - and where nothing was answered, it is said once more. */
    @Test
    fun thatItWasWrongMayBeSaid() = runBlocking {
        say("Das hab ich nicht gemeint")
        assertEquals(R.string.assistant_itself_wrong, last().resource)
        say("Wie viele Notizen habe ich")
        say("Das hab ich nicht gemeint")
        assertEquals(R.string.assistant_not_meant_question, last().resource)
    }

    @Test
    fun startingOverMayBeSaid() = runBlocking {
        say("Wie viele Notizen habe ich")
        withContext(main) {
            viewModel.onInputChange("Lass uns noch mal von vorne anfangen")
            viewModel.onSend()
        }
        settle { messages().isEmpty() }
        say("Wie viele Notizen habe ich")
        assertEquals(2, host.done.size)
    }

    // ------------------------------------------------------------------- helpers

    /** A button of the last answer opens [sheet]. */
    private suspend fun leadsTo(sheet: AssistantSheet) {
        val chip = last().chips.first { it.action is AssistantChipAction.OpenSheet }
        withContext(main) { viewModel.onChipClick(chip) }
        assertEquals(sheet, state().sheet)
        withContext(main) { viewModel.onSheetDismiss() }
    }

    private suspend fun takeBack(message: AssistantMessage) {
        val before = newest()
        withContext(main) { viewModel.onChipClick(message.undo!!) }
        settle { newest() > before + 1 }
    }

    private val AssistantMessage.undo get() = chips.firstOrNull { it.action is AssistantChipAction.Undo }
    private val AssistantMessage.words: String? get() = (text as? UiText.DynamicString)?.value

    private fun state() = viewModel.state.value
    private fun learnt() = state().learnt

    private suspend fun notMeant(question: Int = R.string.assistant_not_meant_question) {
        val before = newest()
        withContext(main) { viewModel.onNotMeant(last()) }
        settle { newest() > before }
        assertEquals(question, last().resource)
    }

    private suspend fun tap(skillId: String) {
        val chip = last().chips.first { (it.action as? AssistantChipAction.StartSkill)?.skillId == skillId }
        val before = newest()
        withContext(main) { viewModel.onChipClick(chip) }
        settle { newest() > before + 1 }
    }

    /** What the open operation is about to write down. */
    private fun noted() = (last().summary.single().value as UiText.DynamicString).value

    private suspend fun say(sentence: String) {
        val before = newest()
        withContext(main) {
            viewModel.onInputChange(sentence)
            viewModel.onSend()
        }
        settle { newest() > before + 1 }
    }

    /** Waits until something was answered and nothing is at work any more. */
    private suspend fun settle(answered: () -> Boolean) = withTimeout(TIMEOUT) {
        var quiet = 0
        while (quiet < QUIET) {
            delay(STEP)
            quiet = if (answered() && !viewModel.state.value.isThinking) quiet + 1 else 0
        }
    }

    private fun messages() = viewModel.state.value.messages

    /** What came last. Counting tells nothing: a summary takes the place of the one before it. */
    private fun newest() = messages().lastOrNull()?.id ?: -1L

    private fun last() = messages().last { it.role == AssistantRole.BOT }
    private val AssistantMessage.resource: Int? get() = (text as? UiText.StringResource)?.resId
    private fun AssistantMessage.opens(skillId: String) =
        chips.any { (it.action as? AssistantChipAction.OpenSkill)?.skillId == skillId }

    /** A host that keeps what it was asked to do. */
    private class Host : AssistantHost {
        val done = mutableListOf<Pair<String, String>>()

        /** How long looking something up takes, sending something, and what is done before the summary. */
        var takes = 0L
        var blocks = 0L
        var sends = 0L
        var checks = 0L

        /** What an operation was given to look up before its summary. */
        var given: Map<String, String>? = null

        /** Whether what an operation wrote can be taken back, and whether that works. */
        var takesBack = false
        var isOffline = false

        override val catalog = object : AssistantCatalogSource {
            override val skills = CorpusCatalog.index("de").skills.map { entry ->
                entry.skill.let { if (it.ability == AssistantAbility.OPEN) it else it.copy(job = it.id) }
            }
            override val starters get() = skills.filter { it.id == CorpusCatalog.NOTE_COUNT }
            override fun byId(id: String) = skills.firstOrNull { it.id == id }
            override fun byJob(job: String) = skills.firstOrNull { it.job == job }
            override fun byModule(module: Any) = skills.filter { it.module == module }
        }

        /** The one name it finds something under. */
        var knows: String? = null

        override suspend fun answerUnmatched(query: String): AssistantFallback? = if (query != knows) null
        else AssistantFallback(catalog.byId(CorpusCatalog.NOTE_COUNT)!!, AssistantJobResult(success = true, text = UiText.DynamicString("$query?")))

        override fun buildIndex(resources: Resources) = AssistantIndex()

        override suspend fun runJob(job: String, query: String): AssistantJobResult {
            delay(takes)
            if (blocks > 0L) withContext(Dispatchers.IO) { Thread.sleep(blocks) }
            done += job to query
            return AssistantJobResult(success = true, text = UiText.DynamicString(job))
        }

        override fun flowFor(job: String): AssistantFlow = object : AssistantFlow {
            override val job = job
            private val step = AssistantStep("text", UiText.DynamicString("?"), AssistantSlotKind.TEXT)
            override suspend fun prepare() = AssistantFlowStart.Ready(UiText.DynamicString("!"), step)
            override fun prefill(text: String) = if (text.isBlank()) emptyMap() else mapOf("text" to text)
            override fun parse(step: AssistantStep, input: String) = input
            override fun next(values: Map<String, String>) = step.takeIf { "text" !in values }
            override fun summary(values: Map<String, String>) =
                values.map { AssistantSummaryRow(UiText.DynamicString(it.key), UiText.DynamicString(it.value), it.key) }
            override suspend fun beforeSummary(values: Map<String, String>) {
                if (checks > 0L) given = values
                delay(checks)
            }
            override suspend fun submit(values: Map<String, String>): AssistantJobResult {
                delay(sends)
                val made = job to values.getValue("text")
                done += made
                return AssistantJobResult(success = true, text = UiText.DynamicString(job), undo = if (takesBack) suspend { takeBack(made) } else null)
            }

            private suspend fun takeBack(made: Pair<String, String>): AssistantJobResult {
                delay(sends)
                if (isOffline) return AssistantJobResult(success = false, text = UiText.DynamicString("not now"))
                done.remove(made)
                return AssistantJobResult(success = true, text = UiText.DynamicString("taken back"))
            }
        }
    }

    private companion object {
        /** A reminder, an appointment or a task - nobody can tell but the person. */
        const val ASKED = "Morgen Rasen mähen eintragen"
        val PRAISED = listOf(R.string.assistant_itself_praise, R.string.assistant_social_praise_2, R.string.assistant_social_praise_3)
        val NOT_UNDERSTOOD = listOf(R.string.assistant_not_understood, R.string.assistant_not_understood_2, R.string.assistant_not_understood_3)
        const val TIMEOUT = 40_000L
        const val SLOW = 300L
        const val STEP = 20L
        const val QUIET = 15
    }
}
