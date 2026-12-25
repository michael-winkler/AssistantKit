package com.nmd.assistantkit.ui.models

import com.nmd.assistantkit.core.AssistantContext
import com.nmd.assistantkit.core.AssistantConversation
import com.nmd.assistantkit.core.AssistantDetail
import com.nmd.assistantkit.core.AssistantHighlight
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantJobResult
import com.nmd.assistantkit.core.AssistantLesson
import com.nmd.assistantkit.flow.AssistantOption
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import androidx.annotation.VisibleForTesting
import kotlin.random.Random

/** Who is speaking. */
enum class AssistantRole {

    /** The user - on the right, in the brand colour. */
    USER,

    /** The assistant - on the left, on a quiet ground. */
    BOT
}

/** How an answer of the assistant is meant; it colours text and icon. */
enum class AssistantTone {

    /** Information, a question, an explanation. */
    NEUTRAL,

    /** Something worked - a booking stands, a request has been filed. */
    SUCCESS,

    /**
     * What was looked up - remaining leave, whether a working time runs. Set apart from the
     * conversation like a result, but not in the success green: "Nein, gerade läuft keine
     * Arbeitszeit" in green read as good news. Not [NEUTRAL], because a
     * "ja" after it agrees to nothing (see AssistantReplyResolver).
     */
    ANSWER,

    /** Something failed. */
    ERROR
}

/**
 * Where in an operation the question stands.
 *
 * **Why this is shown.** Whoever answers the third question without knowing how many are still
 * coming gives up. "Step 3 of 7" answers the one question every operation raises: how much longer
 * is this going to take?
 *
 * @property current The question being asked, counted from 1.
 * @property total How many questions there are in total.
 */
data class AssistantProgress(val current: Int, val total: Int) {

    /** The share for the bar - never above one, even when a question is asked twice. */
    val fraction: Float
        get() = if (total <= 0) 0f else (current.toFloat() / total).coerceIn(0f, 1f)
}

/** What a tapped suggestion does. */
sealed interface AssistantChipAction {

    /** Like something the user typed - the text goes through the same reading. */
    data class Ask(val query: String) : AssistantChipAction

    /** The answer to the question an operation just asked. */
    data class Answer(val value: String, val label: UiText) : AssistantChipAction

    /** Opens the screen of a skill. */
    data class OpenSkill(val skillId: String) : AssistantChipAction

    /** Shows the menu path for a skill offered by the last answer. */
    data class LocateSkill(val skillId: String) : AssistantChipAction

    /**
     * Opens one particular screen - not the one that belongs to the skill.
     *
     * For everything that **created** something: after a booking, "Open" leads to exactly that
     * booking and not into an empty new form. Which place that is, is known only to the operation
     * that created it (see `AssistantJobResult.route`).
     */
    data class OpenTarget(val route: Any) : AssistantChipAction

    /** Runs a skill or begins its operation. */
    data class StartSkill(val skillId: String) : AssistantChipAction

    /**
     * Runs a skill **after** the user has said yes to the confirmation.
     *
     * An action of its own rather than a second [StartSkill]: otherwise it would loop, because the
     * assistant would ask again before every start.
     */
    data class RunSkill(val skillId: String) : AssistantChipAction

    /**
     * Opens the sheet an answer brought with it again.
     *
     * The sheet is shown once by itself and then closed; the chip stays behind in the
     * conversation, so an answer from ten messages ago can be looked at again without asking for
     * it a second time. It carries the data rather than an id, because the answer it belongs to
     * is the only place that data ever lived.
     */
    data class ShowDetail(val detail: AssistantDetail) : AssistantChipAction

    /** Shows an answer from the help catalogue. */
    data class ShowHelp(val helpIndex: Int) : AssistantChipAction

    /**
     * Shows what is possible inside a module.
     *
     * It exists for **every** module - including those the help catalogue has no answer for (yet).
     * Then it says what the module is for and what the assistant can do inside it.
     */
    data class ModuleHelp(val skillId: String) : AssistantChipAction

    /** Opens one of the assistant's own panes. */
    data class OpenSheet(val sheet: AssistantSheet) : AssistantChipAction

    /** Opens the choice with a search - for long lists. */
    data object OpenPicker : AssistantChipAction

    /** Opens the date picker. */
    data object OpenDatePicker : AssistantChipAction

