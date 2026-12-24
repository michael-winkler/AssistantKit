package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/**
 * What an app wrote down for a skill, said back to it word for word.
 *
 * The screen offers the examples to be tapped. One that says why and not what - "Our cat is limping" - carries
 * none of the skill's own words, and was not understood.
 */
class AssistantWrittenTest {

    private fun entry(id: String, ability: AssistantAbility, title: String, keywords: List<String>, example: String? = null) = AssistantSkillEntry(
        skill = AssistantSkill(
            id = id, titleRes = 0, descriptionRes = 0, keywordsRes = 0, ability = ability, icon = AssistantIcon("PET", Icons.Outlined.Star), module = "pets",
            confirms = ability == AssistantAbility.RUN
        ),
        title = title, description = "", keywords = keywords, trainingPhrases = keywords + listOfNotNull(example), example = example
    )

    private val index = AssistantIndex(
        language = "en",
        skills = listOf(
            entry("pets", AssistantAbility.OPEN, "My pets", listOf("pets", "animals", "visit")),
            entry("visit_book", AssistantAbility.FLOW, "See the vet", listOf("vet", "visit"), example = "Our cat is limping since Sunday"),
            entry("weight_log", AssistantAbility.RUN, "Log weight", listOf("weight", "scales"), example = "She is at 4 kilos now")
        )
    )

    private val today = LocalDate.of(2026, 3, 11)

    private fun understood(said: String, lessons: AssistantLessons = AssistantLessons.NONE, isOffered: (AssistantSkill) -> Boolean = { true }): String? =
        (AssistantEngine.interpret(said, index, today, isOffered, lessons = lessons).result as? AssistantUnderstanding.Act)?.takeIf { it.confidence >= AssistantPolicy.SURE }?.skill?.id

    @Test
    fun `an example does what it says`() {
        assertEquals("visit_book", understood("Our cat is limping since Sunday"))
        assertEquals("visit_book", understood("our cat is limping since sunday!"))
        assertEquals("weight_log", understood("She is at 4 kilos now"))
    }

    @Test
    fun `with another number in it it is the same sentence`() = assertEquals("weight_log", understood("She is at 6 kilos now"))

    @Test
    fun `a title and a keyword are the skill they stand with`() {
        assertEquals("visit_book", understood("See the vet"))
        assertEquals("pets", understood("animals"))
    }

    /** "Visit" stands with two of them, and neither is meant more than the other for that. */
    @Test
    fun `what two skills have in common is asked about`() {
        val asked = AssistantEngine.interpret("visit", index, today).result as AssistantUnderstanding.NeedsClarification
        assertEquals(setOf("pets", "visit_book"), asked.candidates.map { it.id }.toSet())
    }

    @Test
    fun `what is not offered is not done`() = assertNull(understood("Our cat is limping since Sunday") { it.id != "visit_book" })

    @Test
    fun `what the person showed the words to mean goes first`() {
        val said = "Our cat is limping since Sunday"
        assertEquals("pets", understood(said, AssistantLessons.NONE.with(said, "pets", isSure = true, index = index, today = today)))
    }
}
