package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** A list called by its name, put to use, and asked for by what is in it. */
class AssistantListNameTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun theNameOfAListOpensIt() {
        assertEquals(CorpusCatalog.SHOPPING, read("Einkaufsliste", "de"))
        assertEquals(CorpusCatalog.SHOPPING, read("Die Einkaufsliste bitte", "de"))
    }

    @Test
    fun aWordMoreIsTheAction() {
        assertEquals(CorpusCatalog.SHOPPING_ADD, read("Auf die Einkaufsliste", "de"))
        assertEquals(CorpusCatalog.SHOPPING_ADD, read("Milch auf die Einkaufsliste", "de"))
        assertEquals(CorpusCatalog.SHOPPING_CLEAR, read("Einkaufsliste leeren", "de"))
    }

    @Test
    fun aListAboutSomethingIsASearch() {
        assertEquals(CorpusCatalog.NOTE_SEARCH, read("Pokaż moje notatki dotyczące podatków", "pl"))
        assertEquals(CorpusCatalog.NOTE_SEARCH, read("Ukaž moje poznámky k daním", "cs"))
    }

    @Test
    fun aDayIsNoTopic() {
        assertEquals(CorpusCatalog.NOTES, read("Zeig mir die Notizen für morgen", "de"))
        assertEquals(CorpusCatalog.NOTES, read("Show me my notes", "en"))
    }

    private fun read(sentence: String, language: String): String =
        when (val result = AssistantEngine.understand(sentence, CorpusCatalog.index(language), today)) {
            is AssistantUnderstanding.Act -> result.skill.id
            else -> "$sentence -> $result"
        }
}
