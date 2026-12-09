package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The topic rule: a subject, then what the things are about ("Lagerplatz mit Bohrern") looks
 * through them - unless the app wrote the subject and its marker as a phrase of its own.
 */
class AssistantTopicTest {

    private fun skill(id: String, ability: AssistantAbility, module: String) = AssistantSkill(
        id = id, titleRes = 0, descriptionRes = 0, keywordsRes = 0, ability = ability,
        icon = AssistantIcon("PLACE", Icons.Outlined.Star), module = module
    )

    private val index = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = skill("places", AssistantAbility.OPEN, "places"),
                title = "Lagerplätze", description = "Alle Lagerplätze.",
                keywords = listOf("lagerplaetze", "lagerplatz")
            ),
            AssistantSkillEntry(
                skill = skill("place_content", AssistantAbility.RUN, "places"),
                title = "Was liegt auf einem Lagerplatz", description = "Die Paletten eines Lagerplatzes.",
                keywords = listOf("was liegt auf", "lagerplatz suchen", "lagerplatz durchsuchen")
            ),
            AssistantSkillEntry(
                skill = skill("item_lookup", AssistantAbility.RUN, "search"),
                title = "Wo liegt ein Artikel", description = "Der Lagerplatz eines Artikels.",
                keywords = listOf("wo liegt", "lagerplatz von", "lagerplatz der")
            )
        ),
        stopWords = setOf("was", "auf", "von", "der", "die", "mit", "wo")
    )

    private fun matched(query: String): String? =
        (AssistantEngine.understand(query, index) as? AssistantUnderstanding.Act)?.skill?.id

    @Test
    fun `a subject with its marker written as a keyword keeps the app's meaning`() {
        // Where a thing lies is asked, not what lies on the places.
        assertNotEquals("place_content", matched("Lagerplatz von der Kernbohrmaschine"))
    }

    @Test
    fun `a subject and a topic still look through the things`() {
        assertEquals("place_content", matched("Lagerplatz mit Bohrern"))
    }
}