package com.nmd.assistantkit.core

import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * What people mean when they say something nobody wrote down: "die Notiz kann ins Altpapier",
 * "poke me at six", "Zaun steht, das war's damit".
 *
 * **Why the catalogue is not enough.** An app teaches its skills with a few sentences each. How people
 * really put it - the turns of phrase, the half sentences, what is left out - no app writes down, and the
 * vectors of [AssistantVectors] know words, not what they say together. A large language model knows, and is
 * a thousand times too large for a phone. So its knowledge of this one matter was handed on to a small
 * network, once and offline: what a sentence to an assistant is about, and what it wants done there.
 *
 * **What it is.** A transformer of a few layers over the vectors of the word pieces, read from the library.
 * It is given what was understood last as well, since "und der Opa" means nothing alone. Nothing is
 * learned or sent on the device, and it takes a few milliseconds.
 *
 * **What it knows is general.** Its [labels] are topics many apps have: an alarm to be set, a parcel to be looked up.
 * For everything else - the cows that are to be milked, a lane in the pool - it learnt from many invented apps to put
 * a sentence near the description of the skill that is meant by it ([placeOf], [placeOfCard]). Which skill of an app is
 * which, [AssistantAcquaintance] finds out by having it read the app's own words. What is said of the assistant itself
 * has its places there too ([itself]), the same for every app. What it was trained on and how it is built again stands
 * in `tools/knowledge`.
 */
internal object AssistantKnowledge {

    /** How many kinds of wishes it tells apart; the last one is [none]. */
    val labels: Int get() = net.labels

    /** What each of them is called: what it is about, and what is to be done. */
    val names: List<String> get() = net.names

    /** The kind that says: nothing an assistant does. */
    val none: Int get() = net.labels - 1

    /** What stands for "nothing was said before". */
    const val NOTHING = -1

    /** How much the nearness of a sentence to a skill counts, and what "nothing of all that" counts against it. */
    val steep: Float get() = net.steep
    val nothing: Float get() = net.nothing

    /** Where a sentence stands that is about the assistant and no app at all, for each [AssistantItself.Topic]. */
    val itself: List<FloatArray> get() = net.itself

    private val net: Net by lazy { Net.read() }

    /** What a text is taken for: how likely each of the [labels], where it stands among all one can say, and what its words are. */
    private class Reading(val kinds: FloatArray, val place: FloatArray, val marks: List<AssistantMark>)

