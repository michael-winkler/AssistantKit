package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Choosing between a module and what happens inside it.
 *
 * **The three sentences this was written for**, all reported one after the other:
 *
 * - "trage mir für heute Urlaub ein" -> "Urlaub kann ich dir öffnen."
 * - "zeig mir die Wochenansicht der Arbeitszeiten" -> "Arbeitszeiten kann ich dir öffnen."
 * - "wann geht mein nächster Urlaub los" -> "Urlaub kann ich dir öffnen."
 *
 * One shape, three times: the door to the module answered instead of the thing behind it. Two
 * causes, and neither was the wording of the sentences.
 *
 * 1. **The opener owns the subject noun.** "Urlaub" is its keyword and its title, so it scored on
 *    the one word that is in *every* sentence about leave, while the request scored on nothing.
 *    Fixed by [AssistantEngine] preferring an action of the same module - but only when that action
 *    matched a keyword of its own, so that "Urlaub" alone still opens the module.
 * 2. **Descriptions used to score.** A module's description lists what is inside it - "Übersicht,
 *    Wochenansicht, Übernahme und Auswertung" - so the opener matched the distinctive word of every
 *    skill it contains and beat each of them at their own sentence. Descriptions no longer count;
 *    keywords are the matching surface.
 *
 * The index below is written like the real catalogue, descriptions included, because the
 * descriptions were half the fault.
 */
class AssistantEngineModuleTest {

    private fun skill(id: String, ability: AssistantAbility, module: String) = AssistantSkill(
        id = id,
        titleRes = 0,
        descriptionRes = 0,
        keywordsRes = 0,
        ability = ability,
        icon = AssistantIcon("VACATION", Icons.Outlined.Star),
        module = module
    )

    private val index = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = skill("vacation", AssistantAbility.OPEN, "vacation"),
                title = "Urlaub",
                description = "Deine Urlaubsanträge und dein Urlaubskonto.",
                keywords = listOf("urlaub", "urlaube", "ferien", "frei", "urlaubsantrag")
            ),
            AssistantSkillEntry(
                skill = skill("vacation_request", AssistantAbility.FLOW, "vacation"),
                title = "Urlaub beantragen",
                description = "Stellt einen Urlaubsantrag für einen Zeitraum.",
                keywords = listOf(
                    "urlaub beantragen",
                    "urlaub eintragen",
                    "urlaubsantrag",
                    "eintragen",
                    "trage urlaub"
                )
            ),
            AssistantSkillEntry(
                skill = skill("vacation_next", AssistantAbility.RUN, "vacation"),
                title = "Nächster Urlaub",
                description = "Sagt dir, wann dein nächster Urlaub beginnt.",
                keywords = listOf(
                    "naechster urlaub",
                    "wann urlaub",
                    "wann geht mein urlaub los",
                    "urlaub beginnt",
                    "urlaub los"
                )
            ),
            AssistantSkillEntry(
                skill = skill("work_time", AssistantAbility.OPEN, "work_time"),
                title = "Arbeitszeiten",
                // The description that caused the second fault - it names the week view.
                description = "Deine Arbeitszeiten: Übersicht, Wochenansicht, Übernahme und " +
                        "Auswertung.",
                keywords = listOf("arbeitszeiten", "az", "zeiterfassung", "stunden", "arbeitszeit")
            ),
            AssistantSkillEntry(
                skill = skill("work_time_week", AssistantAbility.OPEN, "work_time"),
                title = "Wochenansicht",
                description = "Die Arbeitszeiten einer Woche.",
                keywords = listOf(
                    "wochenansicht",
                    "wochenansicht arbeitszeiten",
                    "wochenansicht der arbeitszeiten",
                    "woche",
                    "kalenderwoche"
                )
            )
        ),
        stopWords = setOf("fuer", "mir", "mein", "meine", "die", "der", "ich", "bitte", "ein")
    )

    private fun matched(query: String): String? =
        (AssistantEngine.understand(query, index) as? AssistantUnderstanding.Act)?.skill?.id

    /** The first sentence that was reported. */
    @Test
    fun `entering leave files a request instead of opening the module`() {
        assertEquals("vacation_request", matched("trage mir für heute Urlaub ein"))
    }

    /** The second one: the module's own description named the week view. */
    @Test
    fun `the week view wins against the module that contains it`() {
        assertEquals("work_time_week", matched("zeig mir die Wochenansicht der Arbeitszeiten"))
    }

    /** The third one. */
    @Test
    fun `when the next leave starts is a question, not a door`() {
        assertEquals("vacation_next", matched("wann geht mein nächster Urlaub los"))
    }

    /**
     * The counter-check, and the reason for the condition "only with a keyword of its own".
     *
     * Whoever says only the noun has said nothing more - then the door is the right answer.
     * Without this condition every "Urlaub" would start a request.
     */
    @Test
    fun `the bare noun still opens the module`() {
        assertEquals("vacation", matched("Urlaub"))
        assertEquals("work_time", matched("Arbeitszeiten"))
    }

    /** An intent that already matched before must not break. */
    @Test
    fun `requesting leave stays the request`() {
        assertEquals("vacation_request", matched("ich möchte Urlaub beantragen"))
    }
}