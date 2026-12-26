package com.nmd.assistantkit.core

import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import kotlin.math.sqrt

/**
 * What a sentence means, as a vector - the meaning the catalogue's own words do not carry.
 *
 * The rules and the learned model know the words a catalogue wrote down. A person says
 * "Vermerk" where the catalogue wrote "Notiz", "Verabredung" where it wrote "Termin", and both
 * of them fall silent. These vectors were learned once, from a great deal of text in
 * many languages (a static multilingual embedding distilled from a sentence transformer, MIT
 * licensed), so words of the same meaning lie close together whether or not a catalogue has
 * ever used them. Nothing is learned or sent on the device: the table is read from the library.
 *
 * **How it is stored.** The 264,833 word pieces of the Latin-script languages, each a 256-wide
 * vector kept as 32 one-byte codes into 32 small codebooks (product quantisation) - a 500 MB
 * model in 12 MB, with a few points of quality given up. A sentence is cut into pieces the way the
 * original tokenizer does it (the most probable split by the pieces' Unigram scores), and its
 * vector is the mean of its pieces' vectors.
 */
internal object AssistantVectors {

    /** How wide one vector is. */
    val width: Int get() = table.parts * table.part

    private val table: Table by lazy { Table.read() }

    /**
     * The unit vector of [text]; all zeros for a text without a single known piece.
     */
    fun of(text: String): FloatArray {
        val result = FloatArray(width)
        val pieces = table.cut(wordsOf(text).map { it.text })
        if (pieces.isEmpty()) return result
        pieces.forEach { table.add(it.id, result) }
        var squares = 0f
        for (d in result.indices) squares += result[d] * result[d]
        val length = sqrt(squares)
        if (length > 0f) for (d in result.indices) result[d] /= length
        return result
    }

    /**
     * A text cut into its word pieces, for [AssistantKnowledge] to read in their order.
     *
     * @param pieces the pieces.
     * @param signs for each of them which sign of punctuation it is, counted from one - no sign has a piece of its own -, or zero.
     * @param of for each of them the word it is part of.
     * @param words where every word stands in the text; a sign of punctuation is a word by itself.
     */
    class Cut(val pieces: IntArray, val signs: IntArray, val of: IntArray, val words: List<IntRange>)

    /** [text] in pieces. */
    fun cut(text: String): Cut {
        val words = wordsOf(text)
        val parts = table.cut(words.map { it.text })
        // Which word a piece belongs to tells where it begins; the space before a word is the word's.
        val starts = IntArray(words.size)
        for (at in 1 until words.size) starts[at] = starts[at - 1] + words[at - 1].text.length + 1
        var word = 0
        val of = IntArray(parts.size) { at ->
            while (word + 1 < words.size && starts[word + 1] <= parts[at].from) word++
            word
        }
        return Cut(
            pieces = IntArray(parts.size) { parts[it].id },
            signs = IntArray(parts.size) { at -> words[of[at]].text.singleOrNull()?.let(PUNCTUATION::indexOf)?.plus(1) ?: 0 },
            of = of,
            words = words.map { it.place }
        )
    }

    /** How many signs of punctuation there are. */
    val signs: Int get() = PUNCTUATION.length

    /** One word as the table knows it, and where it stands in what was typed. */
    private class Word(val text: String, val place: IntRange)

    /** As the original tokenizer has it: a sign of punctuation stands as a word of its own. */
    private fun wordsOf(text: String): List<Word> {
        val result = ArrayList<Word>()
        val word = StringBuilder()
        var first = 0
        var last = -1
        fun end() {
            if (word.isNotEmpty()) result += Word(word.toString(), first..last)
            word.clear()
        }
        clusters(text).forEach { place ->
            // "½" is written as three characters, and an "ü" may have been typed as two.
            Normalizer.normalize(text.substring(place), Normalizer.Form.NFKC).forEach { char ->
                if (char.isWhitespace()) return@forEach end()
                if (char in PUNCTUATION) end()
                if (word.isEmpty()) first = place.first
                word.append(char)
                last = place.last
                if (char in PUNCTUATION) end()
            }
        }
        end()
        return result
    }

    /** Every character of [text] with the accents that were typed behind it. */
    private fun clusters(text: String): Sequence<IntRange> = sequence {
        var at = 0
        while (at < text.length) {
            var end = at + if (text[at].isHighSurrogate() && at + 1 < text.length) 2 else 1
            while (end < text.length && text[end].category == CharCategory.NON_SPACING_MARK) end++
            yield(at until end)
            at = end
        }
    }

    /** Adds the vector of [piece] onto [into]. */
    fun addTo(into: FloatArray, piece: Int) = table.add(piece, into)

    /** The cosine of two unit vectors. */
    fun similarity(one: FloatArray, other: FloatArray): Float {
        var sum = 0f
        for (d in one.indices) sum += one[d] * other[d]
        return sum
    }

