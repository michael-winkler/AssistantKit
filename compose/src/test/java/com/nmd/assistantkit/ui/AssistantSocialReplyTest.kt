package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.core.AssistantItself.Topic
import com.nmd.assistantkit.ui.AssistantSocialReply.Place
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** How the assistant answers a thank-you, an insult, a joke that is asked for and somebody in need. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de")
class AssistantSocialReplyTest {

    private val app = RuntimeEnvironment.getApplication()
    private val said = mutableListOf<AssistantMessage>()

    private fun reply(topic: Topic, place: Place = Place.FREE, zone: String = "Europe/Berlin") =
        AssistantSocialReply.message(said.size.toLong(), topic, place, said, NOON.withZoneSameLocal(ZoneId.of(zone))).also { said += it }

    private fun words(topic: Topic, place: Place = Place.FREE) = reply(topic, place).text.asString(app)

    /** A question asked in the middle of another one would leave open which of them is to be answered. */
    @Test
    fun inTheMiddleOfAnOperationNothingElseIsAsked() {
        for (topic in Topic.entries.filter { it.isSocial }) for (place in Place.entries.filter { it.isAsked }) repeat(3) {
            val message = reply(topic, place)
            assertFalse("$topic asks: ${message.text.asString(app)}", message.text.asString(app).endsWith("?"))
            assertTrue("$topic leads away", message.chips.isEmpty())
        }
    }

    @Test
    fun whoeverIsRudeTwiceIsNotToldTwiceHowSorryItIs() {
        val sorry = words(Topic.RUDE)
        val calm = words(Topic.RUDE)
        assertTrue(sorry, "tut mir leid" in sorry)
        assertFalse(calm, "leid" in calm)
        assertNotEquals("said once more", calm, words(Topic.RUDE))
    }

    @Test
    fun theSameIsNotAlwaysSaidInTheSameWords() =
        listOf(Topic.PRAISE, Topic.THANKS, Topic.SAD, Topic.GLAD, Topic.LAUGHING, Topic.FINE, Topic.SORRY)
            .forEach { assertNotEquals("$it", words(it), words(it)) }

    /** "Mist!" is about what was just done, or about what was just answered. */
    @Test
    fun aSlipIsToldHowItIsPutRight() {
        for (topic in listOf(Topic.SWEARING, Topic.SORRY)) {
            assertTrue("$topic", "rückgängig" in words(topic, Place.DONE))
            assertTrue("$topic", "zurück" in words(topic, Place.ASKED_ON))
            assertFalse("$topic: there is nothing before the first question", "zurück" in words(topic, Place.ASKED))
        }
    }

    /** The question mark is the sign of what was not understood, and none beside "Das freut mich!". */
    @Test
    fun itHasAFaceAndForWhoeverIsNotWellAHeart() {
        assertEquals(emptyList<Topic>(), Topic.entries.filter { it.isSocial && reply(it).icon in setOf(null, AssistantIcon.HELP) })
        assertEquals(listOf(AssistantIcon.HEART, AssistantIcon.HEART), listOf(Topic.SAD, Topic.NEED).map { reply(it).icon })
    }

    @Test
    fun aJokeIsNotToldAgainBeforeAllAreTold() {
        val jokes = List(7) { words(Topic.JOKE) }
        assertEquals(jokes, jokes.distinct())
        assertEquals("from the beginning", jokes.first(), words(Topic.JOKE))
        assertEquals(AssistantChipAction.TellJoke, reply(Topic.JOKE).chips.single().action)
    }

    /** The number is the one of the place, and tapping it calls. */
    @Test
    fun somebodyInNeedIsGivenTheNumbersOfTheirCountry() {
        fun numbers(zone: String) = reply(Topic.NEED, zone = zone).preview!!.groups.single().rows.map { it.value.asString(app) }
        assertEquals(listOf("0800 1110111", "112"), numbers("Europe/Berlin"))
        assertEquals(listOf("142", "112"), numbers("Europe/Vienna"))
        assertEquals(listOf("800 70 2222", "112"), numbers("Europe/Warsaw"))
        assertEquals(listOf("988", "911"), numbers("America/New_York"))
        assertEquals("nothing is guessed", listOf("112"), numbers("UTC"))
        assertEquals("tel:08001110111", reply(Topic.NEED).preview!!.groups.single().rows.first().link)
    }

    private companion object {
        val NOON: ZonedDateTime = LocalDate.of(2026, 3, 11).atTime(12, 0).atZone(ZoneId.of("Europe/Berlin"))
    }
}
