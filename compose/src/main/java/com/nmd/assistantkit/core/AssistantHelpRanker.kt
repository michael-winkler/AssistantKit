package com.nmd.assistantkit.core

import kotlin.math.ln

/**
 * Orders the answers of the knowledge base by how well they fit a question - BM25F.
 *
 * **Why not the points.** The engine's help score counts how many words of the question stand in
 * an answer: a heading word four, a text word one. That is the right scale for the one decision it
 * makes - explain, or act - and the wrong one for choosing **between** answers. Every word counts
 * the same there, so "App" and "Fingerabdruck" weigh alike, and a long paragraph collects points
 * by being long. Search engines settled this decades ago: a word that only one answer carries
 * separates more than a word all of them carry (inverse document frequency), a hit in a short
 * field means more than a hit in a long one (length normalisation), and a heading is worth more
 * than a sentence (field weights). BM25F is the standard form of all three.
 *
 * **What it does not do.** It never decides whether the help answers at all - the engine's points
 * still do that, unchanged - and it learns nothing: every number comes from the knowledge base
 * of the language at hand, counted when the index is built.
 *
 * @param help the answers, in one language.
 * @param stopWords the words that say nothing about a subject.
 */
internal class AssistantHelpRanker(
    help: List<AssistantHelpEntry>,
    private val stopWords: Set<String>
) {

    private class Document(val entry: AssistantHelpEntry, val fields: List<List<String>>)

    private val documents = help.map { entry ->
        Document(entry, listOf(words(entry.title), words(entry.group), words(entry.text)))
    }

    private val averages: List<Double> = FIELD_WEIGHTS.indices.map { field ->
        documents.map { it.fields[field].size }.average().takeIf { it > 0 } ?: 1.0
    }

    /**
     * How well each answer fits [tokens], best first; answers that share no word are left out.
     *
     * The order is the point - the figures are only comparable within one question.
     */
    fun rank(tokens: List<String>): List<Pair<AssistantHelpEntry, Double>> {
        val terms = tokens.filter { it.length >= MIN_WORD && it !in stopWords }.distinct()
        if (terms.isEmpty() || documents.isEmpty()) return emptyList()

        val idf = terms.associateWith { term ->
            val carrying = documents.count { document ->
                document.fields.any { field -> field.any { weight(term, it) > 0.0 } }
            }
            ln(1.0 + (documents.size - carrying + HALF) / (carrying + HALF))
        }

        return documents.mapNotNull { document ->
            val score = terms.sumOf { term ->
                val frequency = FIELD_WEIGHTS.indices.sumOf { field ->
                    val words = document.fields[field]
                    val hits = words.sumOf { weight(term, it) }
                    val norm = 1.0 - B + B * words.size / averages[field]
                    FIELD_WEIGHTS[field] * hits / norm
                }
                idf.getValue(term) * frequency * (K1 + 1.0) / (frequency + K1)
            }
            if (score > 0.0) document.entry to score else null
        }.sortedByDescending { it.second }
    }

    /**
     * How much one word of an answer counts for one word of the question.
     *
     * The same word fully; a shared beginning of four letters or more - "urlaub" in
     * "urlaubstage", "melde" in "meldung" - at [PREFIX_WEIGHT], the same line the engine's own
     * text matching draws.
     */
    private fun weight(term: String, word: String): Double = when {
        term == word -> 1.0
        minOf(term.length, word.length) >= MIN_TERM &&
                (word.startsWith(term) || term.startsWith(word)) -> PREFIX_WEIGHT
        else -> 0.0
    }

    private fun words(text: String): List<String> =
        AssistantEngine.tokenize(text).filter { it.length >= MIN_WORD && it !in stopWords }

    private companion object {

        /** Heading, group, text - a word in the heading says most about what an answer is. */
        val FIELD_WEIGHTS = listOf(3.0, 1.5, 1.0)

        /** The usual saturation of BM25: the third hit of a word adds little to the second. */
        const val K1 = 1.2

        /** The usual length normalisation: a long field's hits count for less. */
        const val B = 0.75

        const val HALF = 0.5

        /** A shared beginning is evidence, not the word itself. */
        const val PREFIX_WEIGHT = 0.6

        /** The shortest beginning that counts - the engine's own `MIN_PREFIX_LENGTH`. */
        const val MIN_TERM = 4

        /**
         * The shortest word that counts at all, written out in full. Three letters, because
         * "App" and "Lab" are whole subjects - as a beginning they would match half the language.
         */
        const val MIN_WORD = 3
    }
}