    /**
     * Whether people write [word], so that it is no slip of another one: the table has it as it is, or it was put together
     * from two of them - "weiter|geben". A slip falls into small pieces, "ido|it", "trott|l".
     */
    fun isWord(word: String): Boolean = listOf(word, word.lowercase(), word.lowercase().replaceFirstChar { it.titlecase() }).any(table::isWord)

    /** A piece of the table and where it begins in the words it was cut from. */
    private class Piece(val id: Int, val from: Int)

    private class Table(
        val parts: Int,
        val part: Int,
        val books: FloatArray,
        val index: HashMap<String, Int>,
        val scores: FloatArray,
        val codes: ByteArray,
        val longest: Int
    ) {

        /** Adds the vector of piece [id] onto [into]. */
        fun isWord(word: String): Boolean {
            if (SPACE + word in index) return true
            val cut = (LEAST_FIRST..word.length - 1).mapNotNull { at ->
                val (first, second) = (index[SPACE + word.take(at)] ?: return@mapNotNull null) to (index[word.drop(at)] ?: return@mapNotNull null)
                at to scores[first] + scores[second]
            }.maxByOrNull { it.second }?.first ?: return false
            return word.length - cut >= LEAST_SECOND
        }

        fun add(id: Int, into: FloatArray) {
            for (m in 0 until parts) {
                val code = codes[id * parts + m].toInt() and BYTE
                val from = (m * CODES + code) * part
                val to = m * part
                for (d in 0 until part) into[to + d] += books[from + d]
            }
        }

        /**
         * The most probable split of [words] into known pieces (Viterbi over the Unigram scores).
         * A character no piece starts with is stepped over at a heavy cost.
         */
        fun cut(words: List<String>): List<Piece> {
            if (words.isEmpty()) return emptyList()
            val s = words.joinToString(separator = SPACE, prefix = SPACE)
            val n = s.length
            val best = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
            val from = IntArray(n + 1) { -1 }
            val piece = IntArray(n + 1) { -1 }
            best[0] = 0.0
            for (i in 0 until n) {
                if (best[i] == Double.NEGATIVE_INFINITY) continue
                val end = minOf(n, i + longest)
                for (j in i + 1..end) {
                    val id = index[s.substring(i, j)] ?: continue
                    val value = best[i] + scores[id]
                    if (value > best[j]) {
                        best[j] = value; from[j] = i; piece[j] = id
                    }
                }
                if (best[i + 1] == Double.NEGATIVE_INFINITY) {
                    best[i + 1] = best[i] + UNKNOWN; from[i + 1] = i; piece[i + 1] = -1
                }
            }
            val result = ArrayList<Piece>()
            var j = n
            while (j > 0) {
                if (piece[j] >= 0) result += Piece(piece[j], from[j])
                j = from[j]
            }
            return result.asReversed()
        }

        companion object {
            fun read(): Table {
                val stream = AssistantVectors::class.java.getResourceAsStream(RESOURCE)
                    ?: error("$RESOURCE missing")
                val bytes = DataInputStream(stream.buffered()).use { it.readBytes() }
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val magic = ByteArray(MAGIC.length).also { buffer.get(it) }
                check(String(magic, Charsets.US_ASCII) == MAGIC) { "$RESOURCE is no vector table" }
                val count = buffer.int
                val parts = buffer.int
                val part = buffer.int
                val books = FloatArray(parts * CODES * part).also { buffer.asFloatBuffer().get(it) }
                buffer.position(buffer.position() + books.size * Float.SIZE_BYTES)
                val blob = ByteArray(buffer.int).also { buffer.get(it) }
                val tokens = String(blob, Charsets.UTF_8).split('\n')
                check(tokens.size == count) { "$RESOURCE holds ${tokens.size} pieces, says $count" }
                val scores = FloatArray(count).also { buffer.asFloatBuffer().get(it) }
                buffer.position(buffer.position() + count * Float.SIZE_BYTES)
                val codes = ByteArray(count * parts).also { buffer.get(it) }
                val index = HashMap<String, Int>(count * 2)
                tokens.forEachIndexed { i, token -> index[token] = i }
                return Table(parts, part, books, index, scores, codes, tokens.maxOf { it.length })
            }
        }
    }

    private const val RESOURCE = "/com/nmd/assistantkit/assistant-vectors.bin"

    /** How many letters the two words have at least that one was put together from: "ab|stellen". */
    private const val LEAST_FIRST = 2
    private const val LEAST_SECOND = 5
    private const val MAGIC = "AKV1"
    private const val CODES = 256
    private const val BYTE = 0xff

    /** What the original tokenizer puts before every word. */
    private const val SPACE = "▁"

    /** The signs the original tokenizer puts apart from the words around them. */
    private const val PUNCTUATION = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

    /** What stepping over an unknown character costs - far below any piece's score. */
    private const val UNKNOWN = -20.0
}