package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantIndex
import com.nmd.assistantkit.core.AssistantParallel
import com.nmd.assistantkit.core.AssistantPeriods
import com.nmd.assistantkit.core.AssistantUnderstanding
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.Properties

/**
 * The trainer: how much the intent model learns from the training sentences, and how well it
 * reads sentences it has **not** seen.
 *
 * **Cross-validation.** The sentences are split into [FOLDS] parts by the line they were written
 * in. Each part is held out in turn, the model is trained on the rest and asked for the held-out
 * sentences. A hit is the meant skill in first place; an abstention is the model declining to
 * guess - which is allowed, it only asks back then. Wrong is the number that matters.
 *
 * **No leak.** A training sentence that is also a sentence of [CorpusCases] is withheld by
 * [CorpusTraining] and counted here: the corpus measures understanding, and a sentence learnt by
 * heart measures nothing.
 *
 * **The floor.** `src/test/resources/training-floor.properties` holds parameters and held-out hits
 * per language. Fewer fails; more is raised in the same change (skill `train`).
 *
 * The report goes to `build/reports/assistant-training.md`.
 */
class AssistantTrainingTest {

    private data class Fold(
        val hits: Int,
        val abstained: Int,
        val wrong: List<String>,
        val total: Int,
        val reasons: Map<String, List<String>>
    )

    @Test
    fun `the model learns and reads what it has not seen`() {
        val floors = Properties().apply {
            File("src/test/resources/training-floor.properties").takeIf { it.exists() }?.reader()?.use { load(it) }
        }
        // One language after another, each with its folds at once: all languages and folds
        // together held sixty models in memory and ran out of it.
        val rows = LANGUAGES.map { language -> language to measure(CorpusCatalog.index(language), CorpusTraining.all(language)) }
        val report = buildString {
            appendLine("# AssistantKit training")
            appendLine()
            appendLine("| Language | Sentences | Withheld | Lines | Parameters | Held-out hits | Abstained | Wrong | |")
            appendLine("|---|---|---|---|---|---|---|---|---|")
            rows.forEach { (language, row) ->
                val (sentences, lines, parameters, fold) = row
                val notes = listOfNotNull(
                    floor(floors, "$language.parameters", parameters),
                    floor(floors, "$language.heldout", fold.hits),
                    floor(floors, "$language.acted", row.endToEnd.acted)
                ).joinToString("; ")
                appendLine(
                    "| $language | $sentences | ${CorpusTraining.withheld[language].orEmpty().size} | $lines | $parameters | ${fold.hits} / ${fold.total} " +
                        "(${percent(fold.hits, fold.total)}) | ${fold.abstained} | ${fold.wrong.size} | $notes |"
                )
            }
            appendLine()
            appendLine("Whole assistant on held-out sentences (rules plus a model that has not seen them):")
            appendLine()
            appendLine("| Language | Acted right | Asked back with it | Acted wrong |")
            appendLine("|---|---|---|---|")
            rows.forEach { (language, row) ->
                val e = row.endToEnd
                appendLine("| $language | ${e.acted} / ${row.sentences} (${percent(e.acted, row.sentences)}) | ${e.offered} | ${e.wrong.size} |")
            }
            appendLine()
            appendLine("| Language | Abstained: short | unknown word | weak |")
            appendLine("|---|---|---|---|")
            rows.forEach { (language, row) ->
                val r = row.fold.reasons
                appendLine("| $language | ${r["short"].orEmpty().size} | ${r["unknown"].orEmpty().size} | ${r["weak"].orEmpty().size} |")
            }
            rows.forEach { (language, row) ->
                val unknown = row.fold.reasons["unknown"].orEmpty()
                    .map { it.substringAfterLast(" - ") }.groupingBy { it }.eachCount()
                    .entries.sortedByDescending { it.value }.take(UNKNOWN_SHOWN)
                if (unknown.isEmpty()) return@forEach
                appendLine()
                appendLine("## $language - words unknown when held out (most frequent)")
                appendLine()
                appendLine(unknown.joinToString(", ") { "${it.key} (${it.value})" })
            }
            rows.forEach { (language, row) ->
                if (row.endToEnd.wrong.isEmpty()) return@forEach
                appendLine()
                appendLine("## $language - the assistant acted wrong")
                appendLine()
                row.endToEnd.wrong.forEach { appendLine("- $it") }
            }
            rows.forEach { (language, row) ->
                if (row.fold.wrong.isEmpty()) return@forEach
                appendLine()
                appendLine("## $language - read wrong when held out")
                appendLine()
                row.fold.wrong.forEach { appendLine("- $it") }
            }
        }
        File("build/reports/assistant-training.md").apply { parentFile?.mkdirs() }.writeText(report)
        println(report)

        val dropped = rows.flatMap { (language, row) ->
            listOfNotNull(
                below(floors, "$language.parameters", row.parameters),
                below(floors, "$language.heldout", row.fold.hits),
                below(floors, "$language.acted", row.endToEnd.acted)
            )
        }
        assertTrue("Below the training floor:\n" + dropped.joinToString("\n"), dropped.isEmpty())
    }

