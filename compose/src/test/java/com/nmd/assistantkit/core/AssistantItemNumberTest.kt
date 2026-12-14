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

    private fun skill(
        id: String,
        ability: AssistantAbility,
        confirms: Boolean = false,
        impliedBy: Set<AssistantSemanticCategory> = emptySet()
    ) = AssistantSkill(
        id = id,
        titleRes = 0,
        descriptionRes = 0,
        keywordsRes = 0,
        ability = ability,
        icon = AssistantIcon("ORDER", Icons.Outlined.Star),
        module = "orders",
        confirms = confirms,
        impliedBy = impliedBy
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

    /**
     * Where the words decide nothing - the lookup's own words are not in the sentence and every
     * reading of the module scored the same - the catalogue's declaration names the one.
     */
    private val declared = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = skill("orders", AssistantAbility.OPEN),
                title = "Aufträge",
                description = "",
                keywords = listOf("auftraege", "auftrag", "auftragsliste")
            ),
            AssistantSkillEntry(
                skill = skill("orders_due", AssistantAbility.RUN),
                title = "Fällige Aufträge",
                description = "",
                keywords = listOf("auftraege heute", "faellige auftraege")
            ),
            AssistantSkillEntry(
                skill = skill(
                    "order_cancel", AssistantAbility.FLOW, confirms = true,
                    impliedBy = setOf(AssistantSemanticCategory.NUMBER)
                ),
                title = "Auftrag stornieren",
                description = "",
                keywords = listOf("auftrag stornieren")
            ),
            AssistantSkillEntry(
                skill = skill(
                    "order_lookup", AssistantAbility.RUN,
                    impliedBy = setOf(AssistantSemanticCategory.NUMBER)
                ),
                title = "Auftrag suchen",
                description = "",
                keywords = listOf("referenz suchen")
            )
        ),
        help = emptyList()
    )

    private fun declaredReading(query: String): String? =
        (AssistantEngine.understand(query, declared) as? AssistantUnderstanding.Act)?.skill?.id

    @Test
    fun `the capability a number implies takes the item, with a verb or a question too`() {
        assertEquals("order_lookup", declaredReading("Auftrag 2027003"))
        assertEquals("order_lookup", declaredReading("Zeig mir den Auftrag Z_AB123456"))
        assertEquals("order_lookup", declaredReading("Wo ist Auftrag 2027003"))
    }

    @Test
    fun `a declared number neither takes a short one nor reaches what writes`() {
        assertEquals("orders", declaredReading("Auftrag 2027"))
        assertEquals("orders", declaredReading("Aufträge"))
    }

    /** The same catalogue, with records numbered from one. */
    private val counted = declared.copy(
        skills = declared.skills.map { entry ->
            if (entry.skill.id == "order_lookup") entry.copy(skill = entry.skill.copy(referenceDigits = 1))
            else entry
        }
    )

    private fun countedReading(query: String): String? =
        (AssistantEngine.understand(query, counted) as? AssistantUnderstanding.Act)?.skill?.id

    @Test
    fun `a lookup numbered from one takes a short number as the last word`() {
        assertEquals("order_lookup", countedReading("Auftrag 23"))
        assertEquals("order_lookup", countedReading("Öffne den Auftrag 2027"))
        assertEquals("order_lookup", countedReading("Auftrag 2027003"))
    }

    @Test
    fun `a short number before the noun still counts`() {
        assertEquals("orders", countedReading("Zeig mir 3 Aufträge"))
        assertEquals("orders", countedReading("Aufträge"))
    }
}