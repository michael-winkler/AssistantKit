package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.core.AssistantDecision
import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantIndex
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Fits the weights of [AssistantDecision.Evidence] - a tool, not a check, and skipped unless asked
 * for:
 *
 * ```
 * ASSISTANT_FIT=1 ./gradlew :compose:testDebugUnitTest --tests '*AssistantDecisionFitTest' --rerun
 * ```
 *
 * Needed when something it weighs changes: the networks, the vectors, the points of the rules.
 *
 * **What it learns from.** Every sentence is read by an index that was not taught its line, once
 * with everything the trainer holds and once with a single sentence per line, so the weights suit
 * a host with much training as well as one with little - and once by one that was taught nothing at
 * all. The sentences from outside the app count [NOISE_WEIGHT] times: there are few of them, and
 * acting on one is the worse mistake.
 *
 * **In which order.** First the weights of the first look, which knows nothing of how people talk.
 * Then those of the second one, from the sentences alone that the first one leaves open.
 *
 * What it cannot know from here is how sentences look that nobody in this repository made up, and
 * apps that are nothing like the one of the corpus. The weights in use were fitted with some of
 * both as well, so what comes out of this differs a little from them.
 *
 * **What it proves.** The weights are first fitted without each language in turn and measured on
 * that one. Only when a language nobody fitted for gains as well are they about evidence and not
 * about this catalogue. The report, weights at the end, goes to
 * `build/reports/assistant-decision-fit.md`; they are carried over into the code by hand.
 */
class AssistantDecisionFitTest {

    /** The evidence of one sentence: a row per choice, "none of these" last; [meant] is the right one. */
    private class Case(val rows: List<FloatArray>, val meant: Int, val weight: Float)

    /** How much an app was taught. */
    private enum class Taught { MUCH, LITTLE, NOTHING }

    /** What one look at the sentences sees. */
    private class Look(val name: String, val taught: Set<Taught>, val isFirst: Boolean, val inUse: (AssistantDecision.Evidence) -> Float)

    @Test
    fun `fit the weights of the decision`() {
        assumeTrue(System.getenv("ASSISTANT_FIT") != null)
        val report = StringBuilder("# Weights of the decision\n")
        val taught = setOf(Taught.MUCH, Taught.LITTLE)
        listOf(
            Look("alone", taught, isFirst = true) { it.alone },
            Look("taught", taught, isFirst = false) { it.taught },
            Look("untaught", setOf(Taught.NOTHING), isFirst = false) { it.untaught }
        ).forEach { look ->
            val cases = LANGUAGES.associateWith { language -> look.taught.flatMap { gather(language, it, look.isFirst) } }
            report.appendLine("\n## ${look.name}\n")
            LANGUAGES.forEach { left ->
                val weights = fit(cases.filterKeys { it != left }.values.flatten())
                report.appendLine("Without $left, measured on it: ${measure(cases.getValue(left), weights)}")
            }
            val weights = fit(cases.values.flatten())
            report.appendLine("\nAll languages: ${measure(cases.values.flatten(), weights)}\n")
            AssistantDecision.Evidence.entries.forEach {
                report.appendLine("- ${it.name}: ${"%.2f".format(Locale.ROOT, weights[it.ordinal])} (in use: ${look.inUse(it)})")
            }
        }
        File("build/reports").mkdirs()
        File("build/reports/assistant-decision-fit.md").writeText(report.toString())
    }

    private fun gather(language: String, much: Taught, isFirst: Boolean): List<Case> {
        val index = CorpusCatalog.index(language)
        val training = CorpusTraining.all(language)
        val taught = training.values.flatten().map { it.text }.toSet()
        val used = if (much == Taught.MUCH) training else training.mapValues { (_, list) ->
            list.groupBy { it.line }.map { it.value.first() }
        }
        val outside = index.outOfScopeExamples
        return (0 until FOLDS).flatMap { fold ->
            val folded = index.copy(
                skills = index.skills.map { entry ->
                    entry.copy(
                        trainingPhrases = entry.trainingPhrases.filterNot { it in taught } + if (much == Taught.NOTHING) emptyList()
                        else used[entry.skill.id].orEmpty().filter { it.line % FOLDS != fold }.map { it.text }
                    )
                },
                outOfScopeExamples = outside.filterIndexed { i, _ -> i % FOLDS != fold }
            )
            val held = used.flatMap { (skill, list) ->
                // The first two of a line's variants: a line with fifty is no fifty times as important.
                list.filter { it.line % FOLDS == fold }.groupBy { it.line }.values
                    .flatMap { it.take(VARIANTS) }.map { it.text to skill }
            } + outside.filterIndexed { i, _ -> i % FOLDS == fold }.map { it to null }
            held.mapNotNull { (sentence, skill) -> read(folded, sentence, skill, isFirst) }
        }
    }

