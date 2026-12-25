package com.nmd.assistantkit.ui

import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantItself.Topic
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import java.time.ZonedDateTime

/**
 * What is answered to what is said to the assistant as to a person: a thank-you, an insult, "mir geht es nicht gut" (see
 * `AssistantItself.Topic.isSocial`).
 *
 * **How it speaks.** In a sentence or two, kindly, and never offended or lecturing: whoever insults an assistant is
 * mostly annoyed that it did not help, so it says sorry and asks what is needed. It does not pretend to be a person
 * either - a declaration of love is told so.
 *
 * **What it goes by.** Only by what stands in the conversation, so nothing has to be kept: whether somebody was rude
 * just before, and how many jokes have been told.
 */
internal object AssistantSocialReply {

    /** What is open while something is said, and with it what can be taken back. */
    enum class Place {
        /** Nothing: the answer may ask what is needed. */
        FREE,

        /** Nothing, right after something was done that can be undone: "Mist!" is about that. */
        DONE,

        /** The first question of an operation. It is asked once more after the answer, which asks nothing itself. */
        ASKED,

        /** A later one, so that a step back is possible. */
        ASKED_ON;

        val isAsked: Boolean get() = this == ASKED || this == ASKED_ON
    }

    /**
     * @param before the conversation up to now.
     * @param now the hour on the clock of the app; its zone says whom somebody in need can call.
     */
    fun message(id: Long, topic: Topic, place: Place, before: List<AssistantMessage>, now: ZonedDateTime) = AssistantMessage(
        id = id,
        role = AssistantRole.BOT,
        text = UiText.StringResource(
            if (topic == Topic.JOKE) {
                // Another one each time, and each day another one to begin with.
                AssistantVariation.pick(now.dayOfYear + before.count { it.says(JOKES) }.toLong(), JOKES)
            } else {
                AssistantVariation.pick(id, wordings(topic, place, before.lastOrNull { it.role == AssistantRole.BOT }))
            }
        ),
        icon = when (topic) {
            Topic.HELLO, Topic.BYE -> AssistantIcon.GREETING
            Topic.SAD, Topic.NEED -> AssistantIcon.HEART
            else -> AssistantIcon.FACE
        },
        preview = if (topic == Topic.NEED) AssistantHelpline.of(now.zone) else null,
        chips = if (topic == Topic.JOKE && !place.isAsked) listOf(ANOTHER) else emptyList()
    )

    private fun wordings(topic: Topic, place: Place, last: AssistantMessage?): List<Int> = when {
        // Said again at once, an apology sounds like mockery.
        topic == Topic.RUDE && !place.isAsked && last?.says(SORRY) == true -> CALM
        topic != Topic.SWEARING && topic != Topic.SORRY -> HERE[topic].takeIf { place.isAsked } ?: SAID.getValue(topic)
        place == Place.DONE -> UNDO
        place == Place.ASKED_ON -> STEP_BACK
        else -> if (topic == Topic.SORRY || place.isAsked) FORGIVEN else SAID.getValue(topic)
    }

    private fun AssistantMessage.says(texts: List<Int>): Boolean = (text as? UiText.StringResource)?.resId in texts

    private val JOKES = listOf(
        R.string.assistant_joke_1, R.string.assistant_joke_2, R.string.assistant_joke_3, R.string.assistant_joke_4,
        R.string.assistant_joke_5, R.string.assistant_joke_6, R.string.assistant_joke_7
    )
    private val SORRY = listOf(R.string.assistant_social_rude, R.string.assistant_social_rude_2, R.string.assistant_social_rude_3)
    private val CALM = listOf(R.string.assistant_social_calm)
    private val UNDO = listOf(R.string.assistant_social_undo)
    private val STEP_BACK = listOf(R.string.assistant_social_sorry_here)
    private val FORGIVEN = listOf(R.string.assistant_social_sorry, R.string.assistant_social_sorry_2)

    /** The wordings of each, taken in turn - see [AssistantVariation]. */
    private val SAID: Map<Topic, List<Int>> = mapOf(
        Topic.WELLBEING to listOf(R.string.assistant_itself_wellbeing),
        Topic.PRAISE to listOf(R.string.assistant_itself_praise, R.string.assistant_social_praise_2, R.string.assistant_social_praise_3),
        Topic.THANKS to listOf(R.string.assistant_thanks_reply, R.string.assistant_thanks_reply_2, R.string.assistant_thanks_reply_3),
        Topic.RUDE to SORRY,
        Topic.SWEARING to listOf(R.string.assistant_social_swearing),
        Topic.QUIET to listOf(R.string.assistant_social_quiet),
        Topic.LAUGHING to listOf(R.string.assistant_social_laughing, R.string.assistant_social_laughing_2),
        Topic.FLIRTING to listOf(R.string.assistant_social_flirting),
        Topic.FINE to listOf(R.string.assistant_social_fine, R.string.assistant_social_fine_2),
        Topic.SAD to listOf(R.string.assistant_social_sad, R.string.assistant_social_sad_2),
        Topic.GLAD to listOf(R.string.assistant_social_glad, R.string.assistant_social_glad_2),
        Topic.WISH to listOf(R.string.assistant_social_wish),
        Topic.THERE to listOf(R.string.assistant_social_there),
        Topic.NEED to listOf(R.string.assistant_social_need),
        // Both are answered by the hour, and by name where that is known - see [AssistantSmallTalkReply].
        Topic.HELLO to listOf(R.string.assistant_greeting_reply),
        Topic.BYE to listOf(R.string.assistant_farewell_reply)
    )

    /** What is said instead while a question is open: that one says what comes next, and "Was brauchst du?" would be a second. */
    private val HERE: Map<Topic, List<Int>> = mapOf(
        Topic.THANKS to listOf(R.string.assistant_thanks_reply_3),
        Topic.RUDE to listOf(R.string.assistant_social_rude_here),
        Topic.HELLO to listOf(R.string.assistant_social_there_here),
        Topic.THERE to listOf(R.string.assistant_social_there_here),
        Topic.SAD to listOf(R.string.assistant_social_sad_here),
        Topic.WELLBEING to listOf(R.string.assistant_social_wellbeing_here)
    )

    private val ANOTHER = AssistantChip(id = "_joke", label = UiText.StringResource(R.string.assistant_joke_more), action = AssistantChipAction.TellJoke)
}
