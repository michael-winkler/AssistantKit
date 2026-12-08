package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star

/**
 * A small catalogue to match against, for the tests that are about a rule and not about a wording.
 *
 * **Why a fixture here and the real catalogue in the app.** The app's tests build the index from
 * the real strings, because what they ask is whether *this* company's sentences arrive. The module
 * knows no company: what it has to answer is whether a rule holds - a refusal blocks a write, a
 * phrase beats a single word, two level readings are asked about. A fixture makes those readable,
 * and it cannot drift with a keyword somebody adds somewhere else.
 *
 * Three capabilities, deliberately the real competition: the door to a module, an operation that
 * writes inside it, and an information from another module that shares a noun with it.
 */
internal object AssistantFixture {

    const val MODULE_WORK_TIME = "work_time"
    const val MODULE_VACATION = "vacation"

    val open = skill(
        id = "vacation",
        ability = AssistantAbility.OPEN,
        module = MODULE_VACATION
    )

    val request = skill(
        id = "vacation_request",
        ability = AssistantAbility.FLOW,
        module = MODULE_VACATION
    )

    val balance = skill(
        id = "vacation_balance",
        ability = AssistantAbility.RUN,
        module = MODULE_VACATION
    )

    val toggle = skill(
        id = "work_time_toggle",
        ability = AssistantAbility.RUN,
        module = MODULE_WORK_TIME,
        confirms = true
    )

    val index = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = request,
                title = "Urlaub beantragen",
                description = "Stellt einen Urlaubsantrag.",
                keywords = listOf(
                    "urlaub beantragen", "urlaub eintragen", "urlaubsantrag", "frei nehmen",
                    "urlaub nehmen"
                )
            ),
            AssistantSkillEntry(
                skill = balance,
                title = "Resturlaub",
                description = "Wie viele Urlaubstage offen sind.",
                keywords = listOf("resturlaub", "urlaubstage", "urlaub uebrig")
            ),
            AssistantSkillEntry(
                skill = toggle,
                title = "Arbeitszeit starten oder beenden",
                description = "Beginnt oder beendet die laufende Arbeitszeit.",
                keywords = listOf("arbeitszeit starten", "arbeitszeit beenden", "einstempeln")
            ),
            AssistantSkillEntry(
                skill = open,
                title = "Urlaub",
                description = "Deine Abwesenheiten.",
                keywords = listOf("urlaub", "ferien", "frei")
            )
        ),
        // The everyday function words, as the app's own list has them: without "am" and "von" a
        // test about "am Montag" would be testing the fixture rather than the rule.
        stopWords = setOf(
            "fuer", "mir", "eine", "ich", "im", "bitte", "meine", "will", "und", "wieder", "am",
            "an", "von", "auf", "mit", "der", "die", "das", "den", "dem", "ein", "noch", "wie", "was"
        ),
        commandWords = setOf("beantragen", "eintragen", "nehmen", "starten", "beenden"),
        negationWords = setOf("kein", "keine", "keinen", "nicht"),
        language = "de"
    )

    private fun skill(
        id: String,
        ability: AssistantAbility,
        module: String,
        confirms: Boolean = false
    ) = AssistantSkill(
        id = id,
        titleRes = 0,
        descriptionRes = 0,
        keywordsRes = 0,
        ability = ability,
        icon = AssistantIcon("VACATION", Icons.Outlined.Star),
        module = module,
        confirms = confirms
    )
}