    /** Opens the time picker. */
    data object OpenTimePicker : AssistantChipAction

    /**
     * Takes back what the message it stands under says was done (see `AssistantJobResult.undo`).
     *
     * It carries what does so for the reason [ShowDetail] carries its data.
     */
    data class Undo(val undo: suspend () -> AssistantJobResult) : AssistantChipAction

    /** Tells another joke. */
    data object TellJoke : AssistantChipAction

    /** One question back - the last answer is discarded. */
    data object Back : AssistantChipAction

    /** Sends the prepared operation. */
    data object Confirm : AssistantChipAction

    /** Cancels the running operation. */
    data object Cancel : AssistantChipAction
}

/**
 * A tappable suggestion under a message.
 *
 * @property leads Whether this is the one suggestion that is meant, drawn in the brand green.
 * `null` leaves it to the kind of action (see `AssistantChipsRow`); `true` takes the lead from all
 * others in the row - "Noch einmal versuchen" after a failure, which the action kind alone left
 * plain beside a green "Alle Hilfethemen".
 * @property description What it does, in a line. With one it is a row of the answer's own list - the name, and under it
 * this line - and not a button below the answer (see `AssistantChoiceCard`).
 */
data class AssistantChip(
    val id: String,
    val label: UiText,
    val action: AssistantChipAction,
    val icon: AssistantIcon? = null,
    val leads: Boolean? = null,
    val description: UiText? = null
)

/**
 * A suggestion on the welcome pane.
 *
 * Unlike a chip it carries an icon and a description: before the first sentence the user does not
 * yet know what the assistant can do at all, and a name plus one line saying how it works helps
 * more there than a single word in a row of chips.
 *
 * @property query the sentence the skill reads when this is tapped - the example question as it
 * stands on screen, so that the dates in it count. Empty for an entry that is only a skill's name.
 */
data class AssistantSuggestion(
    val skillId: String,
    val title: UiText,
    val description: UiText,
    val icon: AssistantIcon,
    val query: String = ""
)

/**
 * One message in the conversation.
 *
 * Everything the screen draws stands here - text, tone, bullet points, progress, summary and
 * suggestions. The screen only decides how it looks; **what** is said is decided by the ViewModel.
 *
 * @property id Consecutive, so the list has stable keys.
 * @property bullets The bullet points of an explanation - the same shape the help text has in the
 * catalogue.
 * @property summary The lines of a summary; a line carrying a `slot` can be tapped and corrected
 * on its own.
 * @property text The whole answer as a sentence. It is read out, copied and kept; drawn is of it what the value or the
 * rows beside it do not say already (see `AssistantOnce`).
 * @property highlight The one value the answer is about - a date, a balance. It stands in the
 * conversation itself, because making somebody open a sheet for a single line is a detour.
 * @property preview The first rows of what the answer found, drawn in the answer itself (see
 * `AssistantPreviewCard`); the whole of it opens behind "Alle anzeigen".
 * @property summaryTitle Turns the summary into a **card**: what is about to be sent, by name. With
 * it come the badge, the footnote and the two buttons; without it the lines stand plainly, which is
 * what the "I have already filled this in" message wants.
 * @property summaryBadge The state of what is being summarised - "Entwurf", as long as nothing has
 * been sent.
 * @property summaryIcon The icon of the operation.
 * @property summaryFootnote The sentence under the buttons. It says that nothing has happened yet,
 * which is the one thing a summary has to promise.
 * @property summaryConfirm The button that sends. It stands **in** the card rather than under the
 * message: what is being confirmed and the confirming belong within one border.
 * @property summaryCancel The way out, beside it.
 * @property progress Progress inside an operation.
 * @property divider A line drawn across the conversation **above** the message, naming what ended
 * there - "Urlaub beantragen abgebrochen". What follows starts afresh, and a bubble alone did not
 * say so.
 * @property isSettled The operation this message belonged to is over. Its step buttons and the
 * summary's buttons then are gone: they looked as alive as the suggestions under the next answer, and
 * greyed out "Morgen" still stood right above the "Morgen" that was answered with it.
 * @property announces What the card right under this message is called. A message that says no more than that is not
 * drawn: "Gern, ich lege eine Notiz an." over "Notiz anlegen".
 */
