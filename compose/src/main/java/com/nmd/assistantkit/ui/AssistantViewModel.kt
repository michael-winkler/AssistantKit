package com.nmd.assistantkit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantAbility
import com.nmd.assistantkit.core.AssistantAims
import com.nmd.assistantkit.core.AssistantCompletion
import com.nmd.assistantkit.core.AssistantContext
import com.nmd.assistantkit.core.AssistantContextResolver
import com.nmd.assistantkit.core.AssistantConversation
import com.nmd.assistantkit.core.AssistantDetail
import com.nmd.assistantkit.core.AssistantDialogue
import com.nmd.assistantkit.core.AssistantDialogueTurn
import com.nmd.assistantkit.core.AssistantDictation
import com.nmd.assistantkit.core.AssistantDoubt
import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantFacts
import com.nmd.assistantkit.core.AssistantHabits
import com.nmd.assistantkit.core.AssistantHelpEntry
import com.nmd.assistantkit.core.AssistantHistoryStore
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantItself
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantLesson
import com.nmd.assistantkit.core.AssistantLessonStore
import com.nmd.assistantkit.core.AssistantLessons
import com.nmd.assistantkit.core.AssistantPolicy
import com.nmd.assistantkit.core.AssistantReferences
import com.nmd.assistantkit.core.AssistantReplyResolver
import com.nmd.assistantkit.core.AssistantSkill
import com.nmd.assistantkit.core.AssistantSmallTalk
import com.nmd.assistantkit.core.AssistantStorage
import com.nmd.assistantkit.core.AssistantUnderstanding
import com.nmd.assistantkit.core.AssistantUsageStore
import com.nmd.assistantkit.core.AssistantWhen
import com.nmd.assistantkit.core.ID_CONTACT
import com.nmd.assistantkit.core.ID_HELP_CATALOG
import com.nmd.assistantkit.core.isOffered
import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowRepeating
import com.nmd.assistantkit.flow.AssistantFlowStart
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.items.AssistantCapabilityGroup
import com.nmd.assistantkit.ui.items.AssistantFunctionGroup
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantHeard
import com.nmd.assistantkit.ui.models.AssistantLearnt
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantProgress
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantSheet
import com.nmd.assistantkit.ui.models.AssistantSuggestion
import com.nmd.assistantkit.ui.models.AssistantTone
import com.nmd.assistantkit.ui.models.AssistantUiState
import com.nmd.assistantkit.ui.models.AssistantVoiceStatus
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/** One-off events of the assistant. */
sealed interface AssistantEvent {

    /** Open a screen. The NavHost does the navigating, not the screen. */
    data class Open(val route: Any) : AssistantEvent
}

/**
 * The assistant: understands, asks back, carries out.
 *
 * **What lives here.** The conversation. Which message comes next, which question is open, what a
 * tapped suggestion means. The substance lives next to it: the matching in [AssistantEngine], the
 * immediate actions in the host's jobs, the multi-step ones in its flows.
 *
 * **No Context.** The lookup index ([AssistantIndex]) and the device's properties are determined
 * in the screen and handed in once - what lives here is strings, [UiText] and booleans.
 *
 * **The user stays in the conversation.** A booking is made here, not in a form next door: the
 * operation asks its questions as messages, collects the answers and sends. Only afterwards - and
 * only if the user wants to - does it go into the module.
 *
 * **Nobody is left without help.** When the assistant fails to understand twice in a row, it leads
 * into the help catalogue and, when that does not fit either, to the people to ask. The chain is
 * deliberate: assistant -> catalogue -> human. A call that fails for want of reception takes the
 * same way.
 */
class AssistantViewModel : ViewModel() {

    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<AssistantEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<AssistantEvent> = _events.asSharedFlow()

    /** The lookup index from the screen. */
    private var index = AssistantIndex()

    /** The host app's skills. Read through the host so a test can swap them. */
    private val catalog get() = Assistant.host().catalog

    /** In the demo state everything that needs a backend falls away. */
    private var isDemo = false

    /** Consecutive id of the messages. */
    private var nextId = 0L

    /** The running operation - `null` when none is running. */
    private var flow: AssistantFlow? = null

    /** The sentence it was begun with, and that with its name - see [AssistantLine.Operation.began]. */
    private var sentence = ""
    private var began = ""

    /** The values of the running operation that have been answered already. */
    private val values = mutableMapOf<String, String>()

    /** In which order they were answered - for the step back. */
    private val answered = mutableListOf<String>()

    /** How many of them came with the sentence it was begun with. */
    private var begunWith = 0

    /** The first message of the running operation - see [withoutEarlierSummaries]. */
    private var begunAt = 0L

    /**
     * The values taken back to be answered again - by the step back or a tap on the summary. The
     * choice with a search marks the old one, so whoever only looks needs no second search.
     */
    private val replaced = mutableMapOf<String, String>()

    /** The value that was opened again to be changed: from there "back" leaves it as it was - see [goBack]. */
    private var reopened: String? = null

    /** The open question of the running operation. */
    private var step: AssistantStep? = null

    /** The operation is waiting for the confirmation. */
    private var awaitingConfirm = false

    /** How often nothing was recognised in a row - after that the way leads to the catalogue. */
    private var misses = 0

    /**
     * What the assistant asked back about, until it is answered.
     *
     * Empty for all of a normal conversation: it is filled only when the assistant put a question
     * of its own, and emptied by the next thing that means something on its own (see
     * [AssistantDialogue]).
     */
    private var context = AssistantContext()

    /**
     * The answers that say what was carried out, the newest last: "mach das rückgängig" is about that one, and
     * said once more about the one before.
     */
    private val done = mutableListOf<Long>()

    /** The exact request awaiting an action confirmation, including its parameters. */
    private var pendingRun: PendingRun? = null

    /** @property isGuess It is asked about because the reading was not certain, not for what it does. */
    private class PendingRun(val skill: AssistantSkill, val said: String, val isGuess: Boolean)

    /**
     * What the last sentence asked for besides, in the order said, each with the words about it -
     * see [AssistantUnderstanding.Act.also]. Taken up once the thing before is finished ([goOn]).
     */
    private val waiting = ArrayDeque<Pair<AssistantSkill, String>>()

    /** The index that is learnt already, or being learnt - see [warmUp]. */
    private var warmed: AssistantIndex? = null
    private var warming: Job? = null

    /** The question the person may still answer by a choice - see [learn]. */
    private var choice: Choice? = null

    /** What the last sentence was taken for, on every answer to it - see [onNotMeant]. */
    private var heard: AssistantHeard? = null

    /** The one before, for an operation that is called off at its first question: it was not meant. */
    private var heardBefore: AssistantHeard? = null

    /** What only looks something up and may be called off - see [onStop]. */
    private var looking: CompletableDeferred<Unit>? = null

    /** The search for what may be meant by what is typed so far - see [onInputChange]. */
    private var completing: Job? = null

    /**
     * A sentence whose reading is the person's to decide.
     *
     * @property isAsked whether the assistant asked. Then the choice is an answer and counts at once;
     * a button beside an answer already given may be curiosity (see [AssistantLesson.isSure]).
     * @property isWrong whether it was answered already, and wrongly (see [onNotMeant]): whatever is said next is
     * what was meant.
     */
    private class Choice(val sentence: String, val skills: List<AssistantSkill>, val isAsked: Boolean, val isWrong: Boolean = false)

    /**
     * What meant something only behind the sentence before it: "und für die Nudeln auch". Nothing is learnt from it
     * (see [learn]) - behind the next one the same words are for something else.
     */
    private val borrowed = HashSet<String>()

    /**
     * What earlier choices taught; kept by [lessonStore] where the screen handed one in. Changed
     * in the queue of [AssistantStorage] alone (see [remember]), read from everywhere.
     */
    @Volatile
    private var lessons = AssistantLessons.NONE
    private var lessonStore: AssistantLessonStore? = null

    /** The last change of [lessons], for a sentence that has to be read with it. */
    private var remembering: Job? = null

    /**
     * A line is being read for what it says to the conversation (see [handle]) - a moment too short
     * to be shown, in which nothing else may answer the question it may answer itself.
     */
    private var isReading = false

    /** The prepared operation is on its way to the app - see [confirm]. */
    private var isSending = false

    /** Whether something is at work that a second input would get in the way of. */
    private val isBusy get() = isReading || !_state.value.isInputEnabled

    /** Cursor within the most recently shown result; cleared when a different answer is posted. */
    private var selectedResult: AssistantReplyResolver.Reply.Row? = null

    /**
     * Counts up whenever the conversation is put away or an operation ends (see [reset]). A sentence
     * is read on another thread and the host's calls may take their time; what comes back when the
     * conversation is gone by then is not answered into the new one.
     */
    private var resets = 0

    /** The welcome pane is built once - a rotation does not build it again. */
    private var isStarted = false

    /** Where conversations are kept; handed in by the screen, which has the Context. */
    private var history: AssistantHistoryStore? = null

    /** The messages as they were last put into the history. */
    private var kept: List<AssistantMessage> = emptyList()

    /** How many conversations the list asks for; more as soon as its end is reached. */
    private var historyMost = HISTORY_PAGE

    /**
     * Where the work of each turn is counted, for whoever maintains the app.
     *
     * Optional on purpose: a host that does not want the log hands none in, and then nothing is
     * measured and nothing is written. Counts only - no text ever goes in here (see
     * [com.nmd.assistantkit.core.AssistantTurnUsage]).
     */
    private var usage: AssistantUsageStore? = null

    /**
     * Which conversation this is: in the history, and for the turns that are counted.
     *
     * The moment something is first said in it; `0` before. One that is opened from the history keeps
     * its own, so that what is said next is added to it.
     */
    private var conversationId = 0L

    /**
     * Takes the lookup index and the device's properties.
     *
     * The call is guarded against repetition: after a rotation the screen's `LaunchedEffect` is a
     * new one while the ViewModel is the same. Without the guard the conversation would start over
     * every time the device is tilted.
     *
     * @param canSpeak Whether the device has speech recognition.
     * @param history Where conversations live. It needs a Context, so the screen builds it and hands
     * it in - the ViewModel keeps none.
     * @param usage Where the work of each turn is counted. The same arrangement as the history, and
     * optional: without it nothing is measured.
     * @param lessons Where the person's own choices are remembered. Optional as well: without it
     * they are forgotten with the screen.
     */
    fun start(
        index: AssistantIndex,
        canSpeak: Boolean,
        history: AssistantHistoryStore,
        usage: AssistantUsageStore? = null,
        lessons: AssistantLessonStore? = null
    ) {
        this.index = index
        this.isDemo = Assistant.host().isRestricted()
        this.history = history
        this.usage = usage
        this.lessonStore = lessons
        Assistant.readIcons()

        _state.update {
            it.copy(
                canSpeak = canSpeak,
                userName = Assistant.host().userFirstName()?.trim().orEmpty()
            )
        }

        warmUp(index)
        if (isStarted || !index.isReady) return
        isStarted = true

        _state.update { it.copy(starters = starterSuggestions()) }
        updateHistory()
        if (lessons != null) remember { lessons.read() }

        // Kept as it goes on, not when it is put away: an app the system closes says no goodbye.
        viewModelScope.launch {
            state.map { it.messages }.distinctUntilChanged().collectLatest {
                delay(KEEP_MILLIS.milliseconds)
                keepCurrent()
            }
        }

        // While this conversation is still empty, a conversation left behind - now or a moment
        // later - is taken up (see AssistantLeftConversation.left).
        viewModelScope.launch {
            AssistantLeftConversation.left.collect { left ->
                if (left != null && _state.value.messages.isEmpty()) resumeLeftConversation()
            }
        }
    }

    /**
     * The models learn while the welcome pane is read and the first sentence is typed or spoken, instead of
     * after it. A moment later, so that the screen has moved in by then.
     *
     * Every index anew: the screen brings another one when it comes back, is turned or speaks another language.
     */
    private fun warmUp(index: AssistantIndex) {
        if (!index.isReady || index === warmed) return
        warmed = index
        warming?.cancel()
        warming = viewModelScope.launch(Dispatchers.Default) {
            delay(WARM_UP_MILLIS.milliseconds)
            index.warmUp()
        }
    }

    /**
     * Takes up the conversation the assistant was left in - see [AssistantLeftConversation].
     *
     * Fresh enough, it comes back as it was: the lines, the subject a follow-up refers to, the
     * buttons that only open or show something. Older, it stays where [onCleared] already put it -
     * in the history.
     */
    private fun resumeLeftConversation() {
        val left = AssistantLeftConversation.take() ?: return
        if (System.currentTimeMillis() - left.at > RESUME_WINDOW_MILLIS) return

        context = left.context
        conversationId = left.conversationId
        kept = left.messages
        updateHistory()
        nextId = left.messages.maxOfOrNull { it.id + 1 } ?: nextId
        done.clear()
        done += left.done
        _state.update { it.copy(messages = left.messages, topic = left.topic) }
    }

    /**
     * The screen goes away with the conversation still on it.
     *
     * "Gibt es Neuigkeiten?" - "Öffnen" leads to the news place, and the frame of the four places
     * takes everything above itself off. The conversation is in the history then, and kept aside
     * besides, so the next visit can carry on.
     *
     * A running operation is not kept: its values and its next question belong to a moment that
     * has passed, and the history holds what was said in it.
     */
    override fun onCleared() {
        val messages = _state.value.messages
        if (messages.none { it.role == AssistantRole.USER }) return

        keepCurrent()
        if (flow != null) return

        // A question that was waiting for its "Ja" is taken off together with the sentence that
        // raised it: half an hour later nobody is asked to confirm a clocking-in, and a question
        // without its buttons would only stand there. Everything before it comes back.
        val left = if (awaitingConfirm) {
            messages.take(messages.indexOfLast { it.role == AssistantRole.USER }.coerceAtLeast(0))
        } else {
            messages
        }
        if (left.none { it.role == AssistantRole.USER }) return

        AssistantLeftConversation.keep(
            AssistantLeftConversation.Left(
                messages = left.map { message ->
                    message.copy(chips = message.chips.filter { it.action.isHarmless })
                },
                context = context.cleared(),
                conversationId = conversationId,
                topic = _state.value.topic,
                at = System.currentTimeMillis(),
                done = done.toList()
            )
        )
    }

    // ------------------------------------------------------------------- history and panes

    /**
     * Puts the running conversation away and starts a fresh one.
     *
     * **Why storing and clearing are one step.** "New conversation" that silently dropped what was
     * on screen would be a delete button wearing a friendly label. Everything the user said is kept
     * and reachable again from the history; what goes away is only what is in front of them.
     */
    fun onRestartClick() {
        keepCurrent()
        reset()
        waiting.clear()
        misses = 0
        done.clear()
        context = context.forgotten()
        conversationId = 0L
        _state.update {
            it.copy(
                messages = emptyList(),
                input = "",
                completions = emptyList(),
                detail = null,
                picker = null,
                pickerTitle = null,
                pickerSelected = null,
                datePicker = false,
                timePicker = false,
                sheet = null,
                exampleSeed = it.exampleSeed + 1
            )
        }
        updateHistory()
    }

