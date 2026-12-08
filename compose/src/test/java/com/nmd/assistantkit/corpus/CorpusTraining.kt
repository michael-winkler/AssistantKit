package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.core.AssistantEngine
import java.io.File

/**
 * The training sentences of [CorpusCatalog] - what a host gives through `trainingRes`.
 *
 * One file per language, `src/test/resources/training/<language>.txt`:
 *
 * ```
 * ## note_create
 * Schreib mir {das|etwas} {auf|bitte auf}
 * Halte fest, dass ich Milch kaufen muss
 * ```
 *
 * A `## <skill id>` line starts the sentences of a skill; `#` starts a comment. `{a|b}` writes one
 * sentence per alternative - `{a|}` makes a word optional - and every sentence of one line is held
 * out together when [AssistantTrainingTest] cross-validates, so a line cannot vouch for itself.
 *
 * **Never a corpus sentence.** An alternative can spell out a sentence of [CorpusCases] by chance;
 * such a sentence is withheld from training (and counted in the report), because a sentence
 * learnt by heart would make the corpus measure memory instead of understanding.
 */
internal object CorpusTraining {

    /** One sentence and the line it was written in. */
    data class Sentence(val text: String, val line: Int)

    private val cache = mutableMapOf<String, Map<String, List<Sentence>>>()

    /** Sentences left out per language because the corpus holds them. */
    val withheld = mutableMapOf<String, MutableList<Sentence>>()

    private val corpus: Set<String> by lazy {
        CorpusCases.ALL.flatMap { it.cases }.map { normalized(it.sentence) }.toSet()
    }

    fun normalized(text: String) = AssistantEngine.tokenize(text).joinToString(" ")

    fun of(language: String, skill: String): List<Sentence> = all(language)[skill].orEmpty()

    fun all(language: String): Map<String, List<Sentence>> = cache.getOrPut(language) {
        val file = File("src/test/resources/training/$language.txt")
        if (!file.exists()) return@getOrPut emptyMap()
        val result = linkedMapOf<String, MutableList<Sentence>>()
        var skill: String? = null
        file.readLines(Charsets.UTF_8).forEachIndexed { number, raw ->
            val line = raw.trim()
            when {
                line.startsWith("## ") -> skill = line.removePrefix("## ").trim()
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val owner = checkNotNull(skill) { "$language.txt:${number + 1}: a sentence before the first ## skill" }
                    expand(line).map { Sentence(it, number + 1) }.forEach { sentence ->
                        if (normalized(sentence.text) in corpus) {
                            withheld.getOrPut(language) { mutableListOf() } += sentence
                        } else {
                            result.getOrPut(owner) { mutableListOf() } += sentence
                        }
                    }
                }
            }
        }
        result
    }

    /** Every sentence a line with `{a|b}` alternatives stands for. */
    fun expand(line: String): List<String> {
        val open = line.indexOf('{')
        if (open < 0) return listOf(line.replace(Regex("\\s+"), " ").trim())
        val close = line.indexOf('}', open)
        require(close > open) { "unclosed { in: $line" }
        require('{' !in line.substring(open + 1, close)) { "nested { in: $line" }
        return line.substring(open + 1, close).split('|').flatMap { choice ->
            expand(line.substring(0, open) + choice + line.substring(close + 1))
        }.distinct()
    }
}