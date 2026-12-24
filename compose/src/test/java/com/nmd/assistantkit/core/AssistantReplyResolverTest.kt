package com.nmd.assistantkit.core

import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantReplyResolverTest {

    private fun text(value: String) = UiText.DynamicString(value)
    private val choices = listOf(
        AssistantChip("first", text("First"), AssistantChipAction.StartSkill("a")),
        AssistantChip("second", text("Second"), AssistantChipAction.StartSkill("b"))
    )
    private val message = AssistantMessage(1, AssistantRole.BOT, text("Choose"), chips = choices)
    private val rows = (1..3).map { AssistantDetailRow(text("Row $it"), text("Value $it"), route = "route-$it") }
    private val detail = AssistantDetail(text("Report"), groups = listOf(
        AssistantDetailGroup(rows = rows.take(1)), AssistantDetailGroup(rows = rows.drop(1))
    ))
    private val report = message.copy(chips = listOf(
        AssistantChip("detail", text("Details"), AssistantChipAction.ShowDetail(detail))
    ))

    @Test
    fun `ordinals resolve the exact displayed choice`() {
        listOf("das zweite", "den zweiten bitte", "the second one", "druga", "druhý", "2", "nein, den zweiten").forEach {
            val reply = AssistantReplyResolver.resolve(it, message) as AssistantReplyResolver.Reply.Choice
            assertEquals(choices[1], reply.chip)
        }
    }

    /** Bookings as the work time report lists them - one per row, with the day in the label. */
    private val week = AssistantDetail(text("Woche"), groups = listOf(AssistantDetailGroup(rows = listOf(
        AssistantDetailRow(text("Mo, 14.09.2026"), text("8:00 h"), text("offen")),
        AssistantDetailRow(text("Di, 15.09.2026"), text("7:30 h"), text("versendet")),
        AssistantDetailRow(text("Mi, 16.09.2026"), text("8:15 h"), text("versendet"))
    ))))
    private val weekly = message.copy(chips = listOf(
        AssistantChip("detail", text("Details"), AssistantChipAction.ShowDetail(week))
    ))
    private val today = java.time.LocalDate.of(2026, 9, 18)

    @Test
    fun `a row is found by what it says`() {
        mapOf(
            "den vom Montag" to 0,
            "die vom Dienstag" to 1,
            "the one from Wednesday" to 2,
            "den offenen" to 0,
            "nein, den vom Mittwoch" to 2
        ).forEach { (said, position) ->
            val reply = AssistantReplyResolver.resolve(said, weekly, today = today)
            assertEquals(said, position, (reply as AssistantReplyResolver.Reply.Row).position)
        }
    }

    /**
     * Two rows carry "versendet" - the conversation cannot tell, so it chooses nothing and offers
     * exactly those two to pick from, in shown order.
     */
    @Test
    fun `an attribute two rows carry offers those rows`() {
        val reply = AssistantReplyResolver.resolve("den versendeten", weekly, today = today)
                as AssistantReplyResolver.Reply.SeveralRows
        assertEquals(
            listOf("Di, 15.09.2026", "Mi, 16.09.2026"),
            reply.detail.groups.flatMap { it.rows }.map { (it.label as UiText.DynamicString).value }
        )
        assertEquals(null, reply.detail.highlight)
    }

    /** No row is from a Friday - said as such, not as "cannot use that". */
    @Test
    fun `an attribute no row carries says so`() {
        assertEquals(
            AssistantReplyResolver.Reply.NoRow,
            AssistantReplyResolver.resolve("den vom Freitag", weekly, today = today)
        )
    }

    /** A sentence with a list on screen is still a sentence. */
    @Test
    fun `a request is no attribute reference`() {
        listOf("Urlaub vom Montag", "Arbeitszeit am Dienstag eintragen").forEach {
            assertNull(it, AssistantReplyResolver.resolve(it, weekly, today = today))
        }
    }

    @Test
    fun `the other of two`() {
        val two = AssistantDetail(text("Zwei"), groups = listOf(AssistantDetailGroup(rows = rows.take(2))))
        val shown = message.copy(chips = listOf(AssistantChip("d", text("D"), AssistantChipAction.ShowDetail(two))))
        val first = AssistantReplyResolver.resolve("den ersten", shown) as AssistantReplyResolver.Reply.Row
        val other = AssistantReplyResolver.resolve("nein, den anderen", shown, first) as AssistantReplyResolver.Reply.Row
        assertEquals(1, other.position)
    }

    @Test
    fun `unknown actions are not inferred from a reference`() {
        listOf("loesche den zweiten", "storniere den ersten", "the second customer is ill", "2 und 3").forEach {
            assertNull(it, AssistantReplyResolver.resolve(it, report))
        }
    }

    @Test
    fun `invalid reference cannot fall through into another intent`() {
        listOf("0", "99", "-1", "den davor").forEach {
            assertEquals(AssistantReplyResolver.Reply.Unresolved, AssistantReplyResolver.resolve(it, report))
        }
    }

    @Test
    fun `result positions use all visible groups and preserve original data`() {
        val reply = AssistantReplyResolver.resolve("den zweiten", report) as AssistantReplyResolver.Reply.Row
        assertEquals(listOf(rows[1]), reply.detail.groups.single().rows)
        assertEquals("route-2", reply.detail.route)
        assertEquals(detail, reply.source)
        assertEquals(1, reply.position)
    }

    @Test
    fun `relative references use selected result and stop at list boundaries`() {
        val second = AssistantReplyResolver.resolve("den zweiten", report) as AssistantReplyResolver.Reply.Row
        val first = AssistantReplyResolver.resolve("den davor", report, second) as AssistantReplyResolver.Reply.Row
        assertEquals(rows[0], first.detail.groups.single().rows.single())
        assertEquals(AssistantReplyResolver.Reply.Unresolved, AssistantReplyResolver.resolve("den davor", report, first))
        assertEquals(AssistantReplyResolver.Reply.Unresolved, AssistantReplyResolver.resolve("den davor", message))
    }

    @Test
    fun `repeat returns the answer not its executable chip`() {
        val result = AssistantReplyResolver.resolve("nochmal", message)
        assertEquals(AssistantReplyResolver.Reply.Repeat(message), result)
    }

    @Test
    fun `an ordinal is never permission to submit`() {
        val confirmation = message.copy(chips = listOf(
            AssistantChip("send", text("Send"), AssistantChipAction.RunSkill("write"))
        ))
        assertEquals(AssistantReplyResolver.Reply.Unresolved, AssistantReplyResolver.resolve("das erste", confirmation))
    }

    @Test
    fun `qualified agreement does not confirm and correction does not cancel`() {
        listOf("ja aber morgen", "yes but change the date", "ja nicht senden").forEach {
            assertFalse(AssistantReferences.confirms(it))
        }
        assertTrue(AssistantReferences.confirms("Ja, bitte!"))
        assertFalse(AssistantReferences.cancels("nein, morgen"))
        assertEquals("morgen", AssistantReferences.correction("nein, morgen"))
    }

    @Test
    fun `explicit correction markers keep only the replacement across languages`() {
        listOf(
            "Nein, ich meinte Resturlaub",
            "No, I meant Resturlaub",
            "Nie, chodziło mi o Resturlaub",
            "Ne, měl jsem na mysli Resturlaub"
        ).forEach { utterance ->
            assertEquals(utterance, "Resturlaub", AssistantReferences.correction(utterance))
        }
    }

    @Test
    fun `agreement accepts only a single neutral offer`() {
        val single = message.copy(chips = choices.take(1))
        assertEquals(AssistantReplyResolver.Reply.Choice(choices.first()), AssistantReplyResolver.resolve("ja", single))
        assertEquals(AssistantReplyResolver.Reply.Unresolved, AssistantReplyResolver.resolve("ja", message))
        assertNull(AssistantReplyResolver.resolve("ja", single.copy(tone = AssistantTone.SUCCESS)))
    }

    @Test
    fun `a new visible list replaces the earlier ordering`() {
        val replaced = message.copy(chips = choices.reversed())
        assertEquals(AssistantReplyResolver.Reply.Choice(choices.first()), AssistantReplyResolver.resolve("das zweite", replaced))
    }

    @Test
    fun `location and open references use only one offered screen in the last answer`() {
        val open = AssistantChip("open", text("Open"), AssistantChipAction.OpenSkill("vacation"))
        val explained = message.copy(chips = listOf(open))

        assertEquals(
            AssistantReplyResolver.Reply.Location("vacation"),
            AssistantReplyResolver.resolve("Wo finde ich das?", explained)
        )
        assertEquals(
            AssistantReplyResolver.Reply.Choice(open),
            AssistantReplyResolver.resolve("Öffne das", explained)
        )
        assertNull(AssistantReplyResolver.resolve("Wo finde ich das?", message))
        assertNull(AssistantReplyResolver.resolve("Öffne das", message))
    }

    @Test
    fun `multiple open offers never choose a screen from a pronoun`() {
        val opens = message.copy(chips = listOf(
            AssistantChip("a", text("A"), AssistantChipAction.OpenSkill("a")),
            AssistantChip("b", text("B"), AssistantChipAction.OpenSkill("b"))
        ))

        assertEquals(
            AssistantReplyResolver.Reply.ChooseLocation(opens.chips),
            AssistantReplyResolver.resolve("Wo ist das?", opens)
        )
        assertEquals(
            AssistantReplyResolver.Reply.ChooseOpen(opens.chips),
            AssistantReplyResolver.resolve("Open it", opens)
        )
        val locate = opens.copy(chips = opens.chips.mapIndexed { position, chip ->
            chip.copy(action = AssistantChipAction.LocateSkill("skill-$position"))
        })
        assertEquals(
            AssistantReplyResolver.Reply.Choice(locate.chips[1]),
            AssistantReplyResolver.resolve("the second one", locate)
        )
    }

    @Test
    fun `an open question is refused and agreed to in whatever words`() {
        listOf("ach nee, vergiss es", "lass gut sein, danke", "brauch ich doch nicht", "hat sich erledigt", "stopp", "nope", "I changed my mind")
            .forEach { assertTrue(it, AssistantReferences.refuses(it)) }
        listOf("ja klar", "passt perfekt", "mach das so", "looks good to me", "tak, zapisz", "jo, to je ono")
            .forEach { assertTrue(it, AssistantReferences.agrees(it)) }
        // A friendly no: after one of these nothing may be deleted.
        listOf("Schon gut", "Nein, alles gut", "Nein, passt so", "Ach nee, passt", "No, all good", "No, that's fine", "No thanks, it's all right", "Nie, wszystko dobrze", "Ne, dobrý").forEach {
            assertTrue(it, AssistantReferences.refuses(it))
            assertFalse(it, AssistantReferences.agrees(it))
        }
        listOf("Alles gut", "Passt schon", "All good").forEach {
            assertTrue(it, AssistantReferences.declines(it))
            assertFalse(it, AssistantReferences.agrees(it))
        }
        // Next door a "no" is what "na" is in German.
        listOf("no jasne", "no dobrze, zapisz", "no jo", "no dobře").forEach {
            assertTrue(it, AssistantReferences.agrees(it))
            assertFalse(it, AssistantReferences.refuses(it))
        }
        // Another answer, and neither of both.
        listOf("nein, um zehn", "ja, aber um zehn", "nicht am Freitag", "Zahnarzt").forEach {
            assertFalse(it, AssistantReferences.refuses(it))
            assertFalse(it, AssistantReferences.agrees(it))
        }
        // Outside of a question "stopp" is said to a timer and calls nothing off.
        assertFalse(AssistantReferences.cancels("stopp"))
    }

    @Test
    fun `what is wanted instead stands behind the no`() {
        assertEquals("um zehn", AssistantReferences.instead("ja, aber um zehn"))
        assertEquals("am Freitag", AssistantReferences.instead("nee, doch lieber am Freitag"))
        assertEquals("zeig mir die Kontakte", AssistantReferences.behindRefusal("vergiss es, zeig mir die Kontakte"))
        assertNull(AssistantReferences.behindRefusal("nein, um zehn"))
        assertEquals("zeig mir die Kontakte", AssistantReferences.behindYes("ja, und zeig mir die Kontakte"))
        assertEquals("erinnerung", AssistantReferences.otherKind("ich wollte doch eine Erinnerung"))
        assertNull(AssistantReferences.otherKind("ich wollte morgen zur Post"))
    }
}