    /** The sentences read last: one turn asks about the same words several times. */
    private val known = object : LinkedHashMap<String, Reading>(REMEMBERED, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Reading>): Boolean = size > REMEMBERED
    }

    /**
     * How likely [text] means each of the [labels], summing to one.
     *
     * @param before the kind of what was understood last in this conversation, or [NOTHING].
     */
    fun of(text: String, before: Int = NOTHING): FloatArray = read(text, before).kinds

    /** Where [text] stands: near what means the same, and near the skills it is said to. One unit long. */
    fun placeOf(text: String): FloatArray = read(text, NOTHING).place

    /** Where a skill stands of which an app says [card]: its title, what it does, an example and its keywords. */
    fun placeOfCard(card: String): FloatArray = net.read(AssistantVectors.cut(card), labels, net.longestCard).place

    /** What each word of [text] is: the thing itself, somebody, a day, a time - or nothing but the asking. */
    fun marksOf(text: String): List<AssistantMark> = read(text, NOTHING).marks

    private fun read(text: String, before: Int): Reading {
        val key = "$before $text"
        synchronized(known) { known[key] }?.let { return it }
        return net.read(AssistantVectors.cut(text), before, net.longest).also { synchronized(known) { known[key] = it } }
    }

    /** One matrix, a row for each value that goes in. Most of the work is adding up such rows. */
    private class Matrix(val rows: Int, val columns: Int, val values: FloatArray) {

        /** Adds [from] times this onto [into]. */
        fun times(from: FloatArray, into: FloatArray) {
            for (i in 0 until rows) {
                val by = from[i]
                // Half of what the second step of a layer is given is nothing at all.
                if (by == 0f) continue
                val row = i * columns
                for (j in 0 until columns) into[j] += by * values[row + j]
            }
        }

        fun addRow(row: Int, into: FloatArray) {
            for (j in 0 until columns) into[j] += values[row * columns + j]
        }
    }

    private class Layer(
        val query: Matrix, val key: Matrix, val value: Matrix, val out: Matrix,
        val wide: Matrix, val bias: FloatArray, val narrow: Matrix, val first: FloatArray, val second: FloatArray
    )

    private class Net(
        val names: List<String>, val scale: Float, val heads: Int, val longest: Int, val longestCard: Int,
        val input: Matrix, val places: Matrix, val before: Matrix, val signs: Matrix, val start: FloatArray,
        val layers: List<Layer>, val last: FloatArray, val out: Matrix, val bias: FloatArray,
        val space: Matrix, val steep: Float, val nothing: Float, val marks: Matrix, val lean: FloatArray, itself: Matrix
    ) {
        val itself: List<FloatArray> = List(itself.rows) { row -> FloatArray(itself.columns).also { itself.addRow(row, it) } }
        val labels: Int = names.size
        private val width = input.columns

        fun read(text: AssistantVectors.Cut, before: Int, most: Int): Reading {
            val count = minOf(text.pieces.size, most) + LEADING
            val state = Array(count) { FloatArray(width) }
            for (j in 0 until width) state[0][j] = start[j]
            this.before.addRow(before + 1, state[1])
            val vector = FloatArray(input.rows)
            for (at in LEADING until count) {
                vector.fill(0f)
                AssistantVectors.addTo(vector, text.pieces[at - LEADING])
                for (d in vector.indices) vector[d] *= scale
                input.times(vector, state[at])
                val sign = text.signs[at - LEADING]
                if (sign > 0) signs.addRow(sign - 1, state[at])
            }
            for (at in 0 until count) places.addRow(at, state[at])
            layers.forEach { step(it, state) }

            // What the first place gathered, and what all of them say on average.
            val sum = FloatArray(width)
            val even = FloatArray(width)
            val words = Array(text.words.size) { FloatArray(lean.size) }
            val parts = IntArray(text.words.size)
            for (at in 0 until count) {
                norm(state[at], last, even)
                val share = if (at == 0) 1f + 1f / count else 1f / count
                for (j in 0 until width) sum[j] += share * even[j]
                // A word is what its pieces are on average.
                if (at < LEADING) continue
                val word = text.of[at - LEADING]
                marks.times(even, words[word])
                parts[word]++
            }
            val scores = bias.copyOf()
            out.times(sum, scores)
            val place = FloatArray(space.columns)
            space.times(sum, place)
            var squares = TINY
            for (value in place) squares += value * value
            for (j in place.indices) place[j] /= sqrt(squares)
            return Reading(softmax(scores), place, words.mapIndexed { at, sums ->
                // What nobody can read is no more than asking.
                if (parts[at] == 0) AssistantMark(text.words[at], FloatArray(lean.size).also { it[0] = 1f })
                else AssistantMark(text.words[at], softmax(FloatArray(lean.size) { sums[it] / parts[at] + lean[it] }))
            })
        }

        private fun step(layer: Layer, state: Array<FloatArray>) {
            val count = state.size
            val queries = Array(count) { FloatArray(width) }
            val keys = Array(count) { FloatArray(width) }
            val values = Array(count) { FloatArray(width) }
            val even = FloatArray(width)
            for (at in 0 until count) {
                norm(state[at], layer.first, even)
                layer.query.times(even, queries[at])
                layer.key.times(even, keys[at])
                layer.value.times(even, values[at])
            }
            val size = width / heads
            val steep = 1f / sqrt(size.toFloat())
            val mixed = FloatArray(width)
            val weights = FloatArray(count)
            for (at in 0 until count) {
                mixed.fill(0f)
                for (head in 0 until heads) {
                    val from = head * size
                    for (other in 0 until count) {
                        var sum = 0f
                        for (j in from until from + size) sum += queries[at][j] * keys[other][j]
                        weights[other] = sum * steep
                    }
                    softmax(weights)
                    for (other in 0 until count) {
                        val by = weights[other]
                        val value = values[other]
                        for (j in from until from + size) mixed[j] += by * value[j]
                    }
                }
                layer.out.times(mixed, state[at])
            }
            val wide = FloatArray(layer.bias.size)
            for (at in 0 until count) {
                norm(state[at], layer.second, even)
                for (j in wide.indices) wide[j] = layer.bias[j]
                layer.wide.times(even, wide)
                for (j in wide.indices) if (wide[j] < 0f) wide[j] = 0f
                layer.narrow.times(wide, state[at])
            }
        }

        /** Brings [from] to one size, whatever a layer added to it. */
        private fun norm(from: FloatArray, by: FloatArray, into: FloatArray) {
            var squares = 0f
            for (j in from.indices) squares += from[j] * from[j]
            val shrink = 1f / sqrt(squares / from.size + TINY)
            for (j in from.indices) into[j] = from[j] * by[j] * shrink
        }

        private fun softmax(scores: FloatArray): FloatArray {
            val top = scores.max()
            var sum = 0f
            for (j in scores.indices) {
                scores[j] = exp(scores[j] - top)
                sum += scores[j]
            }
            for (j in scores.indices) scores[j] /= sum
            return scores
        }

        companion object {
            fun read(): Net {
                val stream = AssistantKnowledge::class.java.getResourceAsStream(RESOURCE) ?: error("$RESOURCE missing")
                val buffer = ByteBuffer.wrap(DataInputStream(stream.buffered()).use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
                val magic = ByteArray(MAGIC.length).also { buffer.get(it) }
                check(String(magic, Charsets.US_ASCII) == MAGIC) { "$RESOURCE is no knowledge" }
                fun floats(count: Int) = FloatArray(count) { buffer.float }

                // One byte for each weight, and for each row how much a step is worth.
                fun matrix(rows: Int, columns: Int): Matrix {
                    val steps = floats(rows)
                    val bytes = ByteArray(rows * columns).also { buffer.get(it) }
                    return Matrix(rows, columns, FloatArray(bytes.size) { bytes[it] * steps[it / columns] })
                }
                val given = buffer.int
                val width = buffer.int
                val layers = buffer.int
                val heads = buffer.int
                val wide = buffer.int
                val longest = buffer.int
                val longestCard = buffer.int
                val names = String(ByteArray(buffer.int).also { buffer.get(it) }, Charsets.UTF_8).split('\n')
                val scale = buffer.float
                var space = 0
                return Net(
                    names = names, scale = scale, heads = heads, longest = longest, longestCard = longestCard,
                    // Behind the kinds of what was said before stands the sign that a skill describes itself.
                    input = matrix(given, width), places = matrix(longestCard + LEADING, width), before = matrix(names.size + 2, width),
                    signs = matrix(AssistantVectors.signs, width), start = floats(width),
                    layers = List(layers) {
                        Layer(
                            query = matrix(width, width), key = matrix(width, width), value = matrix(width, width), out = matrix(width, width),
                            wide = matrix(width, wide), bias = floats(wide), narrow = matrix(wide, width), first = floats(width), second = floats(width)
                        )
                    },
                    last = floats(width), out = matrix(width, names.size), bias = floats(names.size),
                    space = matrix(width, buffer.int.also { space = it }), steep = buffer.float, nothing = buffer.float,
                    marks = matrix(width, buffer.int), lean = floats(AssistantMark.Kind.entries.size),
                    itself = matrix(buffer.int, space)
                )
            }
        }
    }

    private const val RESOURCE = "/com/nmd/assistantkit/assistant-knowledge.bin"
    private const val MAGIC = "AKK4"

    /** What stands before the words: the place that gathers all of it, and what was understood last. */
    private const val LEADING = 2
    private const val TINY = 1e-6f
    private const val REMEMBERED = 64
}
