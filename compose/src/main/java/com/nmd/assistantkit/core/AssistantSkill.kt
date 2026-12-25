package com.nmd.assistantkit.core

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.WavingHand
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * What the assistant can do with a skill.
 *
 * There are no more than these three kinds: it takes the user to a place in the app, it does
 * something straight away, or it asks first for what it is missing.
 */
enum class AssistantAbility {

    /** Opens a screen. Needs no details. */
    OPEN,

    /** Runs straight away and answers with the result. Needs no details. */
    RUN,

    /** Asks in the conversation for the missing details and runs afterwards. */
    FLOW
}

/**
 * The icon of a skill, of an answer, or of a conversation in the history.
 *
 * **The app brings its own.** The module knows no subject - not working time, not a pallet, not a
 * ticket. Every app wears the symbols of its own modules, so it hands them in here, with the skills
 * of its catalogue and the details of its answers. Only what the conversation itself says stands in
 * the module: [HELP] for an answer that leads on, [GREETING] for a greeting, [SEARCH] for a search -
 * a face and a heart for what is said to it as to a person, and a clock, a calendar and a calculator
 * for what it answers by itself (see [AssistantFacts]).
 *
 * @property key A stable name. The history stores it and finds the icon again by it (see
 * [Assistant.icon]); two icons of one key are one and the same icon.
 * @property vector What is drawn.
 */
class AssistantIcon(val key: String, val vector: ImageVector) {

    override fun equals(other: Any?): Boolean = other is AssistantIcon && other.key == key

    override fun hashCode(): Int = key.hashCode()

    override fun toString(): String = "AssistantIcon($key)"

    companion object {

        /** An answer that leads on - and the face of the assistant where nothing else is known. */
        val HELP = AssistantIcon("HELP", Icons.AutoMirrored.Outlined.HelpOutline)

        /** A search. */
        val SEARCH = AssistantIcon("SEARCH", Icons.Outlined.Search)

        /** The answer to a greeting - a waving hand, not the question mark of "not understood". */
        val GREETING = AssistantIcon("GREETING", Icons.Outlined.WavingHand)

        /** The answer to a thank-you, an insult or a joke that is asked for - and to somebody who is not well. */
        internal val FACE = AssistantIcon("FACE", Icons.Outlined.Mood)
        internal val HEART = AssistantIcon("HEART", Icons.Outlined.FavoriteBorder)

        /** What a telephone knows by itself: the time, a day, a sum, a measure, a coin (see [AssistantFacts]). */
        internal val CLOCK = AssistantIcon("FACT_TIME", Icons.Outlined.Schedule)
        internal val CALENDAR = AssistantIcon("FACT_DAY", Icons.Outlined.CalendarToday)
        internal val SUM = AssistantIcon("FACT_SUM", Icons.Outlined.Calculate)
        internal val MEASURE = AssistantIcon("FACT_MEASURE", Icons.Outlined.Straighten)
        internal val CHANCE = AssistantIcon("FACT_CHANCE", Icons.Outlined.Casino)

        /** The module's own icons - everything else comes from the app ([AssistantHost.icons]). */
        val entries: List<AssistantIcon> = listOf(HELP, SEARCH, GREETING, FACE, HEART, CLOCK, CALENDAR, SUM, MEASURE, CHANCE)
    }
}

/**
 * One skill of the assistant.
 *
 * **The one place.** All skills stand in the host's catalogue ([AssistantCatalogSource]). Whoever wants to add a new
 * action enters it there - the conversation, the suggestions, the function list and the module help
 * all read from the same list. There is deliberately no second list "just for the suggestions": two
 * lists would have drifted apart after the second module.
 *
 * **Why resources and not strings.** Title, description and keywords are stored as ids, not as
 * text: the catalogue is a data set without a Context, and it is resolved only in the screen (the
 * same rule as in the help catalogue). The keywords are translatable because they are bound to the
 * language - whoever uses the app in Polish types Polish words.
 *
 * @property id Stable id. It appears in suggestions and in stored histories, and a stored chip
 * reopens the skill by it; it must therefore **not** change.
 * @property titleRes The name the user reads - where possible the existing module name.
 * @property descriptionRes One sentence on what the skill does.
 * @property keywordsRes The keywords, separated by commas. They decide whether an input matches
 * this skill (see [AssistantEngine]).
 * @property ability Open, run straight away, or ask first.
 * @property categoryRes What to file this skill under in the full list ("Arbeitszeit",
 * "Abwesenheit", "Dokumente"). Skills sharing a category stand in one block and behind one filter
 * chip. `null` puts the skill in an unnamed block at the end - which is what a catalogue that has
 * not sorted itself out yet looks like, and it stays usable.
 * @property module The module the skill belongs to - the basis of the module help. Any value
 * the host app compares by equality; the module never looks inside it.
 * @property route Target when opening - the host app's navigation key, passed back untouched.
 * For [AssistantAbility.RUN] and [AssistantAbility.FLOW] the target offered once the work is
 * done ("Open").
 * @property job The id of the action for [AssistantAbility.RUN] and [AssistantAbility.FLOW].
 * A plain string, because which actions exist is the host app's business - the module only
 * hands the id back to [AssistantHost].
 * @property icon Icon of the answer card.
 * @property confirms Asks before running. For everything that **writes**: a mistap next to the
 * target must not book a working time. For information (remaining leave, next public holiday) the
 * confirmation would only be an obstacle - they change nothing.
 * @property isStarter Appears as a suggestion before the user has typed anything.
 * @property requiresBackend Needs a signed-in account; in the demo state it is left out.
 * @property destroys Takes something away rather than adding it - cancels, deletes, closes. It is
 * the one thing [confirms] cannot say on its own: filing a request and withdrawing one both write,
 * and only the second is impossible to undo by writing again. No capability of this app sets it
 * today; the rule that reads it stands all the same (see [AssistantCommandRisk]), so the first one
 * that does is safe on the day it is written rather than on the day somebody remembers.
 */
