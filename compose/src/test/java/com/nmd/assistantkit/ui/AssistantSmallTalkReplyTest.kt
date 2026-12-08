package com.nmd.assistantkit.ui

import com.nmd.assistantkit.R
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

/** The greeting and the goodbye of the hour. */
class AssistantSmallTalkReplyTest {

    @Test
    fun `the greeting follows the clock`() {
        assertEquals(R.string.assistant_greeting_morning, AssistantSmallTalkReply.greeting(LocalTime.of(7, 30)).first)
        assertEquals(R.string.assistant_greeting_reply, AssistantSmallTalkReply.greeting(LocalTime.of(13, 0)).first)
        assertEquals(R.string.assistant_greeting_evening, AssistantSmallTalkReply.greeting(LocalTime.of(19, 0)).first)
    }

    @Test
    fun `late the goodbye is a good night`() {
        assertEquals(R.string.assistant_farewell_reply, AssistantSmallTalkReply.farewell(LocalTime.of(16, 0)).first)
        assertEquals(R.string.assistant_farewell_night, AssistantSmallTalkReply.farewell(LocalTime.of(22, 15)).first)
        assertEquals(R.string.assistant_farewell_night, AssistantSmallTalkReply.farewell(LocalTime.of(2, 0)).first)
    }
}