package com.nmd.assistantkit.core

/**
 * What carrying a skill out costs when it was the wrong one.
 *
 * **Why a category and not a flag.** The assistant is allowed to guess, and it has to be - nobody
 * speaks in keywords. What it is allowed to guess *at* is the question, and the answer differs by
 * an order of magnitude between showing a number and filing a leave request. One flag ("confirms")
 * could only ever say yes or no to the whole question; a category lets the rule that reads it be
 * written once, for every skill, in one place (see [AssistantPolicy]).
 */
enum class AssistantCommandRisk {

    /** Reads something out. A wrong answer here costs one more sentence. */
    READ_ONLY,

    /** Opens a screen. A wrong screen costs one tap back. */
    NAVIGATION,

    /** Writes something the user will see again - a booking, a request, a report. */
    WRITE,

    /** Takes something away: cancels, deletes, closes. */
    DESTRUCTIVE
}

/**
 * What this skill costs when it was the wrong one.
 *
 * Read off what the skill already says about itself rather than declared a second time: an
 * operation that collects values and sends them writes, an action that asks first writes, a door
 * navigates, and everything else reads. A catalogue that had to repeat it would be a catalogue
 * where the two disagree by next spring.
 */
val AssistantSkill.risk: AssistantCommandRisk
    get() = when {
        destroys -> AssistantCommandRisk.DESTRUCTIVE
        writes -> AssistantCommandRisk.WRITE
        ability == AssistantAbility.OPEN -> AssistantCommandRisk.NAVIGATION
        else -> AssistantCommandRisk.READ_ONLY
    }

/**
 * When the assistant asks before it acts.
 *
 * **The one rule, in one place.** It used to be a single condition inside the conversation
 * (`skill.confirms`), which answered the easy half: an action marked as writing asks first. The
 * half it could not answer is the one that matters - a sentence the matcher only just understood
 * should not start anything, however harmless the skill looks, and a sentence it understood
 * perfectly should not be queried for the sake of it.
 *
 * ```text
 * READ_ONLY    -> carry out, unless barely understood
 * NAVIGATION   -> carry out - the offer to open is itself the question, nothing happens untapped
 * WRITE        -> ask, unless the operation asks for its values anyway and the input was clear
 * DESTRUCTIVE  -> always ask
 * ```
 */
object AssistantPolicy {

    /**
     * From how much confidence an input counts as understood rather than guessed at.
     *
     * Not a round number picked to look like one: it is where a single keyword with nothing
     * standing against it lands (see `AssistantEngine.confidenceOf`). Below it the matcher is
     * choosing between two readings, and choosing wrong is what the confirmation exists for.
     */
    const val SURE = 0.5f

    /**
     * Below this, a reading that changes nothing is not carried out either - it is offered.
     *
     * The second of two thresholds, the way dialogue systems use them: above [SURE] the assistant
     * acts, below it a write is asked about. Here, a third of the way, the winner tied with a
     * reading of another subject on a single noun ("Zeit", "Stunden") and opening the first of
     * them would be a coin flip; "Meintest du ...?" with the two or three readings is the answer
     * a person would give.
     */
    const val DOUBT = 0.3f

    /**
     * Whether this skill has to be confirmed before it starts.
     *
     * @param confidence what the matcher made of the input - `1f` for a skill the user tapped,
     * because a tap is not a guess.
     */
    fun confirms(skill: AssistantSkill, confidence: Float = 1f): Boolean =
        when (skill.risk) {
            AssistantCommandRisk.DESTRUCTIVE -> true

            // An operation asks for its values and shows a summary before it sends anything, so a
            // second question in front of it would be one too many - as long as the sentence that
            // started it was clear. When it was not, the question comes first.
            AssistantCommandRisk.WRITE -> skill.confirms || confidence < SURE

            // Opening is offered, never done: the chip is the confirmation, and one in front of
            // the other would be two taps for a screen the user can leave with one.
            AssistantCommandRisk.NAVIGATION -> false

            AssistantCommandRisk.READ_ONLY -> confidence < SURE
        }
}