    /**
     * The back gesture, one step at a time.
     *
     * **Why the assistant does not simply close.** Tapping a suggestion looks like going one level
     * deeper: the tiles give way to a conversation, and a running operation even counts its steps
     * ("Schritt 3 von 7"). A back press that jumped straight out of all of that would throw away
     * what the user was in the middle of - and it would land them two screens further out than
     * they came from, which reads as the app losing its place.
     *
     * While an operation is being sent the press does nothing; it is a matter of a moment. Otherwise it
     * unwinds in the order the user built it up:
     * 1. a running operation is cancelled - the conversation stays,
     * 2. a conversation goes into the history and the suggestions come back,
     * 3. only then does the assistant close.
     *
     * Nothing is lost on the way: step 2 archives, so the conversation is one tap away in the
     * history. The sheets are not in this list - each one closes its own back press (see
     * [com.nmd.assistantkit.ui.AssistantBottomSheet]).
     *
     * @return `true` when the press was used up here. `false` means: nothing left to unwind, the
     * caller may leave the screen.
     */
    fun onBackRequest(): Boolean {
        // What is on its way is no longer to be called off: "cancelled" would stand under what was written.
        if (isSending) return true

        if (flow != null || step != null || awaitingConfirm) {
            cancel()
            return true
        }

        if (_state.value.messages.isNotEmpty()) {
            onRestartClick()
            return true
        }

        return false
    }

    /** Opens the list of conversations, from the top and without the last search. */
    fun onHistoryClick() =
        _state.update { it.copy(sheet = AssistantSheet.HISTORY, historyQuery = "", historyFound = null) }

    /** What the list is searched for. */
    fun onHistorySearch(query: String) {
        historyMost = HISTORY_PAGE
        _state.update {
            it.copy(historyQuery = query, historyFound = it.historyFound.takeIf { query.isNotBlank() })
        }
        updateHistory()
    }

    /** The end of the list is on screen: the next ones, if there are any. */
    fun onHistoryEnd() {
        val shown = _state.value.let { it.historyFound ?: it.history }
        if (shown.size < historyMost) return
        historyMost += HISTORY_PAGE
        updateHistory()
    }

    /** The chosen category in the function list. */
    fun onFilterSelected(key: String?) = _state.update { it.copy(functionFilter = key) }

    /**
     * The whole catalogue, filed by subject.
     *
     * **Why by subject and not by what it does.** Somebody looking for the holiday request is
     * thinking "holiday" - not "is this carried out for me or merely opened". The skills therefore
     * group by their [AssistantSkill.categoryRes]; whatever carries none lands in one unnamed block
     * at the end, so a catalogue that has not sorted itself out yet still shows everything.
     *
     * The order of the categories is the order of the catalogue, not alphabetical: the catalogue is
     * already sorted by how often things are needed, and an alphabet would throw that away.
     */
    fun functionGroups(): List<AssistantFunctionGroup> {
        val available = catalog.skills.filter { it.isOffered(isDemo) }

        return available
            .groupBy { it.categoryRes }
            .map { (categoryRes, skills) ->
                AssistantFunctionGroup(
                    key = categoryRes?.toString() ?: CATEGORY_OTHER,
                    title = categoryRes?.let { UiText.StringResource(it) }
                        ?: UiText.StringResource(R.string.assistant_category_other),
                    entries = skills.map(::suggestionOf)
                )
            }
            .sortedBy { it.key == CATEGORY_OTHER }
    }

    /**
     * A couple of sentences to tap.
     *
     * **Why they are their own strings.** They used to be the skills' titles, and a title is a
     * label: "Resturlaub" is what the entry in the function list is called, not something anybody
     * would type. Under a heading that says "for example, ask" a single noun is not an example of
     * a question - it is the same list again, one section higher. Each skill that is worth asking
     * about therefore brings a sentence of its own along.
     *
     * Two of them, because the block is an invitation and not a menu.
     *
     * **Why they change.** The block says "for example", and an example that is the same two
     * sentences every single time stops being an example: after the third visit it reads as the
     * only two things the assistant understands. So each new conversation draws two others - the
     * catalogue holds far more than two, and the point of the block is to show that.
     *
     * @param seed Which two. It comes from the state and only changes when a conversation starts,
     * so the pair stays put while the pane is on screen instead of shuffling under the thumb.
     */
    fun exampleQuestions(seed: Int): List<AssistantSuggestion> =
        catalog.skills
            .filter { it.isOffered(isDemo) }
            .mapNotNull { skill ->
                skill.exampleRes?.let { example ->
                    suggestionOf(skill).copy(title = UiText.StringResource(example))
                }
            }
            .shuffled(Random(seed))
            .take(EXAMPLE_COUNT)

    /** The welcome pane came into view - draw other examples than last time, and what is usual by now. */
    fun onWelcomeShown() {
        _state.update { it.copy(exampleSeed = it.exampleSeed + 1) }
        updateHistory()
    }

    /** Asks once more what this person usually asks at this time. */
    fun onUsualClick(before: AssistantConversation) {
        before.question?.let(::handle)
    }

    /** Opens the long form of what the assistant can do. */
    fun onCapabilitiesClick() = _state.update { it.copy(sheet = AssistantSheet.CAPABILITIES) }

    /** Opens how the assistant works. */
    fun onHelpClick() = _state.update { it.copy(sheet = AssistantSheet.HELP) }

    /** Closes whichever of the assistant's own panes is open. */
    fun onSheetDismiss() {
        historyMost = HISTORY_PAGE
        _state.update { it.copy(sheet = null) }
    }

    /**
     * Puts a stored conversation back on screen, to be read and to go on with.
     *
     * It comes back as it was, **without its buttons**. A button from yesterday would offer to carry
     * out today what was decided then, and the operation behind it has long since ended. Whoever
     * wants it again asks again - one tap on the input field away. What is said next is added to it.
     */
    fun onHistoryOpen(id: Long) {
        val stored = stored(id) ?: return

        keepCurrent()
        reset()
        waiting.clear()
        misses = 0
        context = context.forgotten()
        conversationId = stored.id

        val lines = stored.lines.map { it.copy(id = nextId++) }
        // Nothing new yet: to look at a conversation does not move it to the top.
        kept = lines

        // **It goes on where it stopped.** A transcript that could only be read made "Und letzte
        // Woche?" after it a sentence about nothing. The subject it ended on is offered again,
        // so a follow-up refers to it - exactly as before the conversation was put away.
        val topic = stored.topicId?.let { catalog.byId(it) }?.takeIf { it.isOffered(isDemo) }
        if (topic != null) context = AssistantContext().about(topic, stored.topicQuery)

        _state.update {
            it.copy(
                messages = lines,
                topic = topic?.let { skill -> UiText.StringResource(skill.titleRes) },
                input = "",
                completions = emptyList(),
                detail = null,
                picker = null,
                pickerTitle = null,
                pickerSelected = null,
                datePicker = false,
                timePicker = false,
                sheet = null
            )
        }
        updateHistory()
    }

    private fun stored(id: Long): AssistantConversation? =
        _state.value.let { it.history + it.historyFound.orEmpty() }.firstOrNull { it.id == id }

    /**
     * Asks a stored question once more, as a new conversation with today's answer.
     *
     * What is looked up in the history is mostly a question asked every week - the overtime, the
     * remaining leave. Reading yesterday's figure again answers the wrong day.
     */
    fun onHistoryAskAgain(id: Long) {
        val question = stored(id)?.question ?: return
        onRestartClick()
        handle(question)
    }

    /** Removes one conversation from the history. */
    fun onHistoryDelete(id: Long) {
        val taught = lessonStore
        val index = index
        updateHistory { store, running ->
            store.remove(id)
            // The last one gone is a history cleared, conversation by conversation - whether the
            // screen is still there to see it or not.
            if (store.count(except = running) == 0) {
                lessons = forgotten(taught)
                showLessons(index)
            }
        }
    }

    /**
     * Removes the whole history, and with it what was learnt from it: a lesson holds the sentence
     * it came from, and whoever clears the history wants none of them kept.
     *
     * The running conversation is left alone: it is what the user is looking at, and clearing what
     * is on screen is what "new conversation" is for.
     */
    fun onHistoryClear() {
        updateHistory { store, running -> store.clear(except = running) }
        forgetLessons()
    }

    /** What there is of the history to be shown. */
    private class Kept(val newest: List<AssistantConversation>, val count: Int, val found: List<AssistantConversation>?, val usual: List<AssistantConversation>)

    /**
     * Changes what is kept and shows what is there afterwards - away from the main thread, in the
     * order asked for (see [AssistantStorage]).
     *
     * The change itself does not hang on this screen. Only showing it does.
     *
     * @param change is given the conversation on screen, which is kept but not shown in the list.
     */
    private fun updateHistory(change: (AssistantHistoryStore, Long) -> Unit = { _, _ -> }) {
        val store = history ?: return
        val running = conversationId
        val most = historyMost
        val query = _state.value.historyQuery
        val now = LocalDateTime.now(Assistant.clock())
        val small = index.stopWords
        val changed = AssistantStorage.start {
            change(store, running)
            val since = now.minus(AssistantHabits.AGO).atZone(Assistant.clock().zone).toInstant().toEpochMilli()
            Kept(
                newest = store.newest(most, except = running),
                count = store.count(except = running),
                found = if (query.isBlank()) null else store.newest(most, except = running, query = query),
                usual = AssistantHabits.of(store.begun(since), now, small)
            )
        }
        viewModelScope.launch {
            val kept = changed.await()
            _state.update {
                it.copy(
                    history = kept.newest,
                    historyCount = kept.count,
                    // Typed on meanwhile: what belongs to the longer word is on its way.
                    historyFound = if (it.historyQuery == query) kept.found else it.historyFound,
                    // What was about something the app has no longer would only not be understood.
                    usual = kept.usual.filter { before -> before.topicId?.let { id -> catalog.byId(id)?.isOffered(isDemo) == true } != false }
                )
            }
        }
    }

    /** Changes what was learnt from choices - one change after the other, so that none is lost. */
    private fun remember(change: (AssistantLessons) -> AssistantLessons) {
        val index = index
        remembering = AssistantStorage.start {
            lessons = change(lessons)
            showLessons(index)
        }
    }

    /**
     * What was learnt, as the pane shows it. What no longer has a capability behind it is left out - by [index], and
     * not by the host: this runs beside the main thread, the only one a host is asked on.
     */
    private fun showLessons(index: AssistantIndex) {
        val skills = index.skills.associate { it.skill.id to it.skill }
        val learnt = lessons.toList().filter { it.isSure }.mapNotNull { lesson ->
            skills[lesson.skillId]?.let { AssistantLearnt(lesson, UiText.StringResource(it.titleRes), it.icon) }
        }
        _state.update { it.copy(learnt = learnt) }
    }

    /** Opens what was learnt from the person's own choices. */
    fun onLearntClick() = _state.update { it.copy(sheet = AssistantSheet.LEARNT) }

    /** Forgets what one sentence means. */
    fun onLearntForget(lesson: AssistantLesson) {
        val store = lessonStore
        remember { known ->
            store?.remove(lesson)
            known.without(lesson)
        }
    }

    /** Forgets everything that was learnt. */
    fun onLearntForgetAll() = forgetLessons()

    private fun forgetLessons() {
        val store = lessonStore
        remember { forgotten(store) }
    }

    private fun forgotten(store: AssistantLessonStore?): AssistantLessons {
        store?.clear()
        return AssistantLessons.NONE
    }

    /** Puts what is on screen into the history - if anything was said since the last time. */
    private fun keepCurrent() {
        val store = history ?: return
        val messages = _state.value.messages
        val firstUser = messages.firstOrNull { it.role == AssistantRole.USER } ?: return
        if (messages == kept) return
        kept = messages
        val conversation = AssistantConversation(
            id = conversationId,
            title = firstUser.text,
            lines = messages,
            // The subject the conversation began with - the one its title asks about.
            icon = messages.firstOrNull { it.role == AssistantRole.BOT && it.icon != null }?.icon
                ?: context.topic?.icon,
            topicId = context.topic?.id,
            topicQuery = context.query,
            changedAt = System.currentTimeMillis()
        )
        AssistantStorage.start { store.keep(conversation) }
    }

    /** The text in the input field, and beside it what may be meant by it. */
    fun onInputChange(value: String) {
        val isEmpty = value.isBlank()
        _state.update { it.copy(input = value, completions = if (isEmpty) emptyList() else it.completions) }
        completing?.cancel()
        if (isEmpty) return
        completing = viewModelScope.launch {
            // Nobody reads while they type; the next letter is often there before the answer to this one.
            delay(COMPLETE_MILLIS.milliseconds)
            val offers = completionsOf(value)
            _state.update { if (it.input == value) it.copy(completions = offers) else it }
        }
    }

    /** What may be meant by [typed]: an answer to the open question, or something to ask for. */
    private suspend fun completionsOf(typed: String): List<AssistantChip> {
        if (awaitingConfirm || !_state.value.isInputEnabled) return emptyList()
        val index = index
        val open = step
        if (open != null) {
            val options = open.options.filter { it.label is UiText.DynamicString }
            val fitting = withContext(Dispatchers.Default) {
                AssistantCompletion.of(typed, options.map { (it.label as UiText.DynamicString).value })
            }
            return fitting.map { options[it] }
                .map { AssistantChip(CHIP_COMPLETION + it.value, it.label, AssistantChipAction.Answer(it.value, it.label), context.topic?.icon) }
        }
        val asked = _state.value.history.mapNotNull { it.question }
        val isOffered = offeredSnapshot()
        val offers = withContext(Dispatchers.Default) { AssistantCompletion.of(typed, asked, index, isOffered) }
        return offers.map { offer ->
            AssistantChip(
                id = CHIP_COMPLETION + offer.text,
                label = UiText.DynamicString(offer.text),
                action = offer.skill?.takeIf { offer.isName }?.let { AssistantChipAction.StartSkill(it.id) }
                    ?: AssistantChipAction.Ask(offer.text),
                icon = offer.skill?.icon
            )
        }
    }

    /** One of the [AssistantUiState.completions]: what was typed so far is done with. */
    fun onCompletionClick(chip: AssistantChip) {
        if (isBusy) return
        clearInput()
        val action = chip.action
        val open = step
        if (action is AssistantChipAction.Answer) {
            // Only what the open question offers: a day is no answer to "which list?".
            if (open == null || open.options.none { it.value == action.value }) return
            addUser(action.label)
            applyTapped(open, action.value)
        } else {
            dispatchChip(chip, echo = true)
        }
    }

    private fun clearInput() {
        dropCompletions()
        _state.update { it.copy(input = "") }
    }

