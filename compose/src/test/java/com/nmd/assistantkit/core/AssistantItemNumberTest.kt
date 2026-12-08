package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A door's word with a long number: "Auftrag 2027003" names one order, not the list of them.
 *
 * The door owned the noun and the number reached nothing, so the list opened and the number was
 * lost. A number of five digits and more in one word is a reference, so the reading capability of
 * the same module answers - while an amount, a year or the noun alone still open the door, and a
 * capability that writes is never reached this way.
 */
class AssistantItemNumberTest {

    private fun skill(id: String, ability: AssistantAbility, confirms: Boolean = false) = AssistantSkill(
        id = id,
        titleRes = 0,
        descriptionRes = 0,
        keywordsRes = 0,
        ability = ability,
        icon = AssistantIcon("ORDER", Icons.Outlined.Star),
        module = "orders",
        confirms = confirms
    )

    private val index = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = skill("orders", AssistantAbility.OPEN),
                title = "Aufträge",
                description = "",
                keywords = listOf("auftraege", "auftrag", "auftragsliste", "meine auftraege")
            ),
            AssistantSkillEntry(
                skill = skill("order_lookup", AssistantAbility.RUN),
                title = "Auftrag suchen",
                description = "",
                keywords = listOf("auftragsnummer", "auftrag nummer", "nummer des auftrags")
            ),
            AssistantSkillEntry(
                skill = skill("order_cancel", AssistantAbility.FLOW, confirms = true),
                title = "Auftrag stornieren",
                description = "",
                keywords = listOf("auftrag stornieren", "stornieren")
            )
        ),
        help = emptyList()
    )

    private fun understood(query: String): String? =
        (AssistantEngine.understand(query, index) as? AssistantUnderstanding.Act)?.skill?.id

    @Test
    fun `a long number after the door's word reaches the reading of the module`() {
        assertEquals("order_lookup", understood("Auftrag 2027003"))
        assertEquals("order_lookup", understood("Auftrag Z_AB123456"))
        assertEquals("order_lookup", understood("Zeig mir den Auftrag 2027003"))
    }

    @Test
    fun `the noun alone, an amount or a year still open the door`() {
        assertEquals("orders", understood("Aufträge"))
        assertEquals("orders", understood("Auftrag"))
        assertEquals("orders", understood("Zeig mir 3 Aufträge"))
        assertEquals("orders", understood("Aufträge 2027"))
    }
}