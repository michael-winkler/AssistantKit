package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The topic rule: a subject, then what the things are about ("Notizen mit Kochen") looks through
 * them - unless the app wrote the subject and its marker as a phrase of its own.
 */
class AssistantTopicTest {

    private fun skill(id: String, ability: AssistantAbility, module: String) = AssistantSkill(
        id = id, titleRes = 0, descriptionRes = 0, keywordsRes = 0, ability = ability,
        icon = AssistantIcon("NOTE", Icons.Outlined.Star), module = module
    )

    private val index = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = skill("notes", AssistantAbility.OPEN, "notes"),
                title = "Notizen", description = "Alle Notizen.",
                keywords = listOf("notizen", "notiz")
            ),
            AssistantSkillEntry(
                skill = skill("notes_search", AssistantAbility.RUN, "notes"),
                title = "Notizen durchsuchen", description = "Sucht in den Notizen.",
                keywords = listOf("notiz suchen", "notizen durchsuchen")
            ),
            AssistantSkillEntry(
                skill = skill("note_sender", AssistantAbility.RUN, "people"),
                title = "Von wem ist eine Notiz", description = "Wer eine Notiz geschickt hat.",
                keywords = listOf("von wem", "notiz von")
            )
        ),
        stopWords = setOf("was", "von", "der", "die", "mit", "wem")
    )

    private fun matched(query: String): String? =
        (AssistantEngine.understand(query, index) as? AssistantUnderstanding.Act)?.skill?.id

    @Test
    fun `a subject with its marker written as a keyword keeps the app's meaning`() {
        assertNotEquals("notes_search", matched("Notiz von der Nachbarin"))
    }

    @Test
    fun `a subject and a topic still look through the things`() {
        assertEquals("notes_search", matched("Notizen mit Kochen"))
    }
}