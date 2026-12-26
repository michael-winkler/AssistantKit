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
 * It is given what was understood last as well, since "und für die Nachbarn?" means nothing alone. Nothing is
 * learned or sent on the device, and it takes some ten milliseconds.
 *
 * **What it knows is general.** Its [labels] are topics any app may have or not have: an alarm to be set, a parcel to be
 * looked up. And where something is to be seen, it knows which of the [looks] at it is wanted, whatever the thing is: all
 * of it, the next one, how many there are. Which skill of an app is which of them, [AssistantAcquaintance] finds out by
 * having it read the app's own words. What it was trained on stands in `.agents/features/matching.md`.
 */
internal object AssistantKnowledge {

    /** How many kinds of wishes it tells apart; the last one is [none]. */
    val labels: Int get() = net.labels

    /** What each of them is called: what it is about, and what is to be done. */
    val names: List<String> get() = net.names

    /**
     * What may be wanted of a thing that is to be seen: `all` of it, what there is on a certain `day`, the `next`, `one` of a
     * certain name, the `number` that sums it up, the `last`, what is still `open`, or the `state` it is in right now.
     */
    val looks: List<String> get() = net.looks

    /**
     * What somebody may be saying who wants nothing an assistant does: `thanks`, `rude`, `who` it is, a question about the
     * `world`, an `order` for somebody else, a mere `remark`, and so on.
     */
    val sayings: List<String> get() = net.sayings

    /** The kind that says: nothing an assistant does. */
    val none: Int get() = labels - 1

    /** What stands for "nothing was said before". */
    const val NOTHING = -1

    private val net: Net by lazy { Net.read() }