    /**
     * Takes away what is offered for the text in the field, and lets nothing more come in for it. It was
     * worked out for one question, and would answer the next one with a value of the last.
     */
    private fun dropCompletions() {
        completing?.cancel()
        _state.update { it.copy(completions = emptyList()) }
    }

    /** Puts a sentence said before back into the field, to be changed. */
    fun onMessageEdit(text: String) {
        dropCompletions()
        _state.update { it.copy(input = text, inputFocus = it.inputFocus + 1) }
    }

    /** Sends a sentence said before once more. */
    fun onMessageSendAgain(text: String) = handle(text)

    /** Send whatever stands in the input field. */
    fun onSend() {
        val text = _state.value.input.trim()
        if (text.isBlank() || isBusy) return

        clearInput()
        handle(text)
    }

    /** Whether the running dictation is sent as soon as it is complete - see [onListenClose]. */
    private var sendsDictation = false

    /** Speech input has started. What stands in the field stays; the dictation joins on to it. */
    fun onListenStart() = _state.update {
        it.copy(
            isListening = true,
            transcript = "",
            isDictationClosing = false,
            completions = emptyList(),
            voice = AssistantVoiceStatus.LISTENING,
            voiceLevel = 0f
        )
    }

    /** How loud it is right now - the waveform runs on this. */
    fun onVoiceLevel(level: Float) = _state.update { it.copy(voiceLevel = level) }

    /** What has been understood so far, while it is still being said. */
    fun onTranscript(text: String) = _state.update { it.copy(transcript = text) }

    /**
     * The person is done speaking. The last words are still on their way - [onListenDone] brings
     * them, and only then is the dictation taken over.
     *
     * @param send whether it is to be sent as it is, or put into the field to be read first.
     */
    fun onListenClose(send: Boolean) {
        sendsDictation = send
        _state.update { it.copy(isDictationClosing = true, voiceLevel = 0f) }
    }

    /**
     * The dictation is over, and this is all of it.
     *
     * It joins what was typed before, in the field, as if it had been typed as well: a misheard
     * word is put right there with a tap instead of saying the whole sentence again. Sent at once
     * only when the person asked for that; a dictation that ended by itself never is.
     */
    fun onListenDone(text: String) {
        val send = sendsDictation
        _state.update { it.copy(input = AssistantDictation.join(it.input, text)) }
        onListenCancel()
        if (send) onSend()
    }

    /**
     * Nothing usable came of it.
     *
     * The row stays where it is and says so. Closing it instead would leave a tap on the microphone
     * looking like a button that does nothing at all.
     */
    fun onListenFailed() = _state.update {
        it.copy(
            isListening = true,
            transcript = "",
            isDictationClosing = false,
            voice = AssistantVoiceStatus.FAILED,
            voiceLevel = 0f
        )
    }

    /**
     * The microphone permission was refused.
     *
     * The row opens for it: the refusal comes before [onListenStart], and without this the tap on
     * the microphone ended in nothing at all.
     */
    fun onListenDenied() = _state.update {
        it.copy(
            isListening = true,
            transcript = "",
            voice = AssistantVoiceStatus.DENIED,
            voiceLevel = 0f
        )
    }

    /** Dropped. Nothing of it is kept; what was typed before still stands in the field. */
    fun onListenCancel() {
        sendsDictation = false
        _state.update {
            it.copy(
                isListening = false,
                transcript = "",
                isDictationClosing = false,
                voice = AssistantVoiceStatus.LISTENING,
                voiceLevel = 0f
            )
        }
    }

    /**
     * The screen is going away while somebody is speaking - turned, or left for another app. The
     * microphone goes with it, and what was understood by then is kept in the field.
     */
    fun onListenInterrupted() {
        if (!_state.value.isListening) return
        sendsDictation = false
        onListenDone(_state.value.transcript)
    }

    /** A suggestion from the welcome pane. */
    fun onSuggestionClick(suggestion: AssistantSuggestion) {
        // Like the input and the chips: a second tap while the first is still being carried out
        // would run the same action twice.
        if (isBusy) return
        val skill = catalog.byId(suggestion.skillId) ?: return

        if (skill.ability == AssistantAbility.OPEN) {
            open(skill.id)
            return
        }

        // What stood there, not what the skill is called: a whole question comes out of the example
        // block, and it should appear in the conversation that way too. In the function list the
        // two are the same thing anyway.
        addUser(suggestion.title)
        // And what stood there is also what the skill reads: "Reicht mein Urlaub vom 21.12. bis
        // 31.12.?" carries its period, and answering it with "which period?" was the example
        // contradicting itself.
        viewModelScope.launch { act(skill, spokenText = suggestion.query) }
    }

    /** A tapped suggestion. */
    fun onChipClick(chip: AssistantChip) = dispatchChip(chip, echo = true)

    private fun dispatchChip(chip: AssistantChip, echo: Boolean) {
        if (isBusy) return
        // A button of an earlier step stays on screen in the conversation above. Tapped, it used
        // to do nothing at all - or, for an answer, to answer the question that stands **now**
        // with a value meant for another one. It now says so and does nothing.
        if (chip.action.isStepBound && !isOnCurrentStep(chip)) {
            postStaleStepHint()
            return
        }
        when (val action = chip.action) {
            is AssistantChipAction.Ask -> handle(action.query)

            is AssistantChipAction.Answer -> {
                val current = step ?: return
                if (echo) addUser(action.label)
                applyTapped(current, action.value)
            }

            is AssistantChipAction.OpenSkill -> open(action.skillId)

            is AssistantChipAction.LocateSkill -> {
                val origin = _state.value.messages.lastOrNull { message ->
                    message.chips.any { it === chip }
                }
                if (echo) addUser(chip.label)
                showLocation(action.skillId, origin)
            }

            is AssistantChipAction.ShowDetail -> {
                val selection = selectedResult?.takeIf { it.detail === action.detail }
                val origin = _state.value.messages.lastOrNull { message ->
                    message.preview === action.detail ||
                        message.chips.any { (it.action as? AssistantChipAction.ShowDetail)?.detail === action.detail }
                }
                val originContext = origin?.conversationContext ?: context.forgotten()
                if (flow == null && !awaitingConfirm) context = originContext
                // Only the sheet. A message with the sheet's title and the same button again stood
                // under the answer after every tap - the answer it came from keeps its button.
                _state.update { it.copy(detail = action.detail) }
                selectedResult = selection
            }

            is AssistantChipAction.OpenTarget -> viewModelScope.launch {
                _events.emit(AssistantEvent.Open(action.route))
            }

            is AssistantChipAction.StartSkill ->
                catalog.byId(action.skillId)?.let { skill ->
                    if (!skill.isOffered(isDemo)) return
                    val chosen = choice?.takeIf { asked -> asked.skills.any { it.id == skill.id } }
                    if (chosen != null) learn(chosen.sentence, skill) { chosen.isAsked }
                    // A tapped opener leads straight there. The follow-up question "shall I open
                    // that?" is only in order for free text, where the assistant has guessed -
                    // whoever taps the suggestion has already chosen.
                    if (skill.ability == AssistantAbility.OPEN) {
                        open(skill.id)
                        return
                    }

                    val said = context
                    waiting.clear()
                    if (echo) addUser(UiText.StringResource(skill.titleRes))
                    viewModelScope.launch {
                        val request = when {
                            said.pending.any { it.id == skill.id } -> said.query
                            chosen != null -> chosen.sentence
                            said.isRepairing -> completedRequest(said, skill) ?: return@launch
                            else -> ""
                        }
                        act(skill, spokenText = request)
                    }
                }

            is AssistantChipAction.RunSkill ->
                catalog.byId(action.skillId)?.let { skill ->
                    val pending = pendingRun?.takeIf { it.skill.id == skill.id } ?: return
                    if (!skill.isOffered(isDemo)) return
                    pendingRun = null
                    if (echo) addUser(UiText.StringResource(R.string.assistant_action_do))
                    viewModelScope.launch { runConfirmed(pending) }
                }

            is AssistantChipAction.ShowHelp -> showHelp(action.helpIndex, echo)

            is AssistantChipAction.ModuleHelp -> showModuleHelp(action.skillId, echo)

            is AssistantChipAction.Undo -> {
                if (echo) addUser(chip.label)
                undo(action)
            }

            is AssistantChipAction.OpenSheet -> when (action.sheet) {
                AssistantSheet.CAPABILITIES -> onCapabilitiesClick()
                AssistantSheet.HISTORY -> onHistoryClick()
                AssistantSheet.HELP -> onHelpClick()
                AssistantSheet.LEARNT -> onLearntClick()
            }

            AssistantChipAction.TellJoke -> {
                if (echo) addUser(chip.label)
                answerSocially(AssistantItself.Topic.JOKE)
            }

            AssistantChipAction.OpenPicker -> _state.update {
                it.copy(
                    picker = step?.options.orEmpty(),
                    pickerTitle = step?.question,
                    pickerSelected = step?.slot?.let(replaced::get)
                )
            }

            AssistantChipAction.OpenDatePicker -> _state.update { it.copy(datePicker = true) }

            AssistantChipAction.OpenTimePicker -> _state.update { it.copy(timePicker = true) }

            AssistantChipAction.Back -> goBack()

            AssistantChipAction.Confirm -> confirm()

            AssistantChipAction.Cancel -> cancel()
        }
    }

    /**
     * The assistant's latest answer - the one the open step stands on. The hint about a stale
     * button ([postStaleStepHint]) does not count: posted in between, it would otherwise take the
     * step's buttons and the typed reply away from the question that is still open.
     */
    private fun currentAnswer(): AssistantMessage? =
        _state.value.messages.lastOrNull { message ->
            message.role == AssistantRole.BOT &&
                    (message.text as? UiText.StringResource)?.resId != R.string.assistant_stale_step
        }

    /** Whether [chip] belongs to the step that is open now - see [currentAnswer]. */
    private fun isOnCurrentStep(chip: AssistantChip): Boolean {
        val current = currentAnswer() ?: return false
        return current.chips.any { it === chip } ||
                current.summaryConfirm === chip || current.summaryCancel === chip
    }

