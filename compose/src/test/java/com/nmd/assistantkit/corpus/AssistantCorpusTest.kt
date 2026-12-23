package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.core.AssistantConcepts
import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantUnderstanding
import com.nmd.assistantkit.core.AssistantVocabulary
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.Properties

/**
 * How much of natural speech the core understands - measured on every test run, and never allowed
 * to drop.
 *
 * Every category of [CorpusCases] is run against [CorpusCatalog]. A sentence counts as understood
 * when the assistant acts on exactly the skill it means; for [CorpusCases.NO_ACTION] when it does
 * not act at all. Asking back counts as not understood: it is better than a wrong act, but it is not
 * what the sentence said.
 *
 * **The floor.** `src/test/resources/corpus-floor.properties` holds, per category, how many
 * sentences were understood when it was last raised. Fewer fails the build - an improvement for one
 * kind of sentence that costs another shows up here, not in somebody's app. More is an improvement:
 * raise the floor in the same change (skill `improve-matching`), so that it is kept.
 *
 * The report with every sentence that missed goes to `build/reports/assistant-corpus.md`.
 */
class AssistantCorpusTest {

    /** A fixed day: "morgen" and "nächste Woche" must read the same on every run. */
    private val today = LocalDate.of(2026, 3, 11)

    private data class Outcome(
        val case: CorpusCases.Case, val got: AssistantUnderstanding, val request: String, val isSeveral: Boolean
    ) {
        val understood: Boolean
            get() = when {
                !request.contains(case.carries, ignoreCase = true) -> false
                case.expected == CorpusCases.NO_ACTION -> got !is AssistantUnderstanding.Act
                isSeveral -> (got as? AssistantUnderstanding.Act)?.all() == case.expected
                else -> (got as? AssistantUnderstanding.Act)?.skill?.id == case.expected
            }

        /**
         * Not understood, but asked back with the meant skill among the choices: one tap away
         * rather than lost. Shown in the report, never counted as understood.
         */
        val offered: Boolean
            get() = !understood &&
                    (got as? AssistantUnderstanding.NeedsClarification)?.candidates
                        ?.any { it.id == case.expected } == true
    }

    @Test
    fun theCoreUnderstandsAtLeastAsMuchAsBefore() {
        val floors = Properties().apply {
            File("src/test/resources/corpus-floor.properties").reader(Charsets.UTF_8).use { load(it) }
        }
        val results = CorpusCases.ALL.associateWith { category ->
            val index = CorpusCatalog.index(category.language)
            category.cases.map {
                if (category.key.endsWith(CorpusCases.DIALOGUE)) {
                    val turn = CorpusDialogues.lastTurn(it.sentence, index, today)
                    Outcome(it, turn.reading.result, turn.request, isSeveral = false)
                } else {
                    val got = AssistantEngine.understand(it.sentence, index, today)
                    Outcome(it, got, it.sentence, isSeveral = category.key.endsWith(CorpusCases.SEVERAL))
                }
            }
        }

        writeReport(results, floors)

        val missingFloor = results.keys.map { it.key }.filterNot { floors.containsKey(it) }
        assertTrue("categories without a floor in corpus-floor.properties: $missingFloor", missingFloor.isEmpty())

        val dropped = results.mapNotNull { (category, outcomes) ->
            val floor = floors.getProperty(category.key).toInt()
            val hits = outcomes.count { it.understood }
            if (hits < floor) "${category.key}: $hits < $floor" else null
        }
        assertTrue(
            "the core understands fewer sentences than before - see build/reports/assistant-corpus.md: $dropped",
            dropped.isEmpty()
        )
    }

    /**
     * What the core knows, counted - the library's answer to "how many parameters": the words it
     * reads a sentence with, the concepts that make one word stand for another, the keywords the
     * neutral catalogue expands to, and the numbers the intent model learnt from them.
     */
    private fun StringBuilder.appendKnowledge() {
        appendLine()
        appendLine("## Knowledge")
        appendLine()
        appendLine("Concepts: ${AssistantConcepts.families} families, ${AssistantConcepts.words} words in four languages.")
        appendLine()
        appendLine("| Language | Verb words | Keywords (expanded) | Model parameters |")
        appendLine("|---|---|---|---|")
        listOf("de", "en", "pl", "cs").forEach { language ->
            val index = CorpusCatalog.index(language)
            val verbs = AssistantVocabulary.groups(language).values.sumOf { it.size }
            val keywords = index.skills.sumOf { it.keywords.size }
            appendLine("| $language | $verbs | $keywords | ${index.intentModel.parameters} |")
        }
    }

    private fun writeReport(results: Map<CorpusCases.Category, List<Outcome>>, floors: Properties) {
        val total = results.values.sumOf { it.size }
        val hits = results.values.sumOf { list -> list.count { it.understood } }
        val report = buildString {
            appendLine("# AssistantKit corpus")
            appendLine()
            appendLine("Understood: **$hits of $total** (" + percent(hits, total) + ")")
            val offered = results.values.sumOf { list -> list.count { it.offered } }
            appendLine()
            appendLine("Asked back with the meant one among the choices: $offered")
            appendLine()
            appendLine("| Category | Language | Understood | Floor | |")
            appendLine("|---|---|---|---|---|")
            results.forEach { (category, outcomes) ->
                val got = outcomes.count { it.understood }
                val floor = floors.getProperty(category.key)?.toIntOrNull()
                val note = when {
                    floor == null -> "no floor"
                    got > floor -> "raise the floor to $got"
                    got < floor -> "DROPPED"
                    else -> ""
                }
                appendLine(
                    "| ${category.title} (`${category.key}`) | ${category.language} | $got / ${outcomes.size} " +
                        "(${percent(got, outcomes.size)}) | ${floor ?: "-"} | $note |"
                )
            }
            appendKnowledge()
            results.forEach { (category, outcomes) ->
                val missed = outcomes.filterNot { it.understood }
                if (missed.isEmpty()) return@forEach
                appendLine()
                appendLine("## ${category.title} - not understood")
                appendLine()
                missed.forEach {
                    val request = it.request.takeIf { request -> request != it.case.sentence }?.let { said -> " with \"$said\"" }.orEmpty()
                    appendLine("- \"${it.case.sentence}\" -> ${describe(it.got)}$request, meant: ${it.case.expected}")
                }
            }
        }
        File("build/reports/assistant-corpus.md").apply { parentFile?.mkdirs() }.writeText(report)
    }

    private fun percent(part: Int, whole: Int) = if (whole == 0) "-" else "%.0f %%".format(100.0 * part / whole)

    private fun describe(result: AssistantUnderstanding): String = when (result) {
        is AssistantUnderstanding.Act -> result.all() + " (" + "%.2f".format(result.confidence) + ")"
        is AssistantUnderstanding.Explain -> "help:" + result.entry.id
        is AssistantUnderstanding.NeedsClarification ->
            "asked back (" + result.doubt.name + ": " + result.candidates.joinToString { it.id } + ")"
        is AssistantUnderstanding.Unclear -> "unclear"
    }

    private companion object {

        /** Everything the sentence asks for, as [CorpusCases] writes it. */
        fun AssistantUnderstanding.Act.all(): String =
            (listOfNotNull(skill, also) + further).joinToString(CorpusCases.AND) { it.id }
    }
}
