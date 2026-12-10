package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import com.nmd.assistantkit.corpus.CorpusTraining
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * [AssistantTraining] as a host calls it: its own index, its own sentences per skill. Every
 * sentence is read exactly once by the model and once by the whole assistant, and held-out reading
 * is better than chance on the reference catalogue.
 */
class AssistantTrainingApiTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun `every sentence is read once and most are read right`() {
        val index = CorpusCatalog.index("en")
        val sentences = CorpusTraining.all("en").mapValues { (_, list) -> list.map { it.text } }
        val result = AssistantTraining.crossValidate(index, sentences, today)

        val total = sentences.values.sumOf { it.size }
        assertEquals(total, result.sentences)
        assertEquals(total, result.modelHits + result.modelAbstained + result.modelWrong.size)
        assertTrue(result.acted + result.offered + result.actedWrong.size <= total)
        assertTrue("parameters ${result.parameters}", result.parameters > 0)
        assertTrue("held-out hits ${result.modelHits} of $total", result.modelHits > total / 3)
        assertTrue(
            "wrong ${result.modelWrong.size} against hits ${result.modelHits}",
            result.modelWrong.size < result.modelHits
        )
    }

    @Test
    fun `a wrong reading names what was meant and what was read`() {
        val index = CorpusCatalog.index("en")
        val sentences = CorpusTraining.all("en").mapValues { (_, list) -> list.map { it.text } }
        val result = AssistantTraining.crossValidate(index, sentences, today)
        result.modelWrong.forEach { reading ->
            assertTrue(reading.meant in sentences)
            assertTrue(reading.got != null && reading.got != reading.meant)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `one fold is no cross-validation`() {
        AssistantTraining.crossValidate(AssistantIndex(), emptyMap(), today, folds = 1)
    }
}