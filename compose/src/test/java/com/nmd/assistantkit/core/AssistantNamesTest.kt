package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Whose name it is has no say in what is wanted. */
class AssistantNamesTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun aNameIsKnownInTheFormsItIsSaidIn() {
        listOf("tobias", "leonie", "annas", "gemma", "trevor", "tomkowi", "julii", "petrovi", "petr").forEach {
            assertTrue(it, AssistantNames.isName(it))
        }
    }

    /** Names that are words as well stay words: "mark", "will", "rose". */
    @Test
    fun aWordIsNoName() {
        listOf("mark", "will", "rose", "grace", "holly", "notiz", "termin", "butter", "heute", "seznam", "lista", "ma", "je").forEach {
            assertFalse(it, AssistantNames.isName(it))
        }
    }

    @Test
    fun anyNameLeadsWhereEveryOtherDoes() {
        listOf("Tobias", "Leonie", "Mehmet", "Carla").forEach { name ->
            assertEquals(name, CorpusCatalog.MESSAGE_SEND, skill("de", "Schreib $name, dass ich später komme"))
            assertEquals(name, CorpusCatalog.CONTACT_CALL, skill("de", "Ruf mal bei $name an"))
        }
        listOf("Craig", "Megan", "Julian").forEach { name ->
            assertEquals(name, CorpusCatalog.MESSAGE_SEND, skill("en", "Text $name that I'll be late"))
        }
    }

    private fun skill(language: String, sentence: String) =
        (AssistantEngine.understand(sentence, CorpusCatalog.index(language), today) as? AssistantUnderstanding.Act)?.skill?.id
}