data class AssistantSkill(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
    @param:StringRes val keywordsRes: Int,
    val ability: AssistantAbility,
    val icon: AssistantIcon,
    @param:StringRes val categoryRes: Int? = null,

    /**
     * A whole sentence somebody might actually ask, for the welcome pane's example block.
     *
     * `null` keeps the skill out of that block. Everything the assistant only **opens** is left
     * out that way: an example that navigates away without a word is not an example of a
     * conversation.
     */
    @param:StringRes val exampleRes: Int? = null,
    val module: Any? = null,
    val route: Any? = null,
    val job: String? = null,
    val confirms: Boolean = false,
    val isStarter: Boolean = false,
    val requiresBackend: Boolean = true,
    val destroys: Boolean = false,

    /**
     * The screens whose subject a follow-up may name to ask this answer again about that subject.
     *
     * "Wann läuft meine Vorsorge ab?" - "Und die Unterweisungen?" The second sentence names the
     * instructions, and on its own it opens them. After a due date it means the due date of the
     * instructions, and only the action can know that its answer reads such a subject out of the
     * sentence - so it says so here, by the ids of the screens that name one.
     */
    val refinedBy: Set<String> = emptySet(),

    /**
     * Whether "Und danach?" asks for the next one of the same kind - the holiday after the next
     * holiday. The job reads how far on from the continuation words (see [AssistantReferences.later]).
     */
    val continues: Boolean = false,

    /**
     * The capability this one stands in for while that one is not offered.
     *
     * A portal with its own sign-in cannot be opened without it, and then the way to the sign-in is
     * the answer to "Portal öffnen". The words of the absent capability lead here - nothing has to be
     * written twice, and the two are never on offer at the same time.
     */
    val standsInFor: String? = null,

    /**
     * The values that turn a bare subject into this action.
     *
     * "Urlaub vom 12.10. bis 16.10." names the subject, a stretch of days and no verb at all, and
     * every reader takes it for a request - nobody looks at a screen for a fortnight. A capability
     * that is what its subject means once such a value stands beside it says so here:
     * [AssistantSemanticCategory.DATE] for a day or a period, [AssistantSemanticCategory.TIME] for
     * a span of two times of day. Read only when the sentence carries no verb of its own and asks
     * nothing - see `AssistantEngine.implied`. It never relaxes a confirmation: an action that
     * writes still asks for every value and for consent.
     *
     * [AssistantSemanticCategory.NUMBER] marks the lookup of one item by its reference: the
     * subject with a number of five digits and more ("<list> 2027003") reaches this capability
     * instead of the list, with or without a verb or a question - see `AssistantEngine.preferItem`.
     * Only a capability that reads is taken this way.
     */
    val impliedBy: Set<AssistantSemanticCategory> = emptySet(),

    /**
     * More sentences people say for this capability, separated by `|`, to learn from.
     *
     * They teach the intent model and the scope model only - never the keywords: a keyword is
     * what the app calls the thing, a training sentence is how somebody might ask for it, and the
     * matcher must not take one for the other. The more there are, in every language the app
     * ships, the better the assistant offers the right capability for a sentence its keywords do
     * not cover ("Welche Aufträge muss ich heute noch abarbeiten|Was liegt heute an").
     */
    @param:StringRes val trainingRes: Int? = null,

    /**
     * The capability whose screen leads to this one, when this is a screen of its own inside it -
     * a form, a check, a list beside the main one. `null` for the main screen and for actions.
     *
     * Such a screen is reached by its own words, and the intent model is not asked to swap it for
     * something else of the same capability (see `AssistantEngine.secondOpinion`).
     */
    val within: String? = null,

    /**
     * From how many digits a number names an item of this lookup.
     *
     * Five by default: "die letzten 10" counts, "2027003" refers. A system whose records are
     * numbered from one - "<subject> 23" for the twenty-third record - sets a lower count. A
     * number shorter than five digits is then taken as a reference only as the last word of the
     * sentence, where nobody puts an amount; "die letzten 10 <subject>" still counts. Read only
     * together with [impliedBy] holding [AssistantSemanticCategory.NUMBER].
     */
    val referenceDigits: Int = REFERENCE_DIGITS
) {

    /**
     * Whether carrying this out changes something.
     *
     * The two ways an app writes: an action that asks first ([confirms]) and an operation that
     * collects values and sends them ([AssistantAbility.FLOW]). Opening a screen and reading a
     * number are neither - they can be got wrong without costing anybody anything, which is why
     * the matcher is allowed to guess at those and not at these.
     */
    val writes: Boolean
        get() = confirms || destroys || ability == AssistantAbility.FLOW

    companion object {

        /** From how many digits a number refers by default - see [referenceDigits]. */
        const val REFERENCE_DIGITS = 5
    }
}