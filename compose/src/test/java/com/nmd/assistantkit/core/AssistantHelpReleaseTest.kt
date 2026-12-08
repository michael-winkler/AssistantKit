package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An answer about a module is as private as the module.
 *
 * Some areas of a host app hang on a release the backend grants
 * per person. The capabilities were filtered for that from the start; the **answers** were not, and
 * an explanation of a module nobody can open says the same thing as offering it, only in more
 * words. Whoever has no release is not told what stands in there.
 */
class AssistantHelpReleaseTest {

    private val guarded = AssistantHelpEntry(
        id = "guarded",
        module = AssistantFixture.MODULE_WORK_TIME,
        group = "Stempeluhr",
        title = "Die Stempeluhr am Werkstor",
        lines = listOf("Die Stempeluhr am Werkstor steht neben der Pforte.")
    )

    private val named = AssistantHelpEntry(
        id = "named",
        group = "Antragsweg",
        title = "Der Antragsweg zur Abteilungsleitung",
        lines = listOf("Der Antragsweg zur Abteilungsleitung dauert zwei Werktage."),
        skillId = AssistantFixture.request.id
    )

    private val general = AssistantHelpEntry(
        id = "general",
        group = "Ohne Netz",
        title = "Die Anzeige ohne Netz",
        lines = listOf("Die Anzeige ohne Netz nennt den Stand der letzten Antwort.")
    )

    private val index = AssistantFixture.index.copy(help = listOf(guarded, named, general))

    private fun answer(query: String, isOffered: (AssistantSkill) -> Boolean = { true }) =
        AssistantEngine.understand(query, index, isOffered = isOffered)

    @Test
    fun `a released module answers about itself`() {
        val result = answer("Was ist die Stempeluhr am Werkstor")
        assertEquals(guarded, (result as AssistantUnderstanding.Explain).entry)
    }

    /** The one this whole test exists for. */
    @Test
    fun `a withheld module explains nothing about itself`() {
        val result = answer("Was ist die Stempeluhr am Werkstor") {
            it.module != AssistantFixture.MODULE_WORK_TIME
        }
        assertFalse(result.toString(), result is AssistantUnderstanding.Explain)
    }

    /** A released module can still keep a single capability to itself. */
    @Test
    fun `an answer about a withheld capability falls away with it`() {
        assertEquals(named, (answer("Wie lange dauert der Antragsweg") as AssistantUnderstanding.Explain).entry)

        val result = answer("Wie lange dauert der Antragsweg") { it.id != AssistantFixture.request.id }
        assertFalse(result.toString(), result is AssistantUnderstanding.Explain)
    }

    /** What hangs on no module hangs on nothing - it is about the app, not about a release. */
    @Test
    fun `an answer without a module stays`() {
        val result = answer("Was zeigt die Anzeige ohne Netz") {
            it.module != AssistantFixture.MODULE_WORK_TIME
        }
        assertEquals(general, (result as AssistantUnderstanding.Explain).entry)
    }

    /**
     * Fail closed: a module no capability carries has no release to read off.
     *
     * A typo in a hand-written knowledge base lands here, and it loses its answer rather than
     * handing it to everybody.
     */
    @Test
    fun `an answer about an unknown module is not shown`() {
        val unknown = guarded.copy(id = "unknown", module = "no_such_module")
        val result = AssistantEngine.understand(
            query = "Was ist die Stempeluhr am Werkstor",
            index = AssistantFixture.index.copy(help = listOf(unknown))
        )
        assertFalse(result.toString(), result is AssistantUnderstanding.Explain)
    }

    /** And the alternatives under the answer are filtered the same way. */
    @Test
    fun `a withheld answer is not offered as an alternative either`() {
        val result = answer("Die Stempeluhr und die Anzeige ohne Netz") {
            it.module != AssistantFixture.MODULE_WORK_TIME
        }
        val shown = (result as? AssistantUnderstanding.Explain)
            ?.let { listOf(it.entry) + it.more }.orEmpty()

        assertTrue(shown.toString(), shown.none { it.id == guarded.id })
    }
}