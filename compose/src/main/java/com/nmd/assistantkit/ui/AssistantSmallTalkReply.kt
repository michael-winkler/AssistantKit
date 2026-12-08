package com.nmd.assistantkit.ui

import com.nmd.assistantkit.R
import java.time.LocalTime

/**
 * Which words answer a greeting, a goodbye or a thank-you - by the time of day.
 *
 * "Guten Abend" at nine in the evening is answered "Guten Abend", and "Tschüss" after eight at
 * night "Gute Nacht". The hours are the ones the home screen greets by. Pairs of string ids: the
 * reply without and with the user's name.
 */
internal object AssistantSmallTalkReply {

    /** The greeting of the hour. */
    fun greeting(time: LocalTime): Pair<Int, Int> = when {
        time.hour < MORNING_ENDS -> R.string.assistant_greeting_morning to
                R.string.assistant_greeting_morning_name

        time.hour >= EVENING_STARTS -> R.string.assistant_greeting_evening to
                R.string.assistant_greeting_evening_name

        else -> R.string.assistant_greeting_reply to R.string.assistant_greeting_reply_name
    }

    /** The goodbye of the hour - late it is a good night. */
    fun farewell(time: LocalTime): Pair<Int, Int> =
        if (time.hour >= NIGHT_STARTS || time.hour < NIGHT_ENDS) {
            R.string.assistant_farewell_night to R.string.assistant_farewell_night_name
        } else {
            R.string.assistant_farewell_reply to R.string.assistant_farewell_reply_name
        }

    private const val MORNING_ENDS = 11
    private const val EVENING_STARTS = 18
    private const val NIGHT_STARTS = 20
    private const val NIGHT_ENDS = 5
}