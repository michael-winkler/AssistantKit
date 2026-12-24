package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is offered to somebody who has only begun to type. */
class AssistantCompletionTest {

    private val index = CorpusCatalog.index("de")
    private val asked = listOf("Erinnere mich an den Müll", "Wie viele Notizen habe ich?", "Zeig mir die Kontakte")

    @Test
    fun whatWasAskedBeforeComesFirst() {
        val offers = of("erinn")
        assertEquals(asked.first(), offers.first().text)
        assertEquals("a sentence of the person's own is for nothing in particular", null, offers.first().skill)
        assertTrue("nothing of what the app can do: $offers", offers.any { it.skill != null })
    }

    @Test
    fun aNameIsFoundBehindTheWayOfAskingForIt() {
        val title = index.skills.first { it.skill.id == CorpusCatalog.CONTACTS }.title
        assertTrue(of("zeig mir ${title.take(5)}", emptyList()).any { it.isName && it.text == title })
    }

    @Test
    fun everyWordHasToFit() = assertEquals(emptyList<AssistantCompletion.Offer>(), of("erinnere mich an die Steuer"))

    @Test
    fun whatIsTypedInFullIsNotOfferedOnceMore() {
        assertTrue(of("Zeig mir die Kontakte").none { it.text == asked.last() })
        assertTrue("the case and the umlauts make no other sentence", of("ERINNERE mich an den muell").none { it.text == asked.first() })
    }

    @Test
    fun oneLetterIsTooLittle() = assertEquals(emptyList<AssistantCompletion.Offer>(), of("e"))

    @Test
    fun onlyWhatIsOfferedIsProposed() =
        assertTrue(AssistantCompletion.of("erinn", emptyList(), index) { false }.isEmpty())

    @Test
    fun anOpenQuestionIsAnsweredByItsOwnOptions() {
        val options = listOf("Am Wochenende", "Heute Abend", "Morgen Abend", "Nie")
        assertEquals(listOf(1, 2), AssistantCompletion.of("ab", options))
        assertEquals("what begins with it comes first", listOf(2), AssistantCompletion.of("morgen a", options))
        assertEquals(emptyList<Int>(), AssistantCompletion.of("Urgroßtante", options))
    }

    private fun of(typed: String, asked: List<String> = this.asked) = AssistantCompletion.of(typed, asked, index) { true }
}