    /** The whole assistant on held-out sentences: acted right, asked back with it, acted wrong. */
    private data class EndToEnd(val acted: Int, val offered: Int, val wrong: List<String>)

    private data class Row(val sentences: Int, val lines: Int, val parameters: Int, val fold: Fold, val endToEnd: EndToEnd)

    private fun measure(index: AssistantIndex, training: Map<String, List<CorpusTraining.Sentence>>): Row {
        val sentences = training.values.flatten()
        val lines = sentences.map { it.line }.distinct()
        val parts = AssistantParallel.map(FOLDS) { fold -> fold(index, training, fold) }
        val reasons = linkedMapOf<String, MutableList<String>>()
        parts.forEach { part -> part.fold.reasons.forEach { (k, v) -> reasons.getOrPut(k) { mutableListOf() } += v } }
        return Row(
            sentences.size, lines.size, index.intentModel.parameters,
            Fold(parts.sumOf { it.fold.hits }, parts.sumOf { it.fold.abstained }, parts.flatMap { it.fold.wrong }, sentences.size, reasons),
            EndToEnd(parts.sumOf { it.endToEnd.acted }, parts.sumOf { it.endToEnd.offered }, parts.flatMap { it.endToEnd.wrong })
        )
    }

    /** One fold of [measure]: its lines forgotten, a model trained on the rest, all of them read. */
    private fun fold(index: AssistantIndex, training: Map<String, List<CorpusTraining.Sentence>>, fold: Int): Row {
        var hits = 0
        var acted = 0
        var offered = 0
        val actedWrong = mutableListOf<String>()
        var abstained = 0
        val wrong = mutableListOf<String>()
        val reasons = linkedMapOf<String, MutableList<String>>()
        run {
            val heldOut = training.mapValues { (_, list) -> list.filter { it.line % FOLDS == fold } }
            val held = heldOut.values.flatten().map { it.text }.toSet()
            if (held.isEmpty()) return@run
            val folded = index.copy(
                skills = index.skills.map { entry -> entry.copy(trainingPhrases = entry.trainingPhrases.filterNot { it in held }) }
            )
            val model = folded.intentModel
            heldOut.forEach { (skill, list) ->
                list.forEach { sentence ->
                    val parameters = AssistantPeriods.words(sentence.text, today) + index.negationWords
                    when (val understood = AssistantEngine.understand(sentence.text, folded, today)) {
                        is AssistantUnderstanding.Act ->
                            if (understood.skill.id == skill) acted++
                            else actedWrong += "\"${sentence.text}\" (line ${sentence.line}) -> ${understood.skill.id}, meant $skill"
                        is AssistantUnderstanding.NeedsClarification ->
                            if (understood.candidates.any { it.id == skill }) offered++
                        else -> Unit
                    }
                    val got = model.predict(sentence.text, parameters).firstOrNull()?.skill?.id
                    when (got) {
                        skill -> hits++
                        null -> {
                            abstained++
                            val reason = model.abstention(sentence.text, parameters).orEmpty()
                            reasons.getOrPut(reason.substringBefore(":")) { mutableListOf() } +=
                                "\"${sentence.text}\" ($skill)" + reason.substringAfter(":", "").let { if (it.isEmpty()) "" else " -$it" }
                        }
                        else -> wrong += "\"${sentence.text}\" (line ${sentence.line}) -> $got, meant $skill"
                    }
                }
            }
        }
        return Row(0, 0, 0, Fold(hits, abstained, wrong, 0, reasons), EndToEnd(acted, offered, actedWrong))
    }

    private fun floor(floors: Properties, key: String, got: Int): String? {
        val floor = floors.getProperty(key)?.toIntOrNull() ?: return "no floor for $key"
        return when {
            got > floor -> "raise $key to $got"
            got < floor -> "DROPPED $key"
            else -> null
        }
    }

    private fun below(floors: Properties, key: String, got: Int): String? {
        val floor = floors.getProperty(key)?.toIntOrNull() ?: return null
        return if (got < floor) "$key: $got < $floor" else null
    }

    private fun percent(part: Int, whole: Int) = if (whole == 0) "-" else "%.0f %%".format(100.0 * part / whole)

    /** The corpus's day: "morgen" reads the same on every run. */
    private val today = LocalDate.of(2026, 3, 11)

    private companion object {
        val LANGUAGES = listOf("de", "en", "pl", "cs")
        const val FOLDS = 5
        const val UNKNOWN_SHOWN = 60
    }
}