    private fun read(index: AssistantIndex, sentence: String, skill: String?, isFirst: Boolean): Case? {
        val context = AssistantEngine.openContextOf(sentence, index, TODAY) ?: return null
        val skills = index.skills.map { it.skill }
        val rows = skills.map { AssistantDecision.evidenceOf(it, context) }
        val first = rows + AssistantDecision.evidenceOfNone(context)
        if (isFirst) first.forEach { row -> NOT_YET_KNOWN.forEach { row[it.ordinal] = 0f } }
        else if (AssistantDecision.isSettled(skills, shares(first, IN_USE), context)) return null
        return Case(
            rows = if (isFirst) first else rows + AssistantDecision.evidenceOfNone(context, doubt = context.known.none),
            meant = if (skill == null) skills.size else skills.indexOfFirst { it.id == skill },
            weight = if (skill == null) NOISE_WEIGHT else 1f
        )
    }

    /** Softmax regression over the choices of each case, by Adam; deterministic. */
    private fun fit(cases: List<Case>): FloatArray {
        val size = AssistantDecision.Evidence.entries.size
        val weights = FloatArray(size)
        val mean = FloatArray(size)
        val spread = FloatArray(size)
        val total = cases.sumOf { it.weight.toDouble() }.toFloat()
        for (step in 1..STEPS) {
            val gradient = FloatArray(size) { -DECAY * weights[it] }
            cases.forEach { case ->
                val shares = shares(case.rows, weights)
                case.rows.forEachIndexed { k, row ->
                    val pull = ((if (k == case.meant) 1f else 0f) - shares[k]) * case.weight / total
                    for (i in 0 until size) gradient[i] += pull * row[i]
                }
            }
            val rate = RATE * (1f - 0.9f * step / STEPS)
            for (i in 0 until size) {
                mean[i] = 0.9f * mean[i] + 0.1f * gradient[i]
                spread[i] = 0.99f * spread[i] + 0.01f * gradient[i] * gradient[i]
                val first = mean[i] / (1 - Math.pow(0.9, step.toDouble()).toFloat())
                val second = spread[i] / (1 - Math.pow(0.99, step.toDouble()).toFloat())
                weights[i] += rate * first / (sqrt(second) + 1e-8f)
                // What speaks for something never ends up speaking against it, whatever else makes up for it.
                val isAgainst = AssistantDecision.Evidence.entries[i].alone < 0
                weights[i] = if (isAgainst) minOf(weights[i], 0f) else maxOf(weights[i], 0f)
            }
        }
        return weights
    }

    private fun shares(rows: List<FloatArray>, weights: FloatArray): FloatArray {
        val scores = FloatArray(rows.size) { k ->
            var sum = 0f
            val row = rows[k]
            for (i in row.indices) sum += row[i] * weights[i]
            sum
        }
        val top = scores.max()
        val shares = FloatArray(scores.size) { exp(scores[it] - top) }
        val total = shares.sum()
        return FloatArray(shares.size) { shares[it] / total }
    }

    private fun measure(cases: List<Case>, weights: FloatArray): String {
        var right = 0
        var wrong = 0
        var quiet = 0
        var loud = 0
        cases.forEach { case ->
            val shares = shares(case.rows, weights)
            val best = shares.indices.maxBy { shares[it] }
            val acts = best != shares.lastIndex && shares[best] >= 0.5f
            when {
                case.meant == shares.lastIndex -> if (acts) loud++ else quiet++
                acts && best == case.meant -> right++
                acts -> wrong++
            }
        }
        val meant = cases.size - loud - quiet
        return "acts right ${percent(right, meant)}, wrong ${percent(wrong, meant)}; " +
            "from outside: acts ${percent(loud, loud + quiet)} (${cases.size} sentences)"
    }

    private fun percent(part: Int, of: Int) = "%.1f %%".format(Locale.ROOT, 100.0 * part / of.coerceAtLeast(1))

    private companion object {
        val LANGUAGES = listOf("de", "en", "pl", "cs")
        val IN_USE = FloatArray(AssistantDecision.Evidence.entries.size) { AssistantDecision.Evidence.entries[it].alone }

        /** What only the second look knows. */
        val NOT_YET_KNOWN = listOf(AssistantDecision.Evidence.KNOWN, AssistantDecision.Evidence.NONE_KNOWN)
        val TODAY: LocalDate = LocalDate.of(2026, 3, 11)
        const val FOLDS = 5
        const val VARIANTS = 2
        const val NOISE_WEIGHT = 4f
        const val STEPS = 120
        const val RATE = 0.15f
        const val DECAY = 2e-4f
    }
}
