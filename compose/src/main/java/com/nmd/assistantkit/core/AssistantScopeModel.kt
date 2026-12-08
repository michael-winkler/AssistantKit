package com.nmd.assistantkit.core

import kotlin.math.exp
import kotlin.math.ln

/**
 * Whether a sentence is about this app at all - an explicit out-of-scope class.
 *
 * **Why a class of its own.** The matcher turns away what reaches nothing, and that is most of
 * the world. What it cannot turn away is a question from outside that happens to share a word with
 * the catalogue: "Was kostet ein neues Auto" reached the news through "neues", "Stell einen Wecker
 * auf sieben" the job postings through "stell". A sentence like that is not a weak request, it is
 * no request - and the way to know is to have seen such sentences.
 *
 * **What it learns from.** Two documents per language, both shipped with the app: everything the
 * catalogue says (keywords and titles - the in-scope side) and a hand-written list of questions
 * nobody asks this app (`assistant_out_of_scope_examples` - the out-of-scope side). A multinomial
 * Naive Bayes over whole words with equal priors, counted when the index is built;
 * deterministic, nothing learned at runtime, no conversation stored. Character trigrams were
 * measured too and did worse (32 instead of 34 of 40 held-out questions turned away, and a
 * payslip question lost): their shapes made "Lohnzettel" look like the world outside.
 *
 * **What it may do.** Only turn an answer into "not understood" - never start, open or choose
 * anything. Which is why it can sit behind every reading without touching a risk class.
 */
internal class AssistantScopeModel private constructor(
    private val inside: Map<String, Double>,
    private val outside: Map<String, Double>,
    private val ignored: Set<String>
) {

    /**
     * How likely [query] is to be from outside the app, between 0 and 1; `0.5` when it shares
     * nothing with either side.
     */
    fun outside(query: String): Double {
        val features = features(tokens(query, ignored)).filterKeys { it in inside || it in outside }
        if (features.isEmpty() || outside.isEmpty()) return NEUTRAL
        val score = features.entries.sumOf { (feature, weight) ->
            weight * ((outside[feature] ?: outsideUnseen) - (inside[feature] ?: insideUnseen))
        }
        return 1.0 / (1.0 + exp(-score))
    }

    private val insideUnseen = inside[UNSEEN] ?: 0.0
    private val outsideUnseen = outside[UNSEEN] ?: 0.0

    companion object {

        private const val NEUTRAL = 0.5
        private const val SMOOTHING = 0.1
        private const val UNSEEN = "\u0000"
        private const val MAX_WORD_LENGTH = 48

        fun train(inScope: List<String>, outOfScope: List<String>, ignored: Set<String>): AssistantScopeModel {
            val inside = counts(inScope, ignored)
            val outside = counts(outOfScope, ignored)
            val vocabulary = (inside.keys + outside.keys).size
            return AssistantScopeModel(
                inside = likelihoods(inside, vocabulary),
                outside = likelihoods(outside, vocabulary),
                ignored = ignored
            )
        }

        /** Each distinct phrase is one unit of evidence, spread over its features. */
        private fun counts(phrases: List<String>, ignored: Set<String>): Map<String, Double> {
            val result = HashMap<String, Double>()
            phrases.map { tokens(it, ignored) }.filter { it.isNotEmpty() }.distinct().forEach { phrase ->
                val vector = features(phrase)
                val mass = vector.values.sum()
                vector.forEach { (feature, value) -> result.merge(feature, value / mass, Double::plus) }
            }
            return result
        }

        private fun likelihoods(counts: Map<String, Double>, vocabulary: Int): Map<String, Double> {
            if (counts.isEmpty()) return emptyMap()
            val total = counts.values.sum() + SMOOTHING * vocabulary
            return counts.mapValues { (_, count) -> ln((count + SMOOTHING) / total) } +
                    (UNSEEN to ln(SMOOTHING / total))
        }

        private fun tokens(text: String, ignored: Set<String>): List<String> =
            AssistantEngine.tokenize(text).filter {
                it.length in 3..MAX_WORD_LENGTH && it.all(Char::isLetter) && it !in ignored
            }.distinct()

        /** One feature per word - see the class comment for why no trigrams. */
        private fun features(tokens: List<String>): Map<String, Double> {
            val result = HashMap<String, Double>()
            tokens.forEach { token ->
                result["w:$token"] = 1.0
            }
            return result
        }
    }
}