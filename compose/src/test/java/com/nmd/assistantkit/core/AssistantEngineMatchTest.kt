package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which skill an ordinary sentence lands on.
 *
 * **The case this was written for.** "Arbeitszeit für heute erstellen" opened the working time
 * *list* instead of starting the entry. Two things went wrong at once, and both are the kind that
 * stay invisible until somebody types a normal sentence:
 *
 * 1. The catalogue knew "erfassen" and "eintragen", but not "erstellen" or "anlegen".
 * 2. A keyword of several words counted no more than a single one - so the skill that merely
 *    *opens* the working times won, because it carries the noun and the noun was all that counted.
 *    And it only matched at all when the words stood next to each other, which they hardly ever do:
 *    people say "arbeitszeit **für heute** erstellen".
 *
 * The index below is deliberately the real competition - opening against creating - because that
 * is where the matcher had to choose and chose wrongly.
 */
class AssistantEngineMatchTest {

    private val open = skill("work_time", AssistantAbility.OPEN)
    private val create = skill("work_time_create", AssistantAbility.FLOW)
    private val toggle = skill("work_time_toggle", AssistantAbility.RUN)

    /**
     * The module belongs on every one of them, as it does in the real catalogue - all three of
     * these live under `HomeModule.WORK_TIME`. It is not decoration: the matcher uses it to prefer
     * an action over the door to the module it happens in (see `AssistantEngineModuleTest`), and a
     * fixture that left it out would test a catalogue nobody has.
     */
    private fun skill(id: String, ability: AssistantAbility) = AssistantSkill(
        id = id,
        titleRes = 0,
        descriptionRes = 0,
        keywordsRes = 0,
        ability = ability,
        icon = AssistantIcon("WORK_TIME", Icons.Outlined.Star),
        module = "work_time"
    )

    private val index = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = open,
                title = "Arbeitszeiten",
                description = "Deine erfassten Arbeitszeiten.",
                keywords = listOf("arbeitszeiten", "az", "zeiterfassung", "stunden", "arbeitszeit")
            ),
            AssistantSkillEntry(
                skill = create,
                title = "Arbeitszeit erfassen",
                description = "Legt eine Arbeitszeit an.",
                keywords = listOf(
                    "arbeitszeit erfassen",
                    "arbeitszeit erstellen",
                    "arbeitszeit anlegen",
                    "neue arbeitszeit",
                    "stunden eintragen",
                    "eintragen"
                )
            ),
            AssistantSkillEntry(
                skill = toggle,
                title = "Arbeitszeit starten oder beenden",
                description = "Beginnt oder beendet die laufende Arbeitszeit.",
                keywords = listOf("arbeitszeit starten", "arbeitszeit beenden", "einstempeln")
            )
        ),
        stopWords = setOf("fuer", "mir", "eine", "ich", "bitte", "meine")
    )

    private fun matched(query: String): String? =
        (AssistantEngine.understand(query, index) as? AssistantUnderstanding.Act)?.skill?.id

    /** The sentence out of the bug report. */
    @Test
    fun `creating a working time for today starts the entry`() {
        assertEquals("work_time_create", matched("Arbeitszeit für heute erstellen"))
    }

    /** The same intent, another verb - neither stood in the catalogue before. */
    @Test
    fun `erstellen and anlegen lead to the same capability`() {
        assertEquals("work_time_create", matched("arbeitszeit anlegen"))
        assertEquals("work_time_create", matched("neue arbeitszeit für morgen anlegen"))
    }

    /** The verb that has always been in the catalogue has to go on matching. */
    @Test
    fun `erfassen still matches`() {
        assertEquals("work_time_create", matched("arbeitszeit erfassen"))
        assertEquals("work_time_create", matched("ich möchte meine arbeitszeit erfassen"))
    }

    /**
     * The counter-check: without a verb the bare noun is what is meant, and then opening wins
     * again. Otherwise the fix would only have moved the list to the other side.
     */
    @Test
    fun `without a verb it stays with opening`() {
        assertEquals("work_time", matched("arbeitszeiten"))
        assertEquals("work_time", matched("zeige mir meine arbeitszeiten"))
    }

    /** And the third capability on the same noun stays reachable as well. */
    @Test
    fun `starten hits the toggle and not the entry`() {
        assertEquals("work_time_toggle", matched("arbeitszeit starten"))
        assertEquals("work_time_toggle", matched("einstempeln"))
    }

    /**
     * A phrase written as one piece is the strongest form - it has to beat the scattered one,
     * otherwise the order in the catalogue would not matter.
     */
    @Test
    fun `the phrase written as one piece counts most`() {
        val together = AssistantEngine.understand("arbeitszeit erfassen", index)
        val scattered = AssistantEngine.understand("arbeitszeit für heute erfassen", index)

        assertEquals("work_time_create", (together as AssistantUnderstanding.Act).skill.id)
        assertEquals("work_time_create", (scattered as AssistantUnderstanding.Act).skill.id)
    }
}