    /** Says that a button of an earlier step no longer counts - without buttons of its own. */
    private fun postStaleStepHint() {
        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = UiText.StringResource(R.string.assistant_stale_step)
            )
        )
    }

    /**
     * A line of the summary was tapped.
     *
     * The value is discarded and **only this one** question asked again. Afterwards the summary
     * stands there again - every other value stays. Whoever mistyped one digit does not answer
     * seven questions a second time.
     */
    fun onSummaryRowClick(slot: String) {
        // While the operation is being sent its values are no longer to be changed.
        if (isBusy) return
        val running = flow ?: return postStaleStepHint()

        // Nobody has to ask for a value to show it. One that cannot be asked about stays as it is.
        val rest = values - slot
        val question = running.stepFor(slot, rest) ?: running.next(rest) ?: return
        values.remove(slot)?.let { replaced[slot] = it }
        answered.remove(slot)
        awaitingConfirm = false
        reopened = slot
        ask(question)
    }

    /** An entry from the choice with a search. */
    fun onPickerSelect(value: String, label: String) {
        val current = step ?: return
        _state.update { it.copy(picker = null, pickerTitle = null, pickerSelected = null) }
        addUser(UiText.DynamicString(label))
        applyTapped(current, value)
    }

    /** The choice was closed without choosing anything. */
    fun onPickerDismiss() = _state.update {
        it.copy(picker = null, pickerTitle = null, pickerSelected = null)
    }

    /** A date from the date picker, already as `yyyy-MM-dd`. */
    fun onDatePicked(isoDate: String, label: String) {
        val current = step ?: return
        _state.update { it.copy(datePicker = false) }
        addUser(UiText.DynamicString(label))
        applyTapped(current, isoDate)
    }

    /** A time from the time picker, already as `HH:mm`. */
    fun onTimePicked(time: String) {
        val current = step ?: return
        _state.update { it.copy(timePicker = false) }
        addUser(UiText.DynamicString(time))
        applyAnswer(current, time)
    }

    /**
     * Takes over an answer that was tapped or picked. It moves what belongs to it as a typed one does: the
     * day of "every Monday" - see [AssistantFlowRepeating].
     */
    private fun applyTapped(current: AssistantStep, value: String) {
        val running = flow ?: return
        val given = values.toMap()
        if (given.isEmpty() || current.kind != AssistantSlotKind.DATE && current.kind != AssistantSlotKind.CHOICE) return applyAnswer(current, value)
        isReading = true
        viewModelScope.launch {
            val following = try {
                withContext(Dispatchers.Default) { AssistantFlowRepeating(running, given, Assistant.today()).following(mapOf(current.slot to value)) }
            } finally {
                isReading = false
            }
            // Called off meanwhile.
            if (flow !== running || step !== current) return@launch
            applyAnswer(current, value, following.changes.associate { (step, value) -> step.slot to value }, following.again)
        }
    }

    /** The picker was cancelled. */
    fun onPickerDialogDismiss() = _state.update {
        it.copy(datePicker = false, timePicker = false)
    }

    /** Start the conversation over. */
    // ------------------------------------------------------------------- running the conversation

    /**
     * Something the user entered - typed, spoken, or tapped as a suggestion.
     *
     * What it says to the conversation is read on [Dispatchers.Default] and decided here (see
     * [AssistantLine]). Put away or called off in between, the line is answered no more.
     */
    private fun handle(text: String) {
        if (isBusy) return
        addUser(UiText.DynamicString(text))

        isReading = true
        viewModelScope.launch {
            val before = resets
            val last = currentAnswer()
            val line = try {
                read(text, last)
            } finally {
                isReading = false
            }
            if (before == resets) answer(text, line, last)
        }
    }

    private suspend fun read(text: String, last: AssistantMessage?): AssistantLine {
        val selection = selectedResult
        val index = index
        val operation = flow?.takeIf { step != null || awaitingConfirm }?.let {
            AssistantLine.Operation(it, step, values.toMap(), answered.toList(), began, sentence)
        }
        val isOffered = offeredSnapshot()
        val done = newestDone()?.conversationContext?.topic
        return withContext(Dispatchers.Default) {
            AssistantLine.read(text, last, selection, operation, index, isOffered, done = done)
        }
    }

    private suspend fun answer(text: String, line: AssistantLine, last: AssistantMessage?) {
        val current = step
        val pending = pendingRun

        when {
            (current != null || awaitingConfirm) && line.cancels -> cancel()
            // Nothing is done yet: it is the last answer that is meant, or all of it.
            (current != null || awaitingConfirm) && line.undoes ->
                if (reopened != null || answered.size > begunWith) goBack() else cancel()

            (current != null || awaitingConfirm) && line.goesBack -> goBack()
            (current != null || awaitingConfirm) && line.aside != null -> aside(line.aside, text, current)
            line.repeats && replyToMessage(line.reply, last) -> Unit
            (current != null || awaitingConfirm) && !line.confirms && line.request != null -> besides(line.request, current)
            current != null -> applyInput(current, line)
            awaitingConfirm -> confirmFromText(line)
            pending != null && line.confirms -> {
                pendingRun = null
                runConfirmed(pending)
            }

            (pending != null || context.isWaiting) && line.cancels -> cancel()
            undoFromText(line, last) -> Unit
            replyToMessage(line.reply, last) -> Unit
            else -> understand(text)
        }
    }

    /** Answers what needs no skill in the middle of an operation, and asks its question once more. */
    private suspend fun aside(aside: AssistantLine.Aside, said: String, current: AssistantStep?) {
        val before = resets
        // The time of a breath, as for any other answer.
        think(UiText.StringResource(R.string.assistant_thinking))
        delay(THINKING_MILLIS.milliseconds)
        stopThinking()
        if (before != resets) return
        when (val topic = aside.itself.singleOrNull()?.takeIf { it.isSocial }) {
            null -> {
                aside.fact?.let { post(AssistantFactReply.message(nextId++, said, it, index.language, Assistant.clock())) }
                aside.itself.forEach { post(AssistantItselfReply.message(nextId++, it, _state.value.canSpeak, isInOperation = true)) }
            }

            // "Halt den Mund", "Ich muss los": nobody wants the next question then. And whoever does not want to live
            // any more is not asked for a time.
            AssistantItself.Topic.QUIET, AssistantItself.Topic.BYE, AssistantItself.Topic.NEED -> return leave(topic)
            else -> answerSocially(topic)
        }
        if (current != null) ask(current) else askConfirmation()
    }

    /**
     * Something else that is asked for in the middle of an operation (see [AssistantLine.Place]). Where
     * the operation goes on it asks its question once more; nothing of it is lost.
     */
    private suspend fun besides(request: AssistantLine.Request, current: AssistantStep?) {
        val before = resets
        val topic = _state.value.topic
        when (request.place) {
            AssistantLine.Place.ASIDE -> act(request.skill, spokenText = request.said)

            AssistantLine.Place.AFTER -> {
                waiting.addLast(request.skill to request.said)
                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = UiText.StringResource(R.string.assistant_afterwards),
                        icon = request.skill.icon
                    )
                )
            }

            AssistantLine.Place.INSTEAD -> {
                reset()
                context = context.forgotten()
                heard = AssistantHeard(request.said, request.skill.id)
                return act(request.skill, spokenText = request.said)
            }

            AssistantLine.Place.SAME -> {
                val running = flow ?: return
                val carried = withContext(Dispatchers.Default) { carried(running, values.toMap(), answered.toList()) }
                reset()
                context = context.about(request.skill, request.said)
                return startFlow(request.skill, request.said, carried)
            }
        }
        if (before != resets) return
        _state.update { it.copy(topic = topic) }
        if (current != null) ask(current) else askConfirmation()
    }

    /** The answers given so far by the kind of their question, for another operation that asks the same. */
    private fun carried(running: AssistantFlow, values: Map<String, String>, answered: List<String>): List<Pair<AssistantSlotKind, String>> =
        answered.mapNotNull { slot ->
            running.stepFor(slot, values)?.let { it.kind to values.getValue(slot) }
        }

    /** Resolve against what is on screen before an isolated word reaches the global matcher. */
    private fun replyToMessage(reply: AssistantReplyResolver.Reply?, last: AssistantMessage?): Boolean {
        if (last == null) return false
        return when (reply) {
            is AssistantReplyResolver.Reply.Choice -> {
                dispatchChip(reply.chip, echo = false)
                true
            }

            is AssistantReplyResolver.Reply.Row -> {
                context = last.conversationContext ?: context.forgotten()
                _state.update { it.copy(detail = reply.detail) }
                // The row itself is named - "Mo, 14.09.2026" - so that whoever said "den vom
                // Montag" sees which one was taken before doing anything with it.
                post(
                    AssistantMessage(
                        id = nextId++, role = AssistantRole.BOT,
                        text = reply.detail.groups.singleOrNull()?.rows?.singleOrNull()?.label
                            ?: reply.detail.title,
                        chips = listOf(showDetailChip(reply.detail))
                    )
                )
                selectedResult = reply
                true
            }

            is AssistantReplyResolver.Reply.Repeat -> {
                // Replay data, never an operation or a backend call.
                if (flow == null && !awaitingConfirm) {
                    context = reply.message.conversationContext ?: context.forgotten()
                }
                val selection = selectedResult
                post(reply.message.copy(id = nextId++))
                selectedResult = selection
                true
            }

            is AssistantReplyResolver.Reply.Location -> {
                showLocation(reply.skillId, last)
                true
            }

            is AssistantReplyResolver.Reply.ChooseLocation -> {
                context = last.conversationContext ?: context.forgotten()
                // The question was understood, only the place is open - not the "cannot assign
                // your answer" of a doubt. The same for ChooseOpen.
                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = UiText.StringResource(R.string.assistant_location_choose),
                        chips = reply.chips.map { chip ->
                            val skillId = (chip.action as AssistantChipAction.OpenSkill).skillId
                            val skill = catalog.byId(skillId)
                            chip.copy(
                                label = skill?.let { UiText.StringResource(it.titleRes) }
                                    ?: chip.label,
                                action = AssistantChipAction.LocateSkill(skillId)
                            )
                        }
                    )
                )
                selectedResult = null
                true
            }

            is AssistantReplyResolver.Reply.ChooseOpen -> {
                context = last.conversationContext ?: context.forgotten()
                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = UiText.StringResource(R.string.assistant_open_choose),
                        chips = reply.chips.map { chip ->
                            val skillId = (chip.action as AssistantChipAction.OpenSkill).skillId
                            val skill = catalog.byId(skillId)
                            chip.copy(label = skill?.let { UiText.StringResource(it.titleRes) }
                                ?: chip.label)
                        }
                    )
                )
                selectedResult = null
                true
            }

            AssistantReplyResolver.Reply.NoRow -> {
                // Understood as a reference, only nothing shown fits - said so, with the list
                // still at hand, instead of the "cannot use that" of an input that made no sense.
                val selection = selectedResult
                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = UiText.StringResource(R.string.assistant_reference_none),
                        chips = last.chips.filter { it.action is AssistantChipAction.ShowDetail },
                        conversationContext = last.conversationContext
                    )
                )
                selectedResult = selection
                true
            }

            is AssistantReplyResolver.Reply.SeveralRows -> {
                context = last.conversationContext ?: context.forgotten()
                // Only the rows that fit, to choose from: "den ersten" then counts in them.
                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = UiText.StringResource(R.string.assistant_reference_several),
                        chips = listOf(showDetailChip(reply.detail)),
                        conversationContext = last.conversationContext
                    )
                )
                selectedResult = null
                true
            }

            AssistantReplyResolver.Reply.Unresolved -> {
                val selection = selectedResult
                post(
                    last.copy(
                        id = nextId++,
                        text = UiText.StringResource(R.string.assistant_value_not_understood),
                        tone = AssistantTone.NEUTRAL
                    )
                )
                selectedResult = selection
                true
            }

            null -> false
        }
    }

    /**
     * The skills that may be offered now, asked of the host once and on the main thread: the reading
     * runs on another one, and a host need not be ready to be asked from there.
     */
    private fun offeredSnapshot(): (AssistantSkill) -> Boolean {
        val offered = (index.skills.map { it.skill } + catalog.skills)
            .distinctBy { it.id }
            .filter { it.isOffered(isDemo) }
            .mapTo(mutableSetOf()) { it.id }
        return { it.id in offered }
    }

    /**
     * The earlier sentence of [said] completed by the chosen [skill], empty when it does not fit -
     * or `null` when the conversation was put away while it was read.
     */
    private suspend fun completedRequest(said: AssistantContext, skill: AssistantSkill): String? {
        val index = index
        val title = index.skills.firstOrNull { it.skill.id == skill.id }?.title ?: return ""
        val isOffered = offeredSnapshot()
        val before = resets

        think(UiText.StringResource(R.string.assistant_thinking))
        val request = withContext(Dispatchers.Default) {
            AssistantContextResolver.completeTopic(
                said, title, skill, index, isOffered = isOffered
            )
        }
        stopThinking()
        return request.orEmpty().takeIf { before == resets }
    }

    /**
     * Reads free input and acts on it.
     *
     * The reading is pure computation and runs on [Dispatchers.Default]: the first sentence trains
     * the models of the index, and on the main thread that froze the screen under the very
     * animation that says the assistant is thinking.
     */
    private suspend fun understand(text: String) {
        val before = resets
        think(UiText.StringResource(R.string.assistant_thinking))

        val index = index
        val said = context
        val conversation = conversationId
        val isOffered = offeredSnapshot()
        val remembering = remembering

        val found = atLeast(THINKING_MILLIS) {
            withContext(Dispatchers.Default) {
                val itself = AssistantItself.read(text, index)
                // After "Welche Termine habe ich heute?" a "Morgen" is a day, and no good morning.
                val isDay = (said.topic != null || said.isWaiting) && AssistantWhen.isWhen(text, Assistant.today())
                val topics = itself.topics.takeUnless { itself.isOpen || isDay }.orEmpty()
                if (AssistantItself.Topic.NEED in topics) return@withContext Heard(itself = topics)
                remembering?.join()
                val isTaught = lessons.same(text, Assistant.today()) != null
                // Before the words of a greeting: "Na gut" is made of two of them.
                if (!isTaught && topics.any { it.isSocial }) return@withContext Heard(itself = topics)
                if (!isDay) AssistantEngine.smallTalk(text, index)?.let { return@withContext Heard(itself = listOf(it.topic)) }
                // Whoever once said what a sentence means is not told the date instead.
                if (!isTaught) {
                    AssistantFacts.of(text, index, Assistant.today())?.let { return@withContext Heard(fact = it) }
                    if (topics.isNotEmpty()) return@withContext Heard(itself = topics)
                }
                val turn = AssistantDialogue.interpret(
                    context = said,
                    query = text,
                    index = index,
                    conversation = conversation,
                    lessons = lessons,
                    isOffered = isOffered
                )
                val result = turn.reading.result
                // "Du Idiot, stell den Wecker" was an insult and a request: the app gets what it is sure of.
                if (itself.isOpen && !isTaught && (result as? AssistantUnderstanding.Act)?.let { it.confidence >= AssistantPolicy.SURE } != true) {
                    val said = itself.topics.takeUnless { it.first().isSocial } ?: listOfNotNull(AssistantItself.inPassing(text, index))
                    if (said.isNotEmpty()) return@withContext Heard(itself = said)
                }
                if (result !is AssistantUnderstanding.Unclear) return@withContext Heard(turn = turn)
                Heard(
                    turn = turn,
                    needsTopic = AssistantContextResolver.needsTopic(text, index),
                    undoes = AssistantReferences.undoes(text),
                    inPassing = AssistantItself.inPassing(text, index)
                )
            }
        }
        // Written while the answer is already moving in: nobody waits for the log.
        val usage = usage
        val counted = found.turn?.reading?.usage
        if (usage != null && counted != null) AssistantStorage.start { usage.add(counted) }
        stopThinking()
        if (before != resets) return

        pendingRun = null
        // The value an answer asked for ("which period?") completes the first request; what the
        // sentence asked for besides is still to come.
        if (!said.asking) waiting.clear()

        // Like small talk it interrupts nothing: what was spoken of before still is.
        if (found.fact != null) {
            misses = 0
            heard = AssistantHeard(text, skillId = "")
            post(AssistantFactReply.message(nextId++, text, found.fact, index.language, Assistant.clock()))
            return
        }
        if (found.itself != null) return answerAboutItself(found.itself, text)
        val wrong = choice?.takeIf { it.isWrong }
        choice = null
        val turn = found.turn ?: return
        val reading = turn.reading
        val result = reading.result
        if (turn.alone != null) borrowed += listOf(text, turn.request) else borrowed -= setOf(text, turn.request)

        // The line under the title says what the conversation is about **now**. It was set by the
        // answers that compute something and by nothing else, so after "Wie viele Überstunden?"
        // and a question about the fingerprint sign-in it still read "Saldo".
        _state.update {
            it.copy(
                topic = when (result) {
                    is AssistantUnderstanding.Act -> UiText.StringResource(result.skill.titleRes)
                    is AssistantUnderstanding.Explain -> UiText.DynamicString(result.entry.title)
                    else -> null
                }
            )
        }

        // A bare name is for the host first, whatever was spoken of before it.
        val isName = (turn.alone as? AssistantUnderstanding.Unclear)?.nearMiss == false && reading.unknownWords.isNotEmpty()
        if (isName && !said.isRepairing && isAnsweredByHost(text, said)) return

        when (result) {
            is AssistantUnderstanding.Act -> {
                misses = 0
                val request = turn.request
                if (wrong != null) learn(wrong.sentence, result.skill) { true } else learnFromReply(said, text, result.skill)
                context = said.about(result.skill, request)
                (listOfNotNull(result.also) + result.further).forEachIndexed { at, skill ->
                    waiting += skill to result.requests.getOrElse(at + 1) { "" }
                }
                heard = AssistantHeard(request, result.skill.id)
                act(
                    skill = result.skill,
                    alternatives = result.alternatives,
                    spokenText = request,
                    confidence = result.confidence
                )
            }

            is AssistantUnderstanding.Explain -> {
                misses = 0
                context = result.skill?.let { said.about(it, text) } ?: said.forgotten()
                heard = AssistantHeard(text, result.skill?.id.orEmpty())
                explain(result)
            }

            // The sentence was understood and carrying it out would still be a guess with a cost:
            // it refused, it contradicted itself, or two readings were level and one of them
            // writes. Understood counts as understood, so the miss counter is reset - what follows
            // is a question, not a failure.
            is AssistantUnderstanding.NeedsClarification -> {
                misses = 0
                context = AssistantContext(
                    query = turn.request,
                    pending = result.candidates,
                    doubt = result.doubt,
                    topic = said.topic
                )
                clarify(result)
            }

            is AssistantUnderstanding.Unclear -> {
                val needsTopic = found.needsTopic
                val repairing = needsTopic || said.isRepairing

                if (!isName && !result.nearMiss && !repairing && isAnsweredByHost(text, said)) return

                if (found.inPassing != null) return answerAboutItself(listOf(found.inPassing), text)

                if (found.undoes) {
                    misses = 0
                    context = said.forgotten()
                    post(
                        AssistantMessage(
                            id = nextId++,
                            role = AssistantRole.BOT,
                            text = UiText.StringResource(R.string.assistant_undo_nothing)
                        )
                    )
                    return
                }

                // "Zeig mir bloß keine Termine": that was understood, and nothing is what is to be done.
                if (result.suggestions.isEmpty() && AssistantAims.isUnwanted(text, index.language)) {
                    misses = 0
                    post(AssistantMessage(id = nextId++, role = AssistantRole.BOT, text = UiText.StringResource(R.string.assistant_cancelled_one)))
                    return
                }

                // A near miss was understood in part; it is a question, not a failure.
                if (result.nearMiss) misses = 0 else misses++
                if (result.nearMiss && !repairing) choice = Choice(text, result.suggestions, isAsked = true)
                val giveUp = misses >= MISSES_BEFORE_FALLBACK
                context = when {
                    giveUp -> said.forgotten()
                    needsTopic -> AssistantContext(unresolved = text)
                    said.isRepairing -> said
                    else -> said.forgotten()
                }

                // **The one feedback this assistant has.** A sentence that reached nothing is the
                // only place where the catalogue is demonstrably missing a word, and until now it
                // went by unremarked. The words go into a tally - words, never the sentence (see
                // `AssistantUsageStore.addUnknown`).
                usage?.let { store -> AssistantStorage.start { store.addUnknown(reading.unknownWords) } }

                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = UiText.StringResource(
                            if (giveUp) {
                                R.string.assistant_not_understood_twice
                            } else if (repairing) {
                                R.string.assistant_clarify_topic
                            } else if (result.nearMiss) {
                                // Close to something, and every word of it known: offer the
                                // readings it came near rather than "nicht verstanden".
                                varied(DID_YOU_MEAN)
                            } else {
                                varied(NOT_UNDERSTOOD)
                            }
                        ),
                        icon = if (giveUp) AssistantIcon.HELP else null,
                        chips = if (giveUp) {
                            // The chain does not end at the assistant: first the catalogue, then
                            // a human.
                            listOfNotNull(helpCatalogChip(), contactChip())
                        } else {
                            result.suggestions.map(if (!repairing && result.nearMiss) ::choiceOf else ::skillChip) +
                                listOfNotNull(helpCatalogChip())
                        }
                    )
                )
            }
        }
    }

    /**
     * **The host may know what the catalogue does not.** In a warehouse a bare name is a question; the host looks it up
     * and answers where it found something (see `AssistantHost.answerUnmatched`). Nothing found, the sentence goes on as
     * before - so a foreign question is still declined.
     *
     * @return whether nothing is left to say to [text]: the host had an answer, or nobody waits for one any more.
     */
    private suspend fun isAnsweredByHost(text: String, said: AssistantContext): Boolean {
        val before = resets
        think(UiText.StringResource(R.string.assistant_thinking))
        val fallback = Assistant.host().answerUnmatched(text)?.takeIf { it.skill.isOffered(isDemo) }
        stopThinking()
        if (before != resets) return true
        if (fallback == null) return false
        misses = 0
        context = said.about(fallback.skill, text)
        heard = AssistantHeard(text, fallback.skill.id)
        if (fallback.result.asks) context = context.asked()
        _state.update { it.copy(topic = UiText.StringResource(fallback.skill.titleRes)) }
        postResult(fallback.skill, fallback.result)
        return true
    }

    /** What [understand] found in a sentence: something for the assistant itself, a question for the time, or what it asks for. */
    private class Heard(
        val fact: AssistantFacts.Fact? = null,
        val itself: List<AssistantItself.Topic>? = null,
        val turn: AssistantDialogueTurn? = null,
        val needsTopic: Boolean = false,
        /** Something is to be taken back - and nothing was done, or [undoFromText] had known. */
        val undoes: Boolean = false,
        /** What an app has nothing to do with, in a sentence that asks for nothing: "Danke, du alte Hütte". */
        val inPassing: AssistantItself.Topic? = null
    )

    /**
     * Does [work] and comes back after [millis] at the earliest. The pause runs beside the work, not
     * in front of it: what takes longer than the pause is not made to wait for it as well.
     */
    private suspend fun <T> atLeast(millis: Long, work: suspend () -> T): T = coroutineScope {
        val pause = launch { delay(millis.milliseconds) }
        work().also { pause.join() }
    }

    /**
     * Asks which of several readings was meant.
     *
     * The wording follows the doubt and nothing else: a refusal is answered differently from a
     * sentence that asked for two opposite things, and both differently from one the matcher only
     * half understood. What they share is that nothing happens until the user taps.
     */
    private fun clarify(result: AssistantUnderstanding.NeedsClarification) {
        // After a refusal or a contradiction the tap says what to do now, not what the words mean.
        if (result.doubt == AssistantDoubt.AMBIGUOUS || result.doubt == AssistantDoubt.REPHRASE) {
            choice = Choice(context.query, result.candidates, isAsked = true)
        }
        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = UiText.StringResource(
                    when (result.doubt) {
                        AssistantDoubt.NEGATED -> R.string.assistant_clarify_negated
                        AssistantDoubt.CONTRADICTION -> R.string.assistant_clarify_contradiction
                        AssistantDoubt.AMBIGUOUS -> R.string.assistant_clarify_ambiguous
                        AssistantDoubt.REPHRASE -> R.string.assistant_clarify_rephrase
                        AssistantDoubt.QUESTION -> R.string.assistant_clarify_question
                    }
                ),
                icon = result.candidates.firstOrNull()?.icon,
                chips = result.candidates.map(::choiceOf) + cancelChip()
            )
        )
    }

    /**
     * Remembers that [sentence] was for [skill], for the next time it is said - unless it says that only behind the
     * one before.
     *
     * @param isSure asked where the rest is worked out; `null` is nothing to remember after all.
     */
    private fun learn(sentence: String, skill: AssistantSkill, isSure: () -> Boolean?) {
        choice = null
        if (sentence in borrowed) return
        val index = index
        val store = lessonStore
        remember { known ->
            val learnt = isSure()?.let { known.with(sentence, skill.id, it, index) } ?: known
            if (learnt !== known) store?.keep(learnt.toList().first())
            learnt
        }
    }

    /**
     * Learns from what was typed instead of tapped: an answer to "Meintest du ...?", and the
     * correction of a reading - "Nein, ich meinte die Termine".
     */
    private fun learnFromReply(said: AssistantContext, text: String, skill: AssistantSkill) {
        val wasAsked = said.doubt == AssistantDoubt.AMBIGUOUS || said.doubt == AssistantDoubt.REPHRASE
        val topic = said.topic
        when {
            // A whole sentence may as well be a new request that happens to be for one of them.
            wasAsked && said.pending.any { it.id == skill.id } ->
                learn(said.query, skill) { AssistantEngine.tokenize(text).size <= SHORT_REPLY }

            topic != null && !said.isWaiting && topic.id != skill.id ->
                learn(said.query, skill) { AssistantReferences.correction(text)?.let { false } }
        }
    }

    /** Carries a skill out - open, do it straight away, or ask back. */
    private suspend fun act(
        skill: AssistantSkill,
        alternatives: List<AssistantSkill> = emptyList(),
        spokenText: String = "",
        confirmed: Boolean = false,
        confidence: Float = CERTAIN
    ) {
        if (!skill.isOffered(isDemo)) return
        val before = resets
        context = context.about(skill, spokenText)
        // Whatever writes is asked about first, and so is anything the matcher was not sure about.
        // "Arbeitszeit starten" hit next to the target would otherwise be a booking nobody wanted -
        // and somebody has to delete it again by hand. The rule itself is in one place, because it
        // is one rule (see AssistantPolicy).
        if (AssistantPolicy.confirms(skill, confidence) && !confirmed) {
            askToRun(skill, spokenText, R.string.assistant_confirm_run, isGuess = confidence < AssistantPolicy.SURE)
            return
        }

        when (skill.ability) {
            AssistantAbility.OPEN -> {
                val offer = nextId++
                if (alternatives.isNotEmpty()) choice = Choice(spokenText, alternatives, isAsked = false)
                post(
                    AssistantMessage(
                        id = offer,
                        role = AssistantRole.BOT,
                        text = UiText.StringResource(
                            varied(OPEN_OFFER),
                            UiText.StringResource(skill.titleRes)
                        ),
                        bullets = locationOf(skill),
                        icon = skill.icon,
                        chips = buildList {
                            add(openChip(skill))
                            moduleHelpChip(skill)?.let(::add)
                            addAll(alternatives.map { skillChip(it) })
                        }
                    )
                )
                loadPreview(skill, offer)
                goOn()
            }

            AssistantAbility.RUN -> {
                val job = skill.job ?: return
                _state.update { it.copy(topic = UiText.StringResource(skill.titleRes)) }
                think(
                    UiText.StringResource(
                        R.string.assistant_working,
                        UiText.StringResource(skill.titleRes)
                    )
                )
                val result = if (skill.writes) Assistant.host().runJob(job, spokenText)
                else stoppable { Assistant.host().runJob(job, spokenText) }
                // Another one may be at work by now, begun when this one was called off.
                if (looking == null) stopThinking()
                if (result == null) {
                    if (before != resets) return
                    // Asked in the middle of an operation, only this answer is given up, and not what waits behind it.
                    if (flow == null) waiting.clear()
                    post(AssistantMessage(nextId++, AssistantRole.BOT, UiText.StringResource(R.string.assistant_stopped)))
                    return
                }
                // An answer that was only looked up belongs to the conversation that asked. What was
                // written is reported all the same - somebody has to know that it happened.
                if (before != resets && !skill.writes) return

                // The action asked for a value it lacks - the reply that brings it comes back here
                // (see AssistantContextResolver.supplied).
                if (result.asks) context = context.asked()

                postResult(skill, result)
                if (before == resets && !result.asks) goOn()
            }

            AssistantAbility.FLOW -> startFlow(skill, spokenText)
        }
    }

    /** Asks whether [skill] is to be carried out with what [said] says; a "ja" or a tap does it. */
    private suspend fun askToRun(skill: AssistantSkill, said: String, wording: Int, isGuess: Boolean = false) {
        val before = resets
        pendingRun = PendingRun(skill, said, isGuess)
        // A question that names the direction rather than the skill, where the host knows it
        // (see AssistantHost.confirmationFor).
        val question = skill.job?.takeIf { wording == R.string.assistant_confirm_run }?.let { job ->
            think(UiText.StringResource(R.string.assistant_thinking))
            Assistant.host().confirmationFor(job).also { stopThinking() }
        }
        if (before != resets) return
        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = question ?: UiText.StringResource(
                    wording,
                    UiText.StringResource(skill.titleRes)
                ),
                icon = skill.icon,
                chips = listOf(
                    AssistantChip(
                        id = skill.id + CHIP_RUN,
                        label = UiText.StringResource(R.string.assistant_action_do),
                        action = AssistantChipAction.RunSkill(skill.id)
                    ),
                    cancelChip()
                )
            )
        )
    }

    private suspend fun runConfirmed(pending: PendingRun) {
        // The guess was right: the same sentence need not be asked about again.
        if (pending.isGuess) learn(pending.said, pending.skill) { true }
        act(pending.skill, spokenText = pending.said, confirmed = true)
    }

    /**
     * Takes up the next thing the sentence asked for, once the one before is finished.
     *
     * "Wie viele Aufgaben sind offen und was ist mein nächster Termin?" gets both answers. What
     * writes is asked about first: it was only the other half of a sentence, and an operation of
     * its own should not begin while the person still looks at the last one.
     */
    private suspend fun goOn() {
        // Something looked up in between is no end of the operation it was looked up for.
        if (flow != null) return
        val (skill, said) = waiting.removeFirstOrNull() ?: return
        when {
            !skill.isOffered(isDemo) -> goOn()
            else -> {
                heard = said.takeIf { it.isNotEmpty() }?.let { AssistantHeard(it, skill.id) }
                if (skill.writes) askToRun(skill, said, R.string.assistant_confirm_next) else act(skill, spokenText = said)
            }
        }
    }

    /**
     * "Nicht gemeint?" under an answer: asks what was meant instead.
     *
     * What is chosen is done, and learnt as well - the same sentence need not be put right twice. What was
     * begun for the wrong reading is given up.
     */
    fun onNotMeant(message: AssistantMessage) = askWhatWasMeant(message)

    /**
     * @param isAngry nobody said that the answer was wrong, only "du Idiot": then it is asked, and what is said next may
     * be anything and teaches nothing by itself.
     */
    private fun askWhatWasMeant(message: AssistantMessage, isAngry: Boolean = false) {
        val wrong = message.heard ?: return
        if (isBusy) return
        if (flow != null || awaitingConfirm) reset()
        pendingRun = null
        waiting.clear()
        viewModelScope.launch {
            val before = resets
            val index = index
            val isOffered = offeredSnapshot()
            think(UiText.StringResource(R.string.assistant_thinking))
            val (others, isLearnt) = withContext(Dispatchers.Default) {
                AssistantEngine.candidates(wrong.sentence, index, Assistant.today(), isOffered)
                    .filter { it.id != wrong.skillId }.take(MAX_OTHERS) to AssistantLessons.isWorthKeeping(wrong.sentence, index)
            }
            stopThinking()
            if (before != resets) return@launch
            choice = Choice(wrong.sentence, others, isAsked = true, isWrong = !isAngry)
            context = AssistantContext(query = wrong.sentence, pending = others, doubt = AssistantDoubt.REPHRASE)
            heard = null
            heardBefore = null
            _state.update { it.copy(topic = null) }
            post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = UiText.StringResource(
                        when {
                            isAngry -> R.string.assistant_social_rude_answered
                            isLearnt -> R.string.assistant_not_meant_question
                            // "Was ist 17 mal 23" is nothing to remember, and nothing is promised then.
                            else -> R.string.assistant_not_meant_question_once
                        }
                    ),
                    chips = others.map { skillChip(it) } + listOfNotNull(helpCatalogChip())
                )
            )
        }
    }

    /**
     * Does [work] as long as nobody calls it off, and `null` where somebody did (see [onStop]). Only for
     * what looks something up: what writes is not left half done.
     *
     * A request that holds its thread ends when the network lets it, up to half a minute later. So the work
     * is told to stop and nobody waits for it; what it still brings is not listened to.
     */
    private suspend fun <T> stoppable(work: suspend () -> T): T? {
        val running = viewModelScope.async { work() }
        val stop = CompletableDeferred<Unit>()
        looking = stop
        _state.update { it.copy(canStop = true) }
        return try {
            select {
                running.onAwait { it }
                stop.onAwait { null }
            }
        } finally {
            running.cancel()
            if (looking === stop) {
                looking = null
                _state.update { it.copy(canStop = false) }
            }
        }
    }

    /** Calls off what is running - see [AssistantUiState.canStop]. */
    fun onStop() {
        looking?.complete(Unit)
    }

    /**
     * The answer of [skill]'s job in the conversation - from [act], and from the host's own answer
     * to a sentence nothing was reached with (see [AssistantHost.answerUnmatched]).
     */
    private fun postResult(skill: AssistantSkill, result: AssistantJobResult) {
        // **The answer stays in the conversation, and so do its first rows.** The sheet
        // used to open by itself, and on the phone it covered the sentence that answered
        // the question and the input line under it - "Und die Unterweisungen?" could not
        // be asked without swiping it away first. Then the rows waited behind an
        // "Anzeigen" chip, and the three lines most questions are about cost a tap and a
        // sheet. Now the first of them stand in the answer (see AssistantPreviewCard),
        // each one tappable, and the card itself leads to all of them.
        if (result.success && (skill.writes || result.undo != null)) done += nextId
        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = result.text,
                highlight = result.detail?.highlight,
                // Only where there are rows. An answer that is one value stands in the
                // conversation already, and a card around nothing is a promise it cannot keep.
                preview = result.detail?.takeIf { result.success && !it.isEmpty },
                tone = result.tone(writes = skill.writes),
                icon = skill.icon,
                chips = buildList {
                    if (result.success) {
                        result.route?.let { add(openTargetChip(it)) }
                            ?: add(openChip(skill))
                        result.undo?.let { add(undoChip(it)) }
                    } else {
                        // A failed call is the most common case without reception - the
                        // catalogue helps on from there, and it needs no network.
                        add(retryChip(skill))
                        helpCatalogChip()?.let(::add)
                    }
                }
            )
        )
    }

    /**
     * "Mach das rückgängig", and "ach nee, doch nicht" right under what was done.
     *
     * @return whether that was meant. "Doch nicht" is about nothing but the answer it is said to; whoever says
     * "rückgängig" means what was done last, and is told where that cannot be taken back.
     */
    private fun undoFromText(line: AssistantLine, last: AssistantMessage?): Boolean {
        val done = newestDone() ?: return false
        val undo = done.chips.firstNotNullOfOrNull { it.action as? AssistantChipAction.Undo }
        when {
            undo != null && (line.undoes || line.regrets && done.id == last?.id) -> undo(undo)
            line.undoes -> post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = UiText.StringResource(R.string.assistant_undo_impossible),
                    // Where it can be changed by hand.
                    chips = done.chips.filter { it.action is AssistantChipAction.OpenTarget || it.action is AssistantChipAction.OpenSkill }
                )
            )
            else -> return false
        }
        return true
    }

    /** The answer that says what was carried out last and still stands. */
    private fun newestDone(): AssistantMessage? = done.lastOrNull()?.let { id -> _state.value.messages.lastOrNull { it.id == id } }

    /**
     * Takes back what was done - see [AssistantJobResult.undo].
     *
     * Its button goes at once and not when it is done: tapped twice, more would be gone than was made. Where
     * it fails, the answer brings another one. An operation that is open meanwhile asks its question again.
     */
    private fun undo(action: AssistantChipAction.Undo) {
        val said = _state.value.messages.lastOrNull { message -> message.chips.any { it.action === action } } ?: return
        done.remove(said.id)
        dropChips(said) { it === action }
        // A "ja" from now on would be about something else than the question that waited for one.
        pendingRun = null
        isSending = true
        val before = resets

        viewModelScope.launch {
            think(UiText.StringResource(R.string.assistant_saving))
            val result = try {
                action.undo()
            } finally {
                isSending = false
            }
            stopThinking()
            // What was meant by the sentence it began with is no question any more.
            heard = null
            heardBefore = null

            // What it led to is gone.
            if (result.success) dropChips(said) { it is AssistantChipAction.OpenTarget }
            // Not taken back, it still stands; and what was taken back may be done once more.
            if (!result.success || result.undo != null) done += nextId
            post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = result.text,
                    tone = result.tone(),
                    icon = said.icon,
                    chips = buildList {
                        if (result.success) {
                            result.route?.let { add(openTargetChip(it)) }
                            result.undo?.let { add(undoChip(it)) }
                        } else {
                            add(undoChip(action.undo, R.string.assistant_action_retry))
                        }
                    }
                )
            )
            if (before != resets) return@launch
            val open = step
            if (awaitingConfirm) askConfirmation() else if (open != null) ask(open)
        }
    }

    private fun dropChips(under: AssistantMessage, which: (AssistantChipAction) -> Boolean) = _state.update { state ->
        state.copy(messages = state.messages.map { message ->
            if (message.id == under.id) message.copy(chips = message.chips.filterNot { which(it.action) }) else message
        })
    }

    /**
     * What is known of [started] before it asks: what the first sentence says, and what was [carried]
     * over from the operation it takes the place of, which is the newer of the two.
     */
    private fun known(started: AssistantFlow, spokenText: String, carried: List<Pair<AssistantSlotKind, String>>): Map<String, String> {
        val prefilled = started.prefill(spokenText)
        val left = carried.toMutableList()
        val known = linkedMapOf<String, String>()
        while (left.isNotEmpty()) {
            val next = started.next(known)?.takeIf { it.slot !in known } ?: break
            val said = left.firstOrNull { (kind, _) -> kind == next.kind }?.also { left.remove(it) }?.second
            known[next.slot] = said?.let { started.parse(next, it) } ?: prefilled[next.slot] ?: break
        }
        return prefilled + known
    }

    /** Begins a multi-step operation. */
    private suspend fun startFlow(
        skill: AssistantSkill,
        spokenText: String,
        carried: List<Pair<AssistantSlotKind, String>> = emptyList()
    ) {
        _state.update { it.copy(topic = UiText.StringResource(skill.titleRes)) }
        val job = skill.job ?: return
        val started = Assistant.host().flowFor(job) ?: return

        val before = resets
        think(UiText.StringResource(R.string.assistant_preparing))
        val start = started.prepare()
        // Whatever the first sentence already said is not asked about again.
        val prefilled = if (start is AssistantFlowStart.Ready) {
            withContext(Dispatchers.Default) { known(started, spokenText, carried) }
        } else {
            emptyMap()
        }
        stopThinking()
        if (before != resets) return

        when (start) {
            is AssistantFlowStart.Failed -> {
                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = start.text,
                        tone = AssistantTone.ERROR,
                        chips = listOfNotNull(openChip(skill), helpCatalogChip())
                    )
                )
                goOn()
            }

            is AssistantFlowStart.Ready -> {
                flow = started
                sentence = spokenText
                began = spokenText + " " + index.skills.firstOrNull { it.skill.id == skill.id }?.title.orEmpty()
                values.clear()
                answered.clear()
                replaced.clear()
                awaitingConfirm = false

                values.putAll(prefilled)
                answered.addAll(prefilled.keys)
                begunWith = prefilled.size
                val next = started.next(values)

                begunAt = nextId
                _state.update { it.copy(topicSince = begunAt) }
                post(
                    AssistantMessage(
                        id = nextId++,
                        role = AssistantRole.BOT,
                        text = start.intro,
                        icon = skill.icon,
                        // With nothing left to ask, the summary comes right under it and carries the name.
                        announces = if (next == null) UiText.StringResource(skill.titleRes) else null
                    )
                )

                // **Only when a question follows.** Where the sentence brought everything, the
                // summary comes next and shows the same values - "von 22.12., bis 31.12." stood
                // twice, one card under the other.
                if (prefilled.isNotEmpty() && next != null) postTaken(started, prefilled.keys)

                if (next != null) ask(next) else askConfirmation()
            }
        }
    }

    /** Says which values were taken from a sentence without having been asked for. */
    private fun postTaken(running: AssistantFlow, slots: Set<String>) = post(
        AssistantMessage(
            id = nextId++,
            role = AssistantRole.BOT,
            text = UiText.StringResource(R.string.assistant_prefilled),
            // **Without their slots, so they cannot be tapped.** This card is a statement -
            // "this is what I took from your sentence" - not a form. With the slots left in, the
            // same two dates carried a pencil twice in one conversation: once here and once in
            // the summary at the end. The one here also acts at a distance - it re-asks a
            // question far below, while the card that was tapped stays exactly as it was, so it
            // reads as a button that does nothing.
            //
            // Correcting a prefilled value needs neither: saying so in the next answer changes it
            // (see `applyCorrection`), and the summary before sending is editable line by line. That
            // summary takes the place of this list (see `withoutEarlierSummaries`).
            summary = running.summary(values).filter { it.slot in slots }.map { it.copy(slot = null) }
        )
    )

    /** Asks a question of the running operation. */
    private fun ask(next: AssistantStep) {
        step = next
        dropCompletions()
        // A question is standing: the input row answers it instead of starting something new.
        _state.update { it.copy(isAnswering = true) }

        val total = flow?.stepCount ?: 0
        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = next.question,
                chips = stepChips(next),
                // A value that is only changed is no step on the way.
                progress = flow?.takeIf { total > 0 && next.slot != reopened }
                    ?.let { AssistantProgress(current = position(it, next).coerceAtMost(total), total = total) }
            )
        )
    }

    /**
     * Which question of [running] this is: one more than it would have asked for what is known by now.
     *
     * What somebody said without being asked - how often it comes back - was no question. Only the operation
     * knows what it asks for, and in which order; so it is asked its questions once from the beginning, with
     * some answer in the place of those that are still open. Where it cannot do anything with one that it has
     * never given out itself, the count ends there.
     */
    private fun position(running: AssistantFlow, open: AssistantStep): Int {
        val given = mutableMapOf<String, String>()
        var known = 0
        while (given.size < running.stepCount) {
            val asked = runCatching { running.next(given) }.getOrNull()?.takeIf { it.slot !in given } ?: break
            if (asked.slot != open.slot && asked.slot in values) known++
            given[asked.slot] = values[asked.slot] ?: asked.anyAnswer()
        }
        return known + 1
    }

    private fun AssistantStep.anyAnswer(): String = options.firstOrNull()?.value ?: when (kind) {
        AssistantSlotKind.DATE -> Assistant.today().toString()
        AssistantSlotKind.TIME -> "12:00"
        AssistantSlotKind.NUMBER -> "1"
        else -> "-"
    }

    /** The suggestions under a question. */
    private fun stepChips(current: AssistantStep): List<AssistantChip> = buildList {
        if (current.searchable) {
            add(
                AssistantChip(
                    id = current.slot + CHIP_PICK,
                    label = UiText.StringResource(R.string.assistant_action_choose),
                    action = AssistantChipAction.OpenPicker
                )
            )
        } else {
            addAll(
                current.options.map { option ->
                    AssistantChip(
                        id = current.slot + option.value,
                        label = option.label,
                        action = AssistantChipAction.Answer(option.value, option.label)
                    )
                }
            )
        }

        when (current.kind) {
            AssistantSlotKind.DATE -> add(
                AssistantChip(
                    id = current.slot + CHIP_DATE,
                    label = UiText.StringResource(R.string.assistant_action_pick_date),
                    action = AssistantChipAction.OpenDatePicker
                )
            )

            AssistantSlotKind.TIME -> add(
                AssistantChip(
                    id = current.slot + CHIP_TIME,
                    label = UiText.StringResource(R.string.assistant_action_pick_time),
                    action = AssistantChipAction.OpenTimePicker
                )
            )

            else -> Unit
        }

        if (current.optional) {
            add(
                AssistantChip(
                    id = current.slot + CHIP_SKIP,
                    label = UiText.StringResource(R.string.assistant_action_skip),
                    action = AssistantChipAction.Answer(
                        value = "",
                        label = UiText.StringResource(R.string.assistant_action_skip)
                    )
                )
            )
        }

        // A way back only exists once there is something to take back, or to leave as it was.
        if (answered.isNotEmpty() || current.slot == reopened) {
            add(
                AssistantChip(
                    id = CHIP_BACK,
                    label = UiText.StringResource(R.string.assistant_action_back),
                    action = AssistantChipAction.Back
                )
            )
        }

        add(cancelChip())
    }

    /** A typed or spoken answer to the open question. */
    private fun applyInput(current: AssistantStep, line: AssistantLine) {
        when (val answer = line.answer) {
            is AssistantLine.Answer.Value -> applyAnswer(current, answer.value, answer.more, answer.again)
            is AssistantLine.Answer.Correction -> applyCorrection(current, answer)
            is AssistantLine.Answer.Again -> askAgain(answer.step)
            null -> post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = UiText.StringResource(R.string.assistant_value_not_understood),
                    tone = AssistantTone.ERROR,
                    chips = stepChips(current)
                )
            )
        }
    }

    /** "Die Uhrzeit ist falsch": the question of that value once more, as a tap on its line does. */
    private fun askAgain(step: AssistantStep) {
        awaitingConfirm = false
        reopened = step.slot
        ask(step)
    }

    /**
     * Takes over other values for questions answered before. During the confirmation that
     * produces a fresh summary, which says by itself what is another one now; it never submits.
     */
    private fun applyCorrection(current: AssistantStep?, correction: AssistantLine.Answer.Correction) {
        val running = flow ?: return
        correction.changes.forEach { (step, value) ->
            values[step.slot] = value
            // How often it comes back may never have been asked for, and stands there from now on.
            if (step.slot !in answered) answered += step.slot
        }

        // The question that was open stays open, unless the same line answered it as well.
        val open = current?.let { correction.more[it.slot] }
        // The summary that comes next shows the new value and marks it.
        if (current == null && correction.again == null) return askConfirmation(correction.changes.map { (step, _) -> step.slot }.toSet())

        // The summary knows how a value is written for a reader - "10.09.2026", not "2026-09-10".
        val summary = running.summary(values)
        correction.changes.forEach { (step, value) ->
            val row = summary.firstOrNull { it.slot == step.slot }

            post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = when {
                        value.isEmpty() -> UiText.StringResource(R.string.assistant_value_once)
                        row != null -> UiText.StringResource(R.string.assistant_value_corrected, row.label, row.value)
                        else -> UiText.StringResource(R.string.assistant_value_corrected_plain, step.question)
                    },
                    tone = AssistantTone.SUCCESS
                )
            )
        }

        when {
            open != null -> applyAnswer(current, open, correction.more - current.slot, correction.again)
            correction.again != null -> askAgain(correction.again)
            current != null -> ask(current)
        }
    }

    /**
     * Takes a value over, and those of later questions that were said with it ([more]), and asks the
     * next question - or the confirmation question.
     */
    private fun applyAnswer(current: AssistantStep, value: String, more: Map<String, String> = emptyMap(), again: AssistantStep? = null) {
        val old = values[current.slot] ?: replaced[current.slot]
        val changed = setOfNotNull(current.slot.takeIf { it == reopened && old != null && old != value })
        (mapOf(current.slot to value) + more).forEach { (slot, said) ->
            values[slot] = said
            if (slot !in answered) answered += slot
        }
        step = null
        reopened = null

        val running = flow ?: return
        val next = running.next(values)

        // Said beside the answer and not asked for: shown, as what the first sentence brings is.
        if (more.isNotEmpty() && next != null) postTaken(running, more.keys)
        if (again != null) askAgain(again) else if (next != null) ask(next) else askConfirmation(changed)
    }

    /**
     * One question back: the last answer is discarded and asked again.
     *
     * A value that was opened from the finished summary is left as it was, and the summary is back. No other
     * answer is lost for having looked at it - and nobody would notice: what was said without being asked
     * for is never asked for again.
     *
     * Before the first question there is nothing to go back to but what was before the operation.
     */
    private fun goBack() {
        val running = flow ?: return
        val open = step
        val old = open?.slot?.takeIf { it == reopened }?.let { values[it] ?: replaced[it] }
        val last = if (open != null && old != null) null else answered.removeLastOrNull() ?: return cancel()

        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = UiText.StringResource(R.string.assistant_step_back)
            )
        )
        if (open != null && old != null) return applyAnswer(open, old)
        if (last == null) return

        values.remove(last)?.let { replaced[last] = it }
        awaitingConfirm = false
        step = null
        reopened = null

        (running.stepFor(last, values) ?: running.next(values))?.let { ask(it) }
    }

    /**
     * Fetches the information and puts the summary up.
     *
     * @param changed the values that have just been put right.
     */
    private fun askConfirmation(changed: Set<String> = emptySet()) {
        val running = flow ?: return
        dropCompletions()

        viewModelScope.launch {
            think(UiText.StringResource(R.string.assistant_checking))
            // A copy: whoever cancels meanwhile empties the values, and the app may still be reading them.
            running.beforeSummary(values.toMap())
            stopThinking()
            // Cancelled meanwhile: a summary of nothing would wait for a confirmation for ever.
            if (flow !== running) return@launch

            awaitingConfirm = true
            // "Passt das so?" is a question too - the field says that a "ja" answers it.
            _state.update { it.copy(isAnswering = true) }

            // The summary becomes a card: what is about to be sent, by name, with its state and
            // its own send button. The two buttons move **into** it - under the message they were
            // two chips among others, and the one that sends looked like the one that asks
            // something else.
            val skill = catalog.byJob(running.job)

            _state.update { it.copy(messages = it.messages.withoutEarlierSummaries()) }
            post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = UiText.StringResource(if (changed.isEmpty()) R.string.assistant_confirm_question else R.string.assistant_confirm_changed),
                    summary = running.summary(values).map { if (it.slot in changed) it.copy(isChanged = true) else it },
                    summaryTitle = skill?.let { UiText.StringResource(it.titleRes) },
                    summaryBadge = UiText.StringResource(R.string.assistant_badge_draft),
                    summaryIcon = skill?.icon,
                    summaryFootnote = UiText.StringResource(R.string.assistant_confirm_footnote),
                    summaryConfirm = AssistantChip(
                        id = CHIP_CONFIRM,
                        label = running.confirmLabel,
                        action = AssistantChipAction.Confirm
                    ),
                    summaryCancel = cancelChip()
                )
            )
        }
    }

    /**
     * These messages without the values of the running operation, for what takes their place: the next summary, or the
     * answer that it is done. Each of the lists would say the same once more.
     *
     * A question that was answered in words stays, so that a "ja" still answers something.
     */
    private fun List<AssistantMessage>.withoutEarlierSummaries(): List<AssistantMessage> = mapIndexedNotNull { at, message ->
        when {
            message.id < begunAt || message.summary.isEmpty() -> message
            message.summaryConfirm != null && getOrNull(at + 1)?.role == AssistantRole.USER -> message.copy(
                summary = emptyList(), summaryTitle = null, summaryBadge = null, summaryIcon = null, summaryFootnote = null,
                summaryConfirm = null, summaryCancel = null, isSettled = true
            )
            else -> null
        }
    }

    /** "Ja", "speichern", "passt" - or the opposite. */
    private fun confirmFromText(line: AssistantLine) {
        val answer = line.answer
        when {
            answer is AssistantLine.Answer.Correction -> applyCorrection(null, answer)
            answer is AssistantLine.Answer.Again -> askAgain(answer.step)
            line.confirms -> {
                line.request?.let { waiting.addLast(it.skill to it.said) }
                confirm()
            }

            line.cancels -> cancel()

            else -> post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = UiText.StringResource(R.string.assistant_confirm_question),
                    chips = listOf(
                        AssistantChip(
                            id = CHIP_CONFIRM,
                            label = flow?.confirmLabel
                                ?: UiText.StringResource(R.string.assistant_action_create),
                            action = AssistantChipAction.Confirm
                        ),
                        cancelChip()
                    )
                )
            )
        }
    }

    /** Sends the prepared operation. */
    private fun confirm() {
        val running = flow ?: return
        awaitingConfirm = false

        // From this moment on, and with what stands there now: the first line below may run a moment later.
        isSending = true
        val given = values.toMap()
        val before = resets
        // Nothing in it is asked again once it is done.
        val sent = running.summary(given).map { it.copy(slot = null) }

        viewModelScope.launch {
            think(UiText.StringResource(R.string.assistant_saving))
            val result = try {
                running.submit(given)
            } finally {
                isSending = false
            }
            stopThinking()
            // The conversation may have been put away meanwhile. Somebody still has to know what became of it,
            // but nothing goes on from there.
            val isCurrent = before == resets

            val skill = catalog.byJob(running.job)
            // What is saved is not taken back by saying what was meant.
            if (result.success) {
                heard = null
                heardBefore = null
            }

            if (result.success) done += nextId
            // What waited for the OK is done now: the answer says so, and what it does not name stands under it. After a
            // failure the summary stays, it is what is sent the next time.
            if (result.success && isCurrent) _state.update { it.copy(messages = it.messages.withoutEarlierSummaries()) }
            post(
                AssistantMessage(
                    id = nextId++,
                    role = AssistantRole.BOT,
                    text = result.text,
                    summary = if (result.success) sent else emptyList(),
                    tone = result.tone(),
                    icon = skill?.icon,
                    chips = buildList {
                        if (result.success) {
                            // The operation knows what it created; the skill knows only its
                            // module. So its target takes precedence.
                            result.route?.let { add(openTargetChip(it)) }
                                ?: skill?.let { add(openChip(it)) }
                            skill?.let {
                                add(
                                    AssistantChip(
                                        id = CHIP_AGAIN,
                                        label = UiText.StringResource(
                                            R.string.assistant_action_again
                                        ),
                                        action = AssistantChipAction.StartSkill(it.id)
                                    )
                                )
                            }
                            result.undo?.let { add(undoChip(it)) }
                        } else if (isCurrent) {
                            // The attempt stays alive: whoever mistyped one digit should be able
                            // to repeat it without answering everything again.
                            add(
                                AssistantChip(
                                    id = CHIP_CONFIRM,
                                    label = UiText.StringResource(R.string.assistant_action_retry),
                                    action = AssistantChipAction.Confirm
                                )
                            )
                            add(cancelChip())
                        }
                    }
                )
            )

            if (result.success && isCurrent) {
                reset()
                goOn()
            }
        }
    }

    /**
     * Green for what was carried out, the plain answer for what was only looked up, the negative
     * tone for what failed or found bad news.
     */
    private fun AssistantJobResult.tone(writes: Boolean = true): AssistantTone = when {
        !success || isAlert -> AssistantTone.ERROR
        writes -> AssistantTone.SUCCESS
        else -> AssistantTone.ANSWER
    }

    /**
     * Answers a greeting by name, with the first suggestions of the welcome pane and the way to
     * everything else - as many as after "not understood", not the whole list.
     *
     * The context is left alone: a "Hallo" in the middle of an operation interrupts nothing.
     */
    private fun greet() {
        val name = _state.value.userName
        val (plain, named) = AssistantSmallTalkReply.greeting(clock())

        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = if (name.isEmpty()) {
                    UiText.StringResource(plain)
                } else {
                    UiText.StringResource(named, name)
                },
                icon = AssistantIcon.GREETING,
                chips = catalog.starters
                    .filter { it.isOffered(isDemo) }
                    .take(MAX_GREETING_CHIPS)
                    .map { skillChip(it) } + listOfNotNull(helpCatalogChip())
            )
        )
    }

    /**
     * Answers a goodbye - with its own words, not a hello ("Gute Nacht" was once answered "Hallo Max!"). No chips:
     * whoever says goodbye is done.
     *
     * @param ended what ended with it, see [leave].
     */
    private fun sayGoodbye(ended: UiText?) {
        val name = _state.value.userName
        val (plain, named) = AssistantSmallTalkReply.farewell(clock())
        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = if (name.isEmpty()) UiText.StringResource(plain) else UiText.StringResource(named, name),
                icon = AssistantIcon.GREETING,
                divider = ended
            )
        )
    }

    /** What the few words of a greeting are for whoever answers them. */
    private val AssistantSmallTalk.topic: AssistantItself.Topic
        get() = when (this) {
            AssistantSmallTalk.GREETING -> AssistantItself.Topic.HELLO
            AssistantSmallTalk.FAREWELL -> AssistantItself.Topic.BYE
            AssistantSmallTalk.THANKS -> AssistantItself.Topic.THANKS
        }

    /** The wording of this turn - see [AssistantVariation]. */
    private fun varied(wordings: List<Int>): Int = AssistantVariation.pick(nextId, wordings)

    /** The hour the replies are chosen by - on the clock of the host ([Assistant.clock]). */
    private fun clock(): LocalTime = LocalTime.now(Assistant.clock())

    /** Answers what was said about the assistant and not about the app - what was spoken of before still is. */
    private fun answerAboutItself(topics: List<AssistantItself.Topic>, said: String) {
        misses = 0
        if (AssistantItself.Topic.NEW in topics) return onRestartClick()
        // "Das hab ich nicht gemeint" is the button under the answer, said - and mostly why somebody swears at it.
        val wrong = _state.value.messages.lastOrNull { it.role == AssistantRole.BOT }?.takeIf { it.heard != null }
        val isAngry = AssistantItself.Topic.RUDE in topics
        if (wrong != null && (isAngry || AssistantItself.Topic.WRONG in topics)) return askWhatWasMeant(wrong, isAngry)
        topics.firstOrNull { it.isSocial }?.let { return answerSocially(it) }

        heard = AssistantHeard(said, skillId = "")
        val starters = catalog.starters.filter { it.isOffered(isDemo) }.take(MAX_GREETING_CHIPS).map { skillChip(it) }
        topics.forEach { post(AssistantItselfReply.message(nextId++, it, _state.value.canSpeak, starters)) }
    }

    /**
     * Answers what was said as to a person: it interrupts nothing either.
     *
     * @param ended what ended with it, see [leave].
     */
    private fun answerSocially(topic: AssistantItself.Topic, ended: UiText? = null) {
        val messages = _state.value.messages
        val newest = messages.lastOrNull { it.role == AssistantRole.BOT }
        val place = when {
            step != null || awaitingConfirm ->
                if (answered.isEmpty() && reopened == null) AssistantSocialReply.Place.ASKED else AssistantSocialReply.Place.ASKED_ON
            newest != null && newest.id == newestDone()?.id && newest.chips.any { it.action is AssistantChipAction.Undo } -> AssistantSocialReply.Place.DONE
            else -> AssistantSocialReply.Place.FREE
        }
        when {
            topic == AssistantItself.Topic.BYE -> sayGoodbye(ended)
            topic == AssistantItself.Topic.HELLO && !place.isAsked -> greet()
            else -> post(AssistantSocialReply.message(nextId++, topic, place, messages, ZonedDateTime.now(Assistant.clock())).copy(divider = ended))
        }
    }

    /** Ends the running operation for something that leaves no room for it, and answers that. */
    private fun leave(topic: AssistantItself.Topic) {
        val name = _state.value.topic
        reset()
        waiting.clear()
        context = context.forgotten()
        // Whoever is in need is not told what became of a note.
        answerSocially(topic, ended = if (topic == AssistantItself.Topic.NEED) null else cancelledDivider(name))
    }

    /**
     * Cancels the running operation.
     *
     * The conversation goes on, but the operation does not: a line across it says what ended.
     * The buttons it left behind are laid down by [post].
     */
    private fun cancel() {
        val topic = _state.value.topic
        // Called off at its first question, it was hardly what was meant.
        val wrong = heard ?: heardBefore
        reset()
        heard = wrong.takeIf { waiting.isEmpty() }
        context = context.forgotten()

        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                divider = cancelledDivider(topic),
                // Only this one was called off, not what the sentence asked for besides.
                text = UiText.StringResource(
                    if (waiting.isEmpty()) R.string.assistant_cancelled else R.string.assistant_cancelled_one
                ),
                chips = catalog.starters
                    .filter { waiting.isEmpty() && it.isOffered(isDemo) }
                    .map { skillChip(it) }
            )
        )
        viewModelScope.launch { goOn() }
    }

    /** The line across the conversation that says what ended here. */
    private fun cancelledDivider(topic: UiText?): UiText =
        topic?.let { UiText.StringResource(R.string.assistant_cancelled_divider, it) } ?: UiText.StringResource(R.string.assistant_cancelled_divider_plain)

    /** Shows an answer from the help catalogue. */
    private fun showHelp(helpIndex: Int, echo: Boolean = true) {
        val entry = index.help.getOrNull(helpIndex) ?: return
        context = context.forgotten()

        if (echo) addUser(UiText.DynamicString(entry.title))
        val skill = entry.skillId?.let(catalog::byId)?.takeIf { it.isOffered(isDemo) }
        explain(AssistantUnderstanding.Explain(entry = entry, skill = skill))
    }

    /**
     * What is possible inside a module.
     *
     * For **every** module, not only the ones with an entry in the help catalogue: the list holds
     * the catalogue's answers where there are any, otherwise what the assistant can do in that
     * module. A module without help would be indistinguishable, to the user, from a module without
     * a purpose.
     */
    private fun showModuleHelp(skillId: String, echo: Boolean = true) {
        val skill = catalog.byId(skillId) ?: return
        if (!skill.isOffered(isDemo)) return
        context = context.forgotten()
        val module = skill.module
        val topics = AssistantEngine.moduleHelp(skill, index)

        if (echo) addUser(moduleHelpLabel(skill))

        val related = module?.let { catalog.byModule(it) }.orEmpty()
            .filter { it.isOffered(isDemo) }

        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = UiText.StringResource(skill.titleRes),
                icon = skill.icon,
                chips = if (topics.isEmpty()) {
                    // The screen itself is one of them, and its row opens it.
                    related.map(::choiceOf).ifEmpty { listOf(openChip(skill)) }
                } else {
                    topics.map { helpChip(it).copy(description = NOTHING) } + openChip(skill) +
                        related.filter { it.ability != AssistantAbility.OPEN }.map(::skillChip)
                }
            )
        )
    }

    /** An explanation from the help catalogue. */
    private fun explain(result: AssistantUnderstanding.Explain) {
        val skill = result.skill

        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = UiText.DynamicString(result.entry.title),
                bullets = result.entry.lines.map { UiText.DynamicString(it) } + locationOf(skill),
                icon = skill?.icon,
                chips = buildList {
                    skill?.let { add(openChip(it)) }
                    skill?.let { current ->
                        catalog.skills
                            .filter {
                                it.module != null && it.module == current.module &&
                                        it.ability != AssistantAbility.OPEN
                            }
                            .filter { it.isOffered(isDemo) }
                            .forEach { add(skillChip(it)) }
                    }
                    addAll(result.more.map(::helpChip))
                }
            )
        )
    }

    private fun helpChip(entry: AssistantHelpEntry) = index.help.indexOf(entry).let { position ->
        AssistantChip(id = CHIP_HELP + position, label = UiText.DynamicString(entry.title), action = AssistantChipAction.ShowHelp(position))
    }

    /** The display was closed. */
    fun onDetailDismiss() = _state.update { it.copy(detail = null) }

    /** Opens the screen of a skill. */
    /**
     * Adds the host's glimpse of [skill]'s screen to the offer [offer] that stands already (see
     * [com.nmd.assistantkit.core.AssistantHost.preview]).
     *
     * **Why afterwards.** The offer needs nothing from the backend and is posted at once; the
     * glimpse may take a moment, and an answer that waited for it would make the quickest
     * question of all the slowest one. When it is there it joins the answer it belongs to - and
     * a host that is slow, fails or has nothing leaves the offer exactly as it was.
     */
    private fun loadPreview(skill: AssistantSkill, offer: Long) {
        viewModelScope.launch {
            val preview = try {
                withTimeoutOrNull(PREVIEW_TIMEOUT) { Assistant.host().preview(skill) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (preview == null || preview.isEmpty) return@launch

            _state.update { state ->
                state.copy(messages = state.messages.map { if (it.id == offer) it.copy(preview = preview) else it })
            }
        }
    }

    private fun open(skillId: String) {
        val skill = catalog.byId(skillId)?.let(::offeredNow) ?: return
        val route = skill.route ?: return
        context = context.forgotten()
        pendingRun = null
        viewModelScope.launch { _events.emit(AssistantEvent.Open(route)) }
    }

    /**
     * The skill a chip names - or its counterpart, if the session changed since the chip was drawn.
     *
     * **An earlier answer must not turn into a dead button**: "Portal"
     * offered the module while signed in; after the portal sign-out the same chip did nothing,
     * because the module is no longer offered and the sign-in stands in for it. The chip then leads
     * where a new question would lead - to the sign-in, and after signing in the other way round
     * (see [AssistantSkill.standsInFor]).
     */
    private fun offeredNow(skill: AssistantSkill): AssistantSkill? {
        if (skill.isOffered(isDemo)) return skill

        val counterpart = catalog.skills.firstOrNull { it.standsInFor == skill.id }
            ?: skill.standsInFor?.let(catalog::byId)
        return counterpart?.takeIf { it.isOffered(isDemo) }
    }

    // ------------------------------------------------------------------- building blocks

    /**
     * Everything the assistant can do, in three blocks.
     *
     * **Why by what it does to you and not by module.** Somebody opening this list is not asking
     * "which screen is this in" - they are asking whether the assistant does the thing for them,
     * tells them the answer, or only takes them there. Those three are genuinely different
     * promises, and grouping by them is the only grouping that answers the question that was asked.
     */
    fun capabilityGroups(): List<AssistantCapabilityGroup> {
        val available = catalog.skills.filter { it.isOffered(isDemo) }

        val doers = available.filter { it.ability == AssistantAbility.FLOW || it.confirms }
        val tellers = available.filter {
            it.ability != AssistantAbility.OPEN && it !in doers
        }
        val openers = available.filter { it.ability == AssistantAbility.OPEN }

        return listOf(
            AssistantCapabilityGroup(
                title = UiText.StringResource(R.string.assistant_capabilities_group_do),
                hint = UiText.StringResource(R.string.assistant_capabilities_group_do_hint),
                entries = doers.map(::suggestionOf)
            ),
            AssistantCapabilityGroup(
                title = UiText.StringResource(R.string.assistant_capabilities_group_show),
                hint = UiText.StringResource(R.string.assistant_capabilities_group_show_hint),
                entries = tellers.map(::suggestionOf)
            ),
            AssistantCapabilityGroup(
                title = UiText.StringResource(R.string.assistant_capabilities_group_open),
                hint = UiText.StringResource(R.string.assistant_capabilities_group_open_hint),
                entries = openers.map(::suggestionOf)
            )
        ).filter { it.entries.isNotEmpty() }
    }

    /** A skill as it appears on a card or in a row. */
    private fun suggestionOf(skill: AssistantSkill) = AssistantSuggestion(
        skillId = skill.id,
        title = UiText.StringResource(skill.titleRes),
        description = UiText.StringResource(skill.descriptionRes),
        icon = skill.icon
    )

    private fun starterSuggestions(): List<AssistantSuggestion> =
        catalog.starters
            .filter { it.isOffered(isDemo) }
            .map(::suggestionOf)

    private fun skillChip(skill: AssistantSkill) = AssistantChip(
        id = skill.id,
        label = UiText.StringResource(skill.titleRes),
        action = AssistantChipAction.StartSkill(skill.id),
        icon = skill.icon
    )

    /** One of several things that may have been meant: its name, and what it does. */
    private fun choiceOf(skill: AssistantSkill) =
        skillChip(skill).copy(description = UiText.StringResource(skill.descriptionRes))

    /** Answer a reference with the host's current route, never a path copied into the catalogue. */
    private fun showLocation(skillId: String, origin: AssistantMessage?) {
        val skill = catalog.byId(skillId)?.takeIf { it.isOffered(isDemo) }
        context = origin?.conversationContext ?: context.forgotten()
        post(
            AssistantMessage(
                id = nextId++,
                role = AssistantRole.BOT,
                text = locationOf(skill).firstOrNull()
                    ?: UiText.StringResource(R.string.assistant_location_unavailable),
                icon = skill?.icon,
                chips = skill?.let { listOf(openChip(it)) }.orEmpty()
            )
        )
        selectedResult = null
    }

    /**
     * The line that says where a capability is drawn, or nothing.
     *
     * It stands under the answer and not in it: whoever wanted the screen has it already, and
     * whoever wanted to know the way reads one line more (see
     * [com.nmd.assistantkit.core.AssistantHost.locationOf]).
     */
    private fun locationOf(skill: AssistantSkill?): List<UiText> {
        if (skill == null || !Assistant.isInstalled) return emptyList()
        return listOfNotNull(Assistant.host().locationOf(skill))
    }

    private fun openChip(skill: AssistantSkill) = AssistantChip(
        id = skill.id + CHIP_OPEN,
        label = UiText.StringResource(R.string.assistant_action_open),
        action = AssistantChipAction.OpenSkill(skill.id)
    )

    /** "Show" - open the same display once more. */
    private fun showDetailChip(detail: AssistantDetail) = AssistantChip(
        id = CHIP_SHOW_DETAIL,
        label = UiText.StringResource(R.string.assistant_action_show),
        action = AssistantChipAction.ShowDetail(detail)
    )

    /** "Open", but onto the place the operation just created. */
    private fun openTargetChip(route: Any) = AssistantChip(
        id = CHIP_OPEN_TARGET,
        label = UiText.StringResource(R.string.assistant_action_open),
        action = AssistantChipAction.OpenTarget(route)
    )

    private fun undoChip(undo: suspend () -> AssistantJobResult, label: Int = R.string.assistant_action_undo) = AssistantChip(
        id = CHIP_UNDO,
        label = UiText.StringResource(label),
        action = AssistantChipAction.Undo(undo)
    )

    private fun retryChip(skill: AssistantSkill) = AssistantChip(
        id = skill.id + CHIP_RETRY,
        label = UiText.StringResource(R.string.assistant_action_retry),
        action = AssistantChipAction.StartSkill(skill.id),
        leads = true
    )

    /**
     * "Was kann ich in „Notizen“ machen?" - the module help for a skill. It names the page: under
     * an offer that already shows entries, a bare "there" reads as a question about those.
     */
    private fun moduleHelpChip(skill: AssistantSkill): AssistantChip? {
        if (skill.module == null) return null

        return AssistantChip(
            id = skill.id + CHIP_MODULE_HELP,
            label = moduleHelpLabel(skill),
            action = AssistantChipAction.ModuleHelp(skill.id)
        )
    }

    private fun moduleHelpLabel(skill: AssistantSkill) = UiText.StringResource(
        R.string.assistant_action_module_help,
        UiText.StringResource(skill.titleRes)
    )

    /**
     * "Alle Hilfethemen" - only where the host has a help catalogue to open. A host without one
     * would get a chip that does nothing.
     */
    private fun helpCatalogChip(): AssistantChip? = catalog.byId(ID_HELP_CATALOG)?.let {
        AssistantChip(
            id = CHIP_CATALOG,
            label = UiText.StringResource(R.string.assistant_action_all_topics),
            action = AssistantChipAction.OpenSkill(ID_HELP_CATALOG)
        )
    }

    /**
     * "Contact" - the last link of the chain, after the catalogue. It never leads: beside a green
     * "Alle Hilfethemen" two filled chips said nothing about which one is meant.
     */
    private fun contactChip(): AssistantChip? = catalog.byId(ID_CONTACT)?.let {
        AssistantChip(
            id = CHIP_CONTACT,
            label = UiText.StringResource(R.string.toolbar_title_contact),
            action = AssistantChipAction.OpenSkill(ID_CONTACT),
            leads = false
        )
    }

    private fun cancelChip() = AssistantChip(
        id = CHIP_CANCEL,
        label = UiText.StringResource(R.string.action_cancel),
        action = AssistantChipAction.Cancel
    )

    private fun addUser(text: UiText) {
        // The first thing said begins the conversation - see [conversationId].
        if (conversationId == 0L) conversationId = System.currentTimeMillis()
        heardBefore = heard
        heard = null
        post(AssistantMessage(id = nextId++, role = AssistantRole.USER, text = text))
    }

    private fun post(message: AssistantMessage) {
        if (message.role == AssistantRole.BOT) {
            selectedResult = null
            pendingRun = pendingRun?.takeIf { pending ->
                message.chips.any { (it.action as? AssistantChipAction.RunSkill)?.skillId == pending.skill.id }
            }
        }
        val stored = if (message.role == AssistantRole.BOT) {
            message.copy(conversationContext = message.conversationContext ?: context, heard = message.heard ?: heard)
        } else message
        // **A new answer lays the step buttons above it down.** They only ever count on the latest
        // answer (see [isOnCurrentStep]) - yet "Morgen" under an answered or cancelled question
        // stood there as alive as the suggestions under the new one, and tapping it only earned
        // the stale-step hint. That hint itself is no new answer.
        val settles = stored.role == AssistantRole.BOT &&
                (stored.text as? UiText.StringResource)?.resId != R.string.assistant_stale_step
        _state.update { state ->
            val earlier = if (settles) state.messages.map { it.settled() } else state.messages
            state.copy(messages = earlier + stored)
        }
    }

    /** This message with its step buttons laid down - unchanged when it has none. */
    private fun AssistantMessage.settled(): AssistantMessage {
        val isBound = summaryConfirm != null || summaryCancel != null ||
                chips.any { it.action.isStepBound }
        return if (isBound && !isSettled) copy(isSettled = true) else this
    }

    private fun think(text: UiText) = _state.update {
        it.copy(isThinking = true, thinkingText = text, isInputEnabled = false)
    }

    private fun stopThinking() = _state.update {
        it.copy(isThinking = false, thinkingText = null, isInputEnabled = true)
    }

    private fun reset() {
        resets++
        pendingRun = null
        choice = null
        borrowed.clear()
        heard = null
        heardBefore = null
        selectedResult = null
        dropCompletions()
        _state.update { it.copy(topic = null, isAnswering = false) }
        flow = null
        step = null
        awaitingConfirm = false
        values.clear()
        answered.clear()
        replaced.clear()
        reopened = null
        // Nobody waits for the answer any more. Last, as it may go on at once with what stands here.
        looking?.complete(Unit)
    }

    private companion object {

        /** How many words an answer to a question of the assistant's own has at most. */
        const val SHORT_REPLY = 3

        /** A row of a list whose name says it all. */
        val NOTHING = UiText.DynamicString("")

        /** The hand-written wordings of the answers said most often - see [AssistantVariation]. */
        val OPEN_OFFER = listOf(
            R.string.assistant_open_offer, R.string.assistant_open_offer_2, R.string.assistant_open_offer_3
        )
        val DID_YOU_MEAN = listOf(
            R.string.assistant_did_you_mean, R.string.assistant_did_you_mean_2,
            R.string.assistant_did_you_mean_3
        )
        val NOT_UNDERSTOOD = listOf(
            R.string.assistant_not_understood, R.string.assistant_not_understood_2,
            R.string.assistant_not_understood_3
        )

        /**
         * How long a left conversation is taken up again. Long enough to look at the news it
         * opened and come back; short enough that the next morning starts with a clean page.
         */
        const val RESUME_WINDOW_MILLIS = 30L * 60L * 1000L

        /** The block everything without a category falls into. */
        const val CATEGORY_OTHER = "other"

        /** How many example sentences the welcome pane offers. */
        const val EXAMPLE_COUNT = 2


        /**
         * A short pause before the answer.
         *
         * Not decoration: an answer appearing in the same frame as the question reads as a fault -
         * the user never sees their own sentence being sent. A moment later the same text reads as
         * an answer. It is the least a reading takes, not something added to it (see [atLeast]),
         * and short enough to feel immediate.
         */
        const val THINKING_MILLIS = 150L

        /** How long the screen has to itself before the models start learning. */
        const val WARM_UP_MILLIS = 600L

        /** How long a letter has to stand before anything is offered for it. */
        const val COMPLETE_MILLIS = 120L

        /** How many readings are offered in place of the wrong one. */
        const val MAX_OTHERS = 4
        const val CHIP_COMPLETION = "_completion_"

        /** How long nothing more has to be said until it is kept: an answer is often two messages. */
        const val KEEP_MILLIS = 300L

        /** How many conversations the history shows before its end is reached. */
        const val HISTORY_PAGE = 50

        /** After this many failed attempts the way leads into the catalogue. */
        const val MISSES_BEFORE_FALLBACK = 2

        const val MAX_GREETING_CHIPS = 4

        const val CHIP_OPEN = "_open"
        const val CHIP_OPEN_TARGET = "_open_target"
        const val CHIP_SHOW_DETAIL = "_show_detail"

        /** How long the glimpse of a screen may take before the offer stays without it. */
        val PREVIEW_TIMEOUT = 8_000.milliseconds
        const val CHIP_RUN = "_run"
        const val CHIP_RETRY = "_retry"
        const val CHIP_UNDO = "_undo"
        const val CHIP_PICK = "_pick"
        const val CHIP_DATE = "_date"
        const val CHIP_TIME = "_time"
        const val CHIP_SKIP = "_skip"
        const val CHIP_MODULE_HELP = "_module_help"
        const val CHIP_HELP = "help_"

        /** A tap is not a guess: what the user chose themselves is carried out as chosen. */
        const val CERTAIN = 1f

        const val CHIP_CONFIRM = "confirm"
        const val CHIP_CANCEL = "cancel"
        const val CHIP_BACK = "back"
        const val CHIP_AGAIN = "again"
        const val CHIP_CATALOG = "catalog"
        const val CHIP_CONTACT = "contact"

    }
}