    /** The sentences read last: one turn asks about the same words several times. */
    private val known = object : LinkedHashMap<String, Meaning>(REMEMBERED, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Meaning>): Boolean = size > REMEMBERED
    }

    /**
     * What a sentence means to the network.
     *
     * @property kinds how likely each of the [labels], summing to one.
     * @property looks how likely each of the [looks], summing to one. It says something only where something is to be seen.
     * @property sayings how likely each of the [sayings], summing to one. It says something only where [none] is meant.
     */
    class Meaning(val kinds: FloatArray, val looks: FloatArray, val sayings: FloatArray)

    /** How likely [text] means each of the [labels], summing to one. */
    fun of(text: String, before: Int = NOTHING): FloatArray = meaningOf(text, before).kinds

    /**
     * What [text] means.
     *
     * @param before the kind of what was understood last in this conversation, or [NOTHING].
     */
    fun meaningOf(text: String, before: Int = NOTHING): Meaning {
        val key = "$before $text"
        synchronized(known) { known[key] }?.let { return it }
        return net.read(AssistantVectors.piecesOf(text), before).also { synchronized(known) { known[key] = it } }
    }

    /** One matrix, a row for each value that goes in. Most of the work is adding up such rows. */
    private class Matrix(val values: Array<FloatArray>) {
        val rows: Int = values.size

        /**
         * Adds each of [from] times this onto its place in [into].
         *
         * Nearly all the time goes by in here, and most of that in waiting for the weights: so four rows of them are fetched
         * once, for all the words of the sentence. Each row is an array of its own, so that all five are gone through with one
         * and the same index. Only then does the machine work out several places at a time.
         */
        fun times(from: Array<FloatArray>, into: Array<FloatArray>) {
            val whole = rows - rows % 4
            for (row in 0 until whole step 4) for (at in from.indices) {
                val by = from[at]
                addFour(into[at], values[row], values[row + 1], values[row + 2], values[row + 3], by[row], by[row + 1], by[row + 2], by[row + 3])
            }
            for (row in whole until rows) for (at in from.indices) addRow(row, into[at], from[at][row])
        }

        private fun addFour(into: FloatArray, a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, byA: Float, byB: Float, byC: Float, byD: Float) {
            for (j in into.indices) into[j] += byA * a[j] + byB * b[j] + byC * c[j] + byD * d[j]
        }

        fun addRow(row: Int, into: FloatArray, by: Float = 1f) {
            val own = values[row]
            for (j in into.indices) into[j] += by * own[j]
        }
    }

    /** Brings what stands in one place to one size, whatever was added to it. */
    private class Norm(val by: FloatArray, val plus: FloatArray) {
        fun apply(to: FloatArray) {
            var sum = 0f
            for (value in to) sum += value
            val mean = sum / to.size
            var squares = 0f
            for (value in to) squares += (value - mean) * (value - mean)
            val shrink = 1f / sqrt(squares / to.size + TINY)
            for (j in to.indices) to[j] = (to[j] - mean) * shrink * by[j] + plus[j]
        }
    }

    /** A matrix, and what is added whatever goes in. */
    private class Step(val matrix: Matrix, val plus: FloatArray) {
        fun of(from: Array<FloatArray>): Array<FloatArray> = Array(from.size) { plus.copyOf() }.also { matrix.times(from, it) }
        fun of(from: FloatArray): FloatArray = of(arrayOf(from)).first()
    }

    private class Layer(
        val query: Step, val key: Step, val value: Step, val out: Step, val first: Norm,
        val wide: Step, val narrow: Step, val second: Norm
    )

    /**
     * What the pieces of words mean to the network. The commonest have vectors of their own, put together from patterns; the
     * rest get theirs from those of [AssistantVectors].
     */
    private class Pieces(val rest: Step, val own: Map<Int, Int>, val parts: Int, val books: FloatArray, val codes: ByteArray) {
        private val part = rest.plus.size / parts

        fun of(piece: Int): FloatArray {
            val at = own[piece] ?: return rest.of(FloatArray(rest.matrix.rows).also { AssistantVectors.addTo(it, piece) })
            val vector = FloatArray(rest.plus.size)
            for (k in 0 until parts) {
                val from = (k * PATTERNS + (codes[at * parts + k].toInt() and BYTE)) * part
                books.copyInto(vector, k * part, from, from + part)
            }
            return vector
        }
    }

    private class Net(
        val names: List<String>, val heads: Int, val longest: Int, val pieces: Pieces,
        val places: Matrix, val before: Matrix, val start: FloatArray, val first: Norm, val layers: List<Layer>,
        val out: Step, val looks: List<String>, val look: Step, val sayings: List<String>, val saying: Step
    ) {
        val labels: Int = names.size
        private val width = start.size

        fun read(said: IntArray, before: Int): Meaning {
            val count = minOf(said.size, longest) + LEADING
            val state = Array(count) { at -> if (at == 0) start.copyOf() else if (at == 1) FloatArray(width) else pieces.of(said[at - LEADING]) }
            this.before.addRow(before + 1, state[1])
            for (at in 0 until count) {
                places.addRow(at, state[at])
                first.apply(state[at])
            }
            layers.forEach { step(it, state) }

            // What all of them say on average.
            val mean = FloatArray(width)
            for (place in state) for (j in 0 until width) mean[j] += place[j] / count
            return Meaning(softmax(out.of(mean)), softmax(look.of(mean)), softmax(saying.of(mean)))
        }

        private fun step(layer: Layer, state: Array<FloatArray>) {
            val count = state.size
            val queries = layer.query.of(state)
            val keys = layer.key.of(state)
            val values = layer.value.of(state)
            val size = width / heads
            val steep = 1f / sqrt(size.toFloat())
            val weights = FloatArray(count)
            val mixed = Array(count) { FloatArray(width) }
            for (at in 0 until count) for (head in 0 until heads) {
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
                    for (j in from until from + size) mixed[at][j] += by * value[j]
                }
            }
            add(layer.out.of(mixed), state)
            state.forEach(layer.first::apply)
            val wide = layer.wide.of(state)
            for (place in wide) for (j in place.indices) place[j] = bent(place[j])
            add(layer.narrow.of(wide), state)
            state.forEach(layer.second::apply)
        }

        private fun add(from: Array<FloatArray>, into: Array<FloatArray>) {
            for (at in into.indices) for (j in into[at].indices) into[at][j] += from[at][j]
        }


        /**
         * Lets through what is above nothing and hardly anything of what is below it: x times the share of a bell curve left
         * of x. Worked out beforehand, for it is asked thousands of times a sentence.
         */
        private fun bent(x: Float): Float {
            if (x >= FAR) return x
            if (x <= -FAR) return 0f
            val at = (x + FAR) * FINE
            val k = at.toInt()
            return BENT[k] + (BENT[k + 1] - BENT[k]) * (at - k)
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
            private const val FAR = 6f
            private const val FINE = 128
            private const val TWELVE = 12

            /** The share of a bell curve is added up from the left, in steps finer than those kept. */
            private val BENT: FloatArray = run {
                val points = (2 * FAR * FINE).toInt() + 2
                var share = 0.0
                FloatArray(points) { at ->
                    val x = at.toDouble() / FINE - FAR
                    if (at > 0) for (k in 0 until TWELVE) {
                        val y = x - (k + 0.5) / (TWELVE * FINE)
                        share += exp(-y * y / 2) / sqrt(2 * Math.PI) / (TWELVE * FINE)
                    }
                    (x * share).toFloat()
                }
            }

            fun read(): Net {
                val stream = AssistantKnowledge::class.java.getResourceAsStream(RESOURCE) ?: error("$RESOURCE missing")
                val buffer = ByteBuffer.wrap(DataInputStream(stream.buffered()).use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
                val magic = ByteArray(MAGIC.length).also { buffer.get(it) }
                check(String(magic, Charsets.US_ASCII) == MAGIC) { "$RESOURCE is no knowledge" }
                fun floats(count: Int) = FloatArray(count) { buffer.float }
                fun bytes(count: Int) = ByteArray(count).also { buffer.get(it) }
                fun words() = String(bytes(buffer.int), Charsets.UTF_8).split('\n')

                // One byte for each weight, and for each row how much a step is worth.
                fun matrix(rows: Int, columns: Int): Matrix {
                    val steps = floats(rows)
                    val bytes = bytes(rows * columns)
                    return Matrix(Array(rows) { row -> FloatArray(columns) { bytes[row * columns + it] * steps[row] } })
                }

                // Half a byte for each weight, and a step for every few of them: most of the file is this.
                fun halves(rows: Int, columns: Int): Matrix {
                    val steps = FloatArray(rows * columns / GROUP) { half(buffer.short.toInt() and SHORT) }
                    val bytes = bytes(rows * columns / 2)
                    return Matrix(Array(rows) { row ->
                        FloatArray(columns) { column ->
                            val at = row * columns + column
                            val two = bytes[at / 2].toInt() and BYTE
                            ((if (at % 2 == 0) two and HALF_BYTE else two shr HALF_BITS) - MIDDLE) * steps[at / GROUP]
                        }
                    })
                }
                val given = buffer.int
                val width = buffer.int
                val layers = buffer.int
                val heads = buffer.int
                val wide = buffer.int
                val longest = buffer.int
                val names = words()
                fun norm() = Norm(floats(width), floats(width))
                fun step(rows: Int, columns: Int) = Step(halves(rows, columns), floats(columns))
                fun head(size: Int) = Step(matrix(width, size), floats(size))
                val rest = Step(matrix(given, width), floats(width))
                val count = buffer.int
                val parts = buffer.int
                val own = HashMap<Int, Int>(count * 2).also { map -> repeat(count) { map[buffer.int] = it } }
                val part = width / parts
                val books = FloatArray(parts * PATTERNS * part)
                repeat(parts) { k ->
                    val by = buffer.float
                    repeat(PATTERNS * part) { books[k * PATTERNS * part + it] = buffer.get() * by }
                }
                val pieces = Pieces(rest, own, parts, books, bytes(count * parts))
                val places = matrix(longest + LEADING, width)
                val before = matrix(names.size + 1, width)
                val start = floats(width)
                val first = norm()
                val steps = List(layers) {
                    Layer(
                        query = step(width, width), key = step(width, width), value = step(width, width), out = step(width, width), first = norm(),
                        wide = step(width, wide), narrow = step(wide, width), second = norm()
                    )
                }
                val out = head(names.size)
                val looks = words()
                val look = head(looks.size)
                val sayings = words()
                return Net(names, heads, longest, pieces, places, before, start, first, steps, out, looks, look, sayings, head(sayings.size))
            }

            /** A number of sixteen bits. */
            private fun half(bits: Int): Float {
                val exponent = bits shr 10 and 0x1f
                val fraction = (bits and 0x3ff) / 1024f
                return if (exponent == 0) fraction * SMALLEST else (1 + fraction) * Float.fromBits(exponent - 15 + 127 shl 23)
            }
            private const val SMALLEST = 6.103515625e-5f
        }
    }

    private const val RESOURCE = "/com/nmd/assistantkit/assistant-knowledge.bin"
    private const val MAGIC = "AKK4"
    private const val PATTERNS = 256
    private const val GROUP = 64
    private const val MIDDLE = 8
    private const val HALF_BITS = 4
    private const val HALF_BYTE = 0xf
    private const val BYTE = 0xff
    private const val SHORT = 0xffff

    /** What stands before the words: the place that gathers all of it, and what was understood last. */
    private const val LEADING = 2
    private const val TINY = 1e-12f
    private const val REMEMBERED = 64
}
