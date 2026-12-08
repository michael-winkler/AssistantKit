package com.nmd.assistantkit.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wordings people use that the catalogue never wrote, and the general rules that read them.
 *
 * Each case stands for a kind of sentence: a particle that begins a longer keyword ("nach" and
 * "Nachtmodus"), a question word written together ("wieviele"), a refusal of forgetting with no
 * "remind" in it, a German clause after "daran" and words that stand in for each other in a
 * keyword ("nächster" and "kommender").
 */
class AssistantWordingTest {

    private fun skill(id: String, ability: AssistantAbility = AssistantAbility.RUN, module: String = id) =
        AssistantSkill(
            id = id,
            titleRes = 0,
            descriptionRes = 0,
            keywordsRes = 0,
            ability = ability,
            icon = AssistantIcon("ITEM", Icons.Outlined.Star),
            module = module
        )

    private fun entry(id: String, title: String, vararg keywords: String) =
        AssistantSkillEntry(skill = skill(id), title = title, description = "", keywords = keywords.toList())

    private fun understood(query: String, index: AssistantIndex): String? =
        (AssistantEngine.understand(query, index) as? AssistantUnderstanding.Act)?.skill?.id

    private val german = AssistantIndex(
        skills = listOf(
            entry("night_mode", "Nachtmodus", "nachtmodus", "dunkelmodus"),
            entry("reminder_create", "Erinnerung anlegen", "erinnere mich", "erinner mich", "neue erinnerung"),
            entry("call", "Anrufen", "anrufen", "ruf an", "telefonieren"),
            entry("note_count", "Notizen zählen", "wie viele notizen", "anzahl notizen")
        ),
        stopWords = setOf("ich", "mich", "mir", "die", "der", "das", "nach", "wie", "sind"),
        language = "de"
    )

    private val english = AssistantIndex(
        skills = listOf(
            entry("reminder_create", "Create a reminder", "remind me", "new reminder", "set a reminder"),
            entry("note_create", "Create a note", "new note", "write note")
        ),
        stopWords = setOf("me", "to", "let", "i", "my", "the"),
        language = "en"
    )

    @Test
    fun `a particle on its own is not the beginning of a longer keyword`() {
        assertNotEquals("night_mode", understood("Ich fahre nach Hause", german))
        assertEquals("night_mode", understood("Nachtmodus einschalten", german))
    }

    @Test
    fun `a question word written together is read as its two words`() {
        assertEquals(listOf("wie", "viele", "notizen"), AssistantEngine.tokenize("Wieviele Notizen"))
        assertEquals("note_count", understood("Wieviele Notizen sind gespeichert", german))
    }

    @Test
    fun `a refusal of forgetting asks for a reminder`() {
        assertEquals("reminder_create", understood("Don't let me forget to buy milk", english))
        assertTrue(AssistantSemantics.refusesToForget(AssistantEngine.tokenize("Vergiss nicht den Müll")))
        assertTrue(AssistantSemantics.refusesToForget(AssistantEngine.tokenize("Nie zapomnij o lekarzu")))
        assertTrue(AssistantSemantics.refusesToForget(AssistantEngine.tokenize("Nezapomeň na schůzku")))
        assertFalse(AssistantSemantics.refusesToForget(AssistantEngine.tokenize("I forgot my keys")))
    }

    @Test
    fun `what follows daran is the content of a reminder, not a second request`() {
        assertEquals("reminder_create", understood("Erinner mich daran die Mama anzurufen", german))
        assertEquals("call", understood("Ruf die Mama an", german))
    }