data class AssistantMessage(
    val id: Long,
    val role: AssistantRole,
    val text: UiText,
    val tone: AssistantTone = AssistantTone.NEUTRAL,
    val icon: AssistantIcon? = null,
    val bullets: List<UiText> = emptyList(),
    val summary: List<AssistantSummaryRow> = emptyList(),
    val highlight: AssistantHighlight? = null,
    val preview: AssistantDetail? = null,
    val summaryTitle: UiText? = null,
    val summaryBadge: UiText? = null,
    val summaryIcon: AssistantIcon? = null,
    val summaryFootnote: UiText? = null,
    val summaryConfirm: AssistantChip? = null,
    val summaryCancel: AssistantChip? = null,
    val chips: List<AssistantChip> = emptyList(),
    val progress: AssistantProgress? = null,
    val divider: UiText? = null,
    val isSettled: Boolean = false,
    /** In-memory origin of this answer; the history keeps no executable context. */
    val conversationContext: AssistantContext? = null,
    /** What the sentence before was taken for - see [AssistantHeard]. Kept no longer than the screen. */
    val heard: AssistantHeard? = null,
    val announces: UiText? = null
)

/**
 * What a typed or spoken sentence was taken for. An answer carries it for whoever says "that is not what I
 * meant": then it is asked what was, and that is learnt.
 *
 * @property skillId The capability the sentence was read as; empty for what the assistant answers by itself.
 */
data class AssistantHeard(val sentence: String, val skillId: String)

/** Something the assistant learnt from the person, with the name and the symbol of what it means. */
data class AssistantLearnt(val lesson: AssistantLesson, val title: UiText, val icon: AssistantIcon)

/**
 * The state of the assistant.
 *
 * @property starters The suggestions of the welcome pane. They are **not** a message in the
 * conversation: as long as nothing has been said there is no conversation, there is an invitation.
 * @property isThinking The assistant is working. The screen then shows the thinking indicator -
 * **not** a spinner over everything: the conversation stays readable while work goes on below.
 * @property thinkingText What it is doing right now ("Ich rufe deine Arbeitszeiten ab …"). An
 * indicator without text only says that something takes time; with text it says why.
 * @property picker The opened choice with a search; `null` when none is open.
 * @property canSpeak Whether the device has speech recognition - without it the microphone button
 * is absent.
 * @property isInputEnabled While a call is running the input stays locked - otherwise two
 * operations would stand side by side filling the same values.
 * @property detail The display opened over the conversation; `null` when none is open. It belongs
 * in the state and not in the message: a message stays where it is, a display is opened and closed
 * again.
 * @property history The newest conversations but the one on screen, newest first - as many as the
 * list has been scrolled to.
 * @property historyCount How many there are in all.
 * @property historyQuery What the list is searched for.
 * @property historyFound What was found for it; `null` while nothing is searched for.
 * @property sheet Which of the assistant's own panes is open over the conversation.
 * @property functionFilter The chosen category in the function list; `null` shows every category.
 * @property topic What the conversation is currently about - the name of the skill that is running.
 * It stands in the header, because half way through a seven-step operation "Assistent" is no longer
 * the useful half of the answer to "where am I?".
 * @property isListening Speech input is running. The input row then gives way to the listening
 * overlay - speaking is a different mode, and a microphone that merely turned red said neither
 * whether it was hearing anything nor how to stop.
 * @property pickerSelected The value the choice with a search marks - the one taken back to be
 * answered again.
 * @property transcript What has been recognised so far, while [isListening].
 * @property isDictationClosing The person has said they are done and the last words are still on
 * their way. The buttons rest until they are there.
 * @property isAnswering A question of the assistant is open. The input then invites an **answer**
 * instead of a new question - the same field, a different job, and saying so costs one word.
 * @property completions What may be meant by what is typed so far, to be tapped instead of finished.
 * @property inputFocus Counts up whenever the input is to be written in: a sentence of one's own was put
 * back into it, to be changed.
 * @property canStop What is running only looks something up and may be called off.
 * @property learnt What was learnt from the person's own choices, newest first.
 * @property usual What this person usually asks at this time, for the welcome pane - how each of these
 * conversations began, without its lines.
 * @property topicSince The message a running operation began with: "Gern, ich lege eine Notiz an." As long as
 * it is on the screen, the header need not name the [topic] as well.
 */