    private val notes = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(
                skill = skill("notes", AssistantAbility.OPEN, module = "notes"),
                title = "Notizen", description = "", keywords = listOf("notizen", "notiz", "meine notizen")
            ),
            AssistantSkillEntry(
                skill = skill("note_search", module = "notes"),
                title = "Notiz suchen", description = "", keywords = listOf("notiz suchen", "finde notiz")
            )
        ),
        stopWords = setOf("es", "eine", "ein", "zum", "der", "die", "gibt"),
        language = "de"
    )

    private val polish = AssistantIndex(
        skills = listOf(
            entry("note_create", "Nowa notatka", "nowa notatka", "zanotuj"),
            entry("reminder_create", "Przypomnienie", "przypomnij mi", "nowe przypomnienie")
        ),
        stopWords = setOf("czy", "mi", "dla", "mnie", "cos"),
        language = "pl"
    )

    @Test
    fun `asking whether a thing exists searches for it, asking after many does not`() {
        assertEquals("note_search", understood("Gibt es eine Notiz zum Garten", notes))
        assertEquals("notes", understood("Gibt es Notizen", notes))
    }

    @Test
    fun `where one thing lies is searched for, as where it is`() {
        assertEquals("note_search", understood("Wo liegt die Notiz zum Garten", notes))
        assertEquals("note_search", understood("Wo befindet sich die Notiz zum Garten", notes))
    }

    @Test
    fun `asking whether a fact holds stays with the capability that answers it`() {
        val places = AssistantIndex(
            skills = listOf(
                AssistantSkillEntry(
                    skill = skill("places", AssistantAbility.OPEN, module = "places"),
                    title = "Orte", description = "", keywords = listOf("orte", "ort")
                ),
                AssistantSkillEntry(
                    skill = skill("place_search", module = "places"),
                    title = "Ort suchen", description = "", keywords = listOf("ort suchen", "finde ort")
                ),
                AssistantSkillEntry(
                    skill = skill("closure", module = "places"),
                    title = "Sperrung", description = "", keywords = listOf("sperrung", "zufahrtssperrung")
                )
            ),
            stopWords = setOf("es", "eine", "ein", "am", "gibt"),
            language = "de"
        )
        assertEquals("closure", understood("Gibt es eine Sperrung am Ort Nordhafen", places))
        assertEquals("place_search", understood("Gibt es einen Ort Nordhafen", places))
    }

    @Test
    fun `a Slavic infinitive is the same verb as its imperative`() {
        assertEquals("note_create", understood("Czy możesz zanotować coś dla mnie", polish))
        assertEquals("reminder_create", understood("Możesz mi przypomnieć", polish))
    }

    @Test
    fun `swapped neighbours in a short word are a slip, a changed letter is another word`() {
        val dark = AssistantIndex(
            skills = listOf(entry("dark_mode", "Dark mode", "dark mode", "dark theme"), entry("tasks", "Tasks", "tasks", "task")),
            stopWords = setOf("my", "show"),
            language = "en"
        )
        assertEquals("dark_mode", understood("drak mode", dark))
        assertEquals("tasks", understood("show my taks", dark))
        assertNotEquals("dark_mode", understood("bark mode", dark))
        assertNotEquals("tasks", understood("show my tags", dark))
    }

    private val tasks = AssistantIndex(
        skills = listOf(
            AssistantSkillEntry(skill = skill("notes", AssistantAbility.OPEN), title = "Notizen", description = "", keywords = listOf("notizen", "notiz", "notes")),
            AssistantSkillEntry(skill = skill("tasks", AssistantAbility.OPEN), title = "Aufgaben", description = "", keywords = listOf("aufgaben", "aufgabe", "tasks")),
            AssistantSkillEntry(
                skill = AssistantSkill(
                    id = "reminders_clear", titleRes = 0, descriptionRes = 0, keywordsRes = 0,
                    ability = AssistantAbility.FLOW, icon = AssistantIcon("ITEM", Icons.Outlined.Star),
                    module = "reminders", confirms = true, destroys = true
                ),
                title = "Clear reminders", description = "", keywords = listOf("delete reminders", "clear reminders", "smazat pripominky")
            )
        ),
        stopWords = setOf("die", "der", "the", "my"),
        negationWords = setOf("nicht", "kein", "keine", "not", "dont", "do not", "ne"),
        language = "de"
    )

    @Test
    fun `a correction asks for what follows it, not for what it refused`() {
        assertEquals("tasks", understood("Nicht die Notizen, sondern die Aufgaben", tasks))
        assertEquals("tasks", understood("Nicht die Notizen, die Aufgaben", tasks))
        assertEquals("tasks", understood("Not the notes, the tasks", tasks.copy(language = "en")))
    }

    @Test
    fun `don't is a negation once its apostrophe is gone`() {
        assertEquals(listOf("dont", "delete", "my", "reminders"), AssistantEngine.tokenize("Don't delete my reminders"))
        assertNotEquals("reminders_clear", understood("Don't delete my reminders", tasks.copy(language = "en")))
    }

    @Test
    fun `a Czech verb with its not written on refuses`() {
        val czech = tasks.copy(language = "cs")
        assertTrue(AssistantSemantics.isNegation("nemaz", czech))
        assertFalse(AssistantSemantics.isNegation("nemocnice", czech))
        assertFalse(AssistantSemantics.isNegation("nemaz", tasks))
    }

    @Test
    fun `the word of a date is no inflection of a keyword`() {
        val calendar = AssistantIndex(
            skills = listOf(
                entry("appointment_next", "Nächster Termin", "naechster termin", "was habe ich heute vor"),
                AssistantSkillEntry(
                    skill = skill("appointment_create"),
                    title = "Termin anlegen", description = "",
                    keywords = AssistantVocabulary.keywords("termin anlegen,neuer termin", "de", listOf("termin"), setOf(AssistantWordGroup.CREATE))
                )
            ),
            stopWords = setOf("einen", "ein", "was", "habe", "ich"),
            language = "de"
        )
        assertEquals("appointment_create", understood("Trag nächste Woche einen Termin ein", calendar))
        assertEquals("appointment_next", understood("Wann ist mein nächster Termin", calendar))
        assertEquals("appointment_next", understood("Was habe ich heute vor", calendar))
    }

    @Test
    fun `a keyword that is itself a period still carries`() {
        val week = AssistantIndex(
            skills = listOf(
                AssistantSkillEntry(
                    skill = skill("week_view", AssistantAbility.OPEN, module = "times"),
                    title = "Wochenansicht", description = "", keywords = listOf("diese woche", "wochenansicht")
                ),
                entry("report", "Bericht", "bericht", "auswertung")
            ),
            stopWords = setOf("anzeigen", "diese"),
            language = "de"
        )
        assertEquals("week_view", understood("diese woche anzeigen", week))
        assertTrue(AssistantEngine.asksYesOrNo("Habe ich fuer naechste Woche schon Urlaub beantragt", "de"))
        assertTrue(AssistantEngine.asksYesOrNo("Do I have anything next week", "en"))
        assertFalse(AssistantEngine.asksYesOrNo("Trag naechste Woche einen Termin ein", "de"))
    }

    @Test
    fun `the learned model knows a word only by its concept`() {
        val learned = AssistantIndex(
            skills = listOf(
                entry("appointment_move", "Termin verschieben", "termin verschieben", "termin verlegen"),
                entry("note_edit", "Notiz bearbeiten", "notiz bearbeiten", "notiz aendern")
            ),
            language = "de"
        )
        assertEquals("appointment_move", AssistantEngine.learnedReading("Verabredung verschieben", learned).firstOrNull())
    }

    @Test
    fun `training sentences teach the learned model what the keywords do not say`() {
        fun learned(training: List<String>) = AssistantIndex(
            skills = listOf(
                AssistantSkillEntry(
                    skill = skill("tasks_open"), title = "Offene Aufgaben", description = "",
                    keywords = listOf("offene aufgaben"),
                    trainingPhrases = listOf("offene aufgaben") + training
                ),
                entry("note_edit", "Notiz bearbeiten", "notiz bearbeiten", "notiz aendern")
            ),
            stopWords = setOf("was", "muss", "ich", "noch"),
            language = "de"
        )
        assertTrue(AssistantEngine.learnedReading("Was muss ich heute noch abarbeiten", learned(emptyList())).isEmpty())
        assertEquals(
            "tasks_open",
            AssistantEngine.learnedReading("Was muss ich heute noch abarbeiten", learned(listOf("was muss ich heute abarbeiten"))).firstOrNull()
        )
    }

    @Test
    fun `words that share a concept count as one`() {
        assertTrue(AssistantConcepts.related("termin", "verabredungen"))
        assertTrue(AssistantConcepts.related("naechster", "kommende"))
        assertTrue(AssistantConcepts.related("fehler", "error"))
        assertTrue(AssistantConcepts.related("pristi", "dalsi"))
        assertFalse(AssistantConcepts.related("termin", "kalender"))
        val calendar = AssistantIndex(
            skills = listOf(entry("appointment_next", "Nächster Termin", "naechster termin")),
            language = "de"
        )
        assertEquals("appointment_next", understood("kommende Verabredung", calendar))
    }
}