data class AssistantUiState(
    val messages: List<AssistantMessage> = emptyList(),
    val starters: List<AssistantSuggestion> = emptyList(),
    val input: String = "",
    val isThinking: Boolean = false,
    val thinkingText: UiText? = null,
    val picker: List<AssistantOption>? = null,
    val pickerTitle: UiText? = null,
    val pickerSelected: String? = null,
    val datePicker: Boolean = false,
    val timePicker: Boolean = false,
    val canSpeak: Boolean = false,
    val isInputEnabled: Boolean = true,
    val detail: AssistantDetail? = null,
    val history: List<AssistantConversation> = emptyList(),
    val historyCount: Int = 0,
    val historyQuery: String = "",
    val historyFound: List<AssistantConversation>? = null,
    val sheet: AssistantSheet? = null,
    val functionFilter: String? = null,
    val topic: UiText? = null,
    val isAnswering: Boolean = false,
    val isListening: Boolean = false,
    val transcript: String = "",
    val isDictationClosing: Boolean = false,
    val completions: List<AssistantChip> = emptyList(),
    val inputFocus: Int = 0,
    val canStop: Boolean = false,
    val learnt: List<AssistantLearnt> = emptyList(),

    /**
     * The first name of whoever is signed in; empty when the app does not know it. The welcome pane
     * greets with it, as the answer to a typed "Hallo" does.
     */
    val userName: String = "",

    /** How the listening is going - see [AssistantVoiceStatus]. */
    val voice: AssistantVoiceStatus = AssistantVoiceStatus.LISTENING,

    /**
     * How loud it is right now, between `0f` and `1f`.
     *
     * It comes from the recogniser itself. The waveform used to run on a sine wave and therefore
     * looked exactly the same whether the microphone was picking up a sentence or nothing at all -
     * which is the one moment the user needs it to say something.
     */
    val voiceLevel: Float = 0f,

    /**
     * Which example sentences the welcome pane offers.
     *
     * It starts somewhere random and moves on with every new conversation, so the block shows two
     * others each time instead of the same two for ever. It lives in the state and not in the pane
     * because the pane is thrown away and rebuilt on every trip through a conversation - a draw
     * that happened there would land on a different pair with every recomposition.
     */
    val exampleSeed: Int = AssistantExamples.firstSeed(),
    val usual: List<AssistantConversation> = emptyList(),
    val topicSince: Long? = null
) {

    /** Before the first word the screen shows the welcome pane instead of an empty list. */
    val showWelcome: Boolean
        get() = messages.isEmpty()
}

/**
 * How the listening is going.
 *
 * Three states, because the row at the bottom has to say three different things: that it is
 * listening, that it heard nothing usable, and that it was not allowed to listen. What it understood
 * is no state of its own: it goes into the input field, where it can be read, put right and sent
 * like anything typed.
 */
enum class AssistantVoiceStatus {

    /** The microphone is open. */
    LISTENING,

    /** Nothing usable - no words or no microphone. */
    FAILED,

    /**
     * The microphone was refused. Said as such: "nothing understood" would send someone to speak
     * more clearly into a microphone the app was never let near.
     */
    DENIED
}

/**
 * Which of the assistant's own panes stands over the conversation.
 *
 * **Why one value and not three flags.** Two of these open at once is not a state the screen has a
 * layout for; with three booleans it is a state it can reach. One value makes it unrepresentable.
 */
enum class AssistantSheet {

    /** Everything the assistant can do, grouped - the long form of the welcome suggestions. */
    CAPABILITIES,

    /** The conversations that have ended. */
    HISTORY,

    /** How the assistant works, and what it does with what it is told. */
    HELP,

    /** What it learnt from the person's own choices - to look at, and to take back. */
    LEARNT
}

/** Where the welcome pane's draw of example sentences starts. */
object AssistantExamples {

    /**
     * For the picture tests only: the same start every time.
     *
     * The handbook and the store images were rendered with a random pair - each run showed other
     * sentences, and once a two-line one pushed the function chips half out of the store image.
     * With this set, every run draws the same pair; in the app it stays `null`.
     */
    @VisibleForTesting
    var fixedSeed: Int? = null

    /** The start of a new screen: [fixedSeed] when a picture test set it, otherwise random. */
    fun firstSeed(): Int = fixedSeed ?: Random.nextInt()
}