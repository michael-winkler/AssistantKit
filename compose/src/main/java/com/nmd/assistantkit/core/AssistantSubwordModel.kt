package com.nmd.assistantkit.core

import java.nio.ByteBuffer
import java.util.Random
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * A small classifier over the pieces of words: every word, its letter groups of three to five and
 * every pair of neighbouring words are hashed into a fixed table of vectors; the mean of a
 * sentence's vectors is normalised, passed through one gated layer and weighed against every class.
 *
 * **Why pieces.** "Notizbuch", "Notizbücher" and "Buch mit Notizen" share most of their letter
 * groups, so a class taught one of them recognises the others without anybody writing them down;
 * a typing slip still shares most of its groups with the word meant. Pairs of words carry what
 * single words cannot: "wie viele" is not "wie" and "viele".
 *
 * **What the layer adds.** The mean alone can only add up what the pieces say. The gated layer
 * (SwiGLU: one half of it decides how much of the other half passes) lets two pieces together
 * mean something neither means alone. Before it, the sentence vector is brought to one length
 * (RMSNorm), so a long sentence does not shout down a short one. Both, and the learning rate that
 * warms up and then falls along a cosine, are the recipe of small transformer language models,
 * taken over where it pays at this size; measured on the held-out sentences of the trainer.
 *
 * **What it is not.** A few hundred thousand numbers learnt from the catalogue's own sentences, on
 * the device, in a fraction of a second - no language model, no download, nothing it could say. It
 * only orders the classes; whether a sentence is understood at all stays with the checks of
 * [AssistantIntentModel].
 *
 * Training is deterministic: one seed, one order of the sentences, so a test and a phone learn
 * the same numbers from the same catalogue. The order hangs on each sentence itself (see
 * [Companion.train]), so adding a sentence does not reshuffle all the others.
 */
internal class AssistantSubwordModel private constructor(
    private val vectors: FloatArray,
    private val gain: FloatArray,
    private val gate: FloatArray,
    private val value: FloatArray,
    private val weights: FloatArray,
    private val classes: Int,
    private val others: List<AssistantSubwordModel> = emptyList()
) {

    /**
     * The numbers it learnt: the piece vectors, the norm's gain, the layer and the class weights -
     * of every member of the ensemble.
     */
    val parameters: Int
        get() = vectors.size + gain.size + gate.size + value.size + weights.size + others.sumOf { it.parameters }

    /**
     * The share of every class for these words, summing to one; empty without any word. The mean
     * of the members' shares (see [Companion.train]).
     */
    fun probabilities(words: List<String>): DoubleArray {
        if (words.isEmpty() || classes == 0) return DoubleArray(0)
        val features = features(words)
        val pass = Pass(classes)
        val result = DoubleArray(classes)
        (listOf(this) + others).forEach { member ->
            member.forward(features, pass)
            for (k in 0 until classes) result[k] += pass.shares[k].toDouble()
        }
        val members = 1 + others.size
        for (k in 0 until classes) result[k] /= members
        return result
    }

    /**
     * Whether the networks of the ensemble put the same class first - all of them but one at most.
     *
     * The mean of the shares can stand above a threshold while the networks point at three
     * different classes - each half sure of its own. That is not knowledge, it is the average of
     * guesses, and a sentence from outside the app is exactly where it happens. Disagreement is
     * the ensemble's own measure of not knowing.
     */
    fun agreed(words: List<String>): Boolean {
        if (words.isEmpty() || classes == 0 || others.isEmpty()) return true
        // Half a vote of room: a sum of sixths is not exactly five sixths.
        return votes(words).max() > (others.size - 0.5f) / (1 + others.size)
    }

    /** For every class the share of the networks that put it first; empty without any word. */
    fun votes(words: List<String>): FloatArray {
        if (words.isEmpty() || classes == 0) return FloatArray(0)
        val features = features(words)
        val pass = Pass(classes)
        val result = FloatArray(classes)
        val members = listOf(this) + others
        members.forEach { member ->
            member.forward(features, pass)
            result[pass.shares.indices.maxBy { pass.shares[it] }] += 1f / members.size
        }
        return result
    }

    /** How many bytes [write] needs. */
    val bytes: Int
        get() = 2 * Int.SIZE_BYTES + parameters * Float.SIZE_BYTES

    /** Every number it learnt, as [Companion.read] takes them back - see [AssistantLearned]. */
    fun write(buffer: ByteBuffer) {
        val members = listOf(this) + others
        buffer.putInt(members.size).putInt(classes)
        members.forEach { member ->
            listOf(member.vectors, member.gain, member.gate, member.value, member.weights).forEach(buffer::putAll)
        }
    }

    /** Everything one sentence computes on its way through, kept for the way back. */
    private class Pass(classes: Int) {
        val mean = FloatArray(DIMENSIONS)
        val normal = FloatArray(DIMENSIONS)
        val input = FloatArray(DIMENSIONS)
        val gated = FloatArray(HIDDEN)
        val sigmoid = FloatArray(HIDDEN)
        val valued = FloatArray(HIDDEN)
        val output = FloatArray(HIDDEN)
        val shares = FloatArray(classes)
        var root = 0f
    }

    private fun forward(features: IntArray, pass: Pass) {
        pass.mean.fill(0f)
        features.forEach { f ->
            val row = f * DIMENSIONS
            for (d in 0 until DIMENSIONS) pass.mean[d] += vectors[row + d]
        }
        var squares = 0f
        for (d in 0 until DIMENSIONS) {
            pass.mean[d] /= features.size
            squares += pass.mean[d] * pass.mean[d]
        }
        pass.root = sqrt(squares / DIMENSIONS + EPSILON)
        for (d in 0 until DIMENSIONS) {
            pass.normal[d] = pass.mean[d] / pass.root
            pass.input[d] = pass.normal[d] * gain[d]
        }
        // Row by row, as the numbers lie in memory: the same sums in the same order as column by
        // column, and several at a time where the processor can.
        val gated = pass.gated
        val valued = pass.valued
        gated.fill(0f)
        valued.fill(0f)
        for (d in 0 until DIMENSIONS) {
            val x = pass.input[d]
            val row = d * HIDDEN
            for (j in 0 until HIDDEN) gated[j] += x * gate[row + j]
            for (j in 0 until HIDDEN) valued[j] += x * value[row + j]
        }
        for (j in 0 until HIDDEN) {
            val s = 1f / (1f + exp(-gated[j]))
            pass.sigmoid[j] = s
            pass.output[j] = gated[j] * s * valued[j]
        }
        val shares = pass.shares
        shares.fill(0f)
        for (j in 0 until HIDDEN) {
            val x = pass.output[j]
            val row = j * classes
            for (k in 0 until classes) shares[k] += x * weights[row + k]
        }
        var maximum = Float.NEGATIVE_INFINITY
        for (k in 0 until classes) if (shares[k] > maximum) maximum = shares[k]
        var total = 0f
        for (k in 0 until classes) {
            pass.shares[k] = exp(pass.shares[k] - maximum)
            total += pass.shares[k]
        }
        for (k in 0 until classes) pass.shares[k] /= total
    }

    /** One step of learning on one sentence: the way back through [forward], then the update. */
    private fun learn(features: IntArray, label: Int, rate: Float, pass: Pass, work: Work) {
        forward(features, pass)
        // What it already knows teaches it nothing: the way back is most of the work of a step.
        if (pass.shares[label] > KNOWN) return
        val delta = pass.shares
        delta[label] -= 1f

        // Back through the class weights and the gated layer, every gradient before any update.
        for (j in 0 until HIDDEN) {
            var sum = 0f
            for (k in 0 until classes) sum += weights[j * classes + k] * delta[k]
            val a = pass.gated[j]
            val s = pass.sigmoid[j]
            work.valueGrad[j] = sum * a * s
            work.gateGrad[j] = sum * pass.valued[j] * (s * (1f + a * (1f - s)))
        }
        for (d in 0 until DIMENSIONS) {
            var sum = 0f
            for (j in 0 until HIDDEN) {
                sum += gate[d * HIDDEN + j] * work.gateGrad[j] + value[d * HIDDEN + j] * work.valueGrad[j]
            }
            work.inputGrad[d] = sum
        }
        var dot = 0f
        for (d in 0 until DIMENSIONS) {
            work.normalGrad[d] = work.inputGrad[d] * gain[d]
            dot += work.normalGrad[d] * pass.normal[d]
        }
        dot /= DIMENSIONS
        for (d in 0 until DIMENSIONS) {
            work.meanGrad[d] = (work.normalGrad[d] - pass.normal[d] * dot) / pass.root
        }

        // The layer learns slower than the pieces: it is shared by every sentence.
        val dense = rate * DENSE_RATE
        for (j in 0 until HIDDEN) {
            val u = dense * pass.output[j]
            for (k in 0 until classes) weights[j * classes + k] -= u * delta[k]
        }
        for (d in 0 until DIMENSIONS) {
            val x = dense * pass.input[d]
            for (j in 0 until HIDDEN) {
                gate[d * HIDDEN + j] -= x * work.gateGrad[j]
                value[d * HIDDEN + j] -= x * work.valueGrad[j]
            }
            gain[d] -= dense * work.inputGrad[d] * pass.normal[d]
        }
        val share = rate / features.size
        features.forEach { f ->
            val row = f * DIMENSIONS
            for (d in 0 until DIMENSIONS) vectors[row + d] -= share * work.meanGrad[d]
        }
    }

    /** The gradients of one step, allocated once for the whole training. */
    private class Work {
        val gateGrad = FloatArray(HIDDEN)
        val valueGrad = FloatArray(HIDDEN)
        val inputGrad = FloatArray(DIMENSIONS)
        val normalGrad = FloatArray(DIMENSIONS)
        val meanGrad = FloatArray(DIMENSIONS)
    }

    companion object {
        /** How many vectors the pieces share: two pieces in one slot is the price of a fixed size. */
        private const val BUCKETS = 16_384

        /** How long each piece vector is. */
        private const val DIMENSIONS = 16

        /** How wide the gated layer is. */
        private const val HIDDEN = 64

        private const val EPOCHS = 15
        private const val LEARNING_RATE = 0.5f

        /** The share of [LEARNING_RATE] the shared layer learns with. */
        private const val DENSE_RATE = 0.02f

        /** The part of the training the rate warms up in, and where it ends, as a share of it. */
        private const val WARMUP = 0.05f
        private const val FINAL_RATE = 0.1f

        private const val EPSILON = 1e-6f
        private const val MIN_GRAM = 3
        private const val MAX_GRAM = 5
        private const val SEED = 7L
        private const val EPOCH_SALT = -0x61c8864680b583ebL
        private const val CLASS_SALT = 1_000_003L

        /** What [write] wrote - `null` where the numbers are not as many as a model of this shape has. */
        fun read(buffer: ByteBuffer): AssistantSubwordModel? {
            if (buffer.remaining() < 2 * Int.SIZE_BYTES) return null
            val count = buffer.int
            val classes = buffer.int
            val one = BUCKETS * DIMENSIONS + DIMENSIONS + 2 * DIMENSIONS * HIDDEN + HIDDEN * classes
            if (count != MEMBERS || classes < 0 || buffer.remaining() < count * one * Float.SIZE_BYTES) return null
            return together(
                List(count) {
                    AssistantSubwordModel(
                        vectors = buffer.take(BUCKETS * DIMENSIONS),
                        gain = buffer.take(DIMENSIONS),
                        gate = buffer.take(DIMENSIONS * HIDDEN),
                        value = buffer.take(DIMENSIONS * HIDDEN),
                        weights = buffer.take(HIDDEN * classes),
                        classes = classes
                    )
                }
            )
        }

        private fun together(members: List<AssistantSubwordModel>): AssistantSubwordModel = members.first().let {
            AssistantSubwordModel(it.vectors, it.gain, it.gate, it.value, it.weights, it.classes, members.drop(1))
        }

        /** How many networks the ensemble averages. */
        private const val MEMBERS = 6
        private const val MEMBER_SALT = 7_919L

        /**
         * The share of its words a sentence loses each time it is learnt.
         *
         * A class whose sentences all carry one telling word is recognised by that word and by
         * nothing else - and lost as soon as somebody says it another way. With a word missing
         * here and there the networks have to learn from the others too. The way large networks
         * are kept from learning by heart (dropout), applied to words.
         */
        private const val WORD_DROPOUT = 0.15f

        /**
         * How sure of a sentence a network is when it passes it over. A quarter of the training
         * time, and the held-out readings are the same.
         */
        private const val KNOWN = 0.99f

        /** From how many words on a sentence can spare one. */
        private const val MIN_DROPOUT_WORDS = 3

        /**
         * Learns from the sentences of every class.
         *
         * **An ensemble.** [MEMBERS] networks learn the same sentences from other seeds and in
         * other orders; a sentence is read by the mean of their shares. One network's reading
         * of a sentence near the border between two classes hung on the accidents of its
         * starting numbers, so a change anywhere could tip it; those accidents differ between
         * the members and largely cancel out in the mean.
         *
         * @param documents For each class, in order, its sentences as words.
         */
        fun train(documents: List<List<List<String>>>): AssistantSubwordModel =
            together(AssistantParallel.map(MEMBERS) { trainOne(documents, SEED + it * MEMBER_SALT) })

        private fun trainOne(documents: List<List<List<String>>>, seed: Long): AssistantSubwordModel {
            val classes = documents.size
            val random = Random(seed)
            val scale = 1f / sqrt(DIMENSIONS.toFloat())
            val model = AssistantSubwordModel(
                vectors = FloatArray(BUCKETS * DIMENSIONS) { (random.nextFloat() - 0.5f) / DIMENSIONS },
                gain = FloatArray(DIMENSIONS) { 1f },
                gate = FloatArray(DIMENSIONS * HIDDEN) { random.nextGaussian().toFloat() * scale },
                value = FloatArray(DIMENSIONS * HIDDEN) { random.nextGaussian().toFloat() * scale },
                weights = FloatArray(HIDDEN * classes),
                classes = classes
            )
            val samples = documents.flatMapIndexed { k, sentences ->
                sentences.filter { it.isNotEmpty() }.map { Sample(it, features(it), k, key(it, k, seed)) }
            }
            if (samples.isEmpty() || classes == 0) return model

            val total = EPOCHS * samples.size
            val warmup = (total * WARMUP).toInt()
            val pass = Pass(classes)
            val work = Work()
            var step = 0
            repeat(EPOCHS) { epoch ->
                samples.sortedBy { mix(it.key + epoch * EPOCH_SALT) }.forEach { sample ->
                    model.learn(heard(sample, epoch), sample.label, rate(step, total, warmup), pass, work)
                    step++
                }
            }
            return model
        }

        /** One sentence to learn: its words, their slots, its class and where it stands in every epoch. */
        private class Sample(val words: List<String>, val features: IntArray, val label: Int, val key: Long)

        /**
         * The slots of a sentence as it is learnt in this [epoch] - some of its words left out (see
         * [WORD_DROPOUT]). Which ones hangs on the sentence and the epoch alone, so the training
         * stays the same from one run to the next.
         */
        private fun heard(sample: Sample, epoch: Int): IntArray {
            if (sample.words.size < MIN_DROPOUT_WORDS) return sample.features
            val random = Random(mix(sample.key + epoch))
            val kept = sample.words.filter { random.nextFloat() >= WORD_DROPOUT }
            return if (kept.isEmpty() || kept.size == sample.words.size) sample.features else features(kept)
        }

        /**
         * **Where a sentence stands depends on the sentence alone.** Every epoch orders the
         * sentences by a hash of their own words and class, salted with the epoch. One shuffle
         * of the whole list gave every sentence a new place as soon as one sentence was added,
         * so the model took another path and readings far from the change flipped; now a new
         * sentence is only slotted in between the others.
         */
        private fun key(sentence: List<String>, label: Int, seed: Long): Long {
            val crc = CRC32()
            crc.update(sentence.joinToString(" ").toByteArray(Charsets.UTF_8))
            return mix(crc.value * CLASS_SALT + label + seed)
        }

        /** A 64-bit finaliser (SplitMix64), so neighbouring keys land far apart. */
        private fun mix(value: Long): Long {
            var z = value + -0x61c8864680b583ebL
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            return z xor (z ushr 31)
        }

        /** Up in a straight line over the warm-up, then down along half a cosine to [FINAL_RATE]. */
        private fun rate(step: Int, total: Int, warmup: Int): Float {
            if (step < warmup) return LEARNING_RATE * (step + 1) / (warmup + 1)
            val progress = (step - warmup).toFloat() / maxOf(1, total - warmup)
            val floor = LEARNING_RATE * FINAL_RATE
            return floor + 0.5f * (1f + cos(PI.toFloat() * progress)) * (LEARNING_RATE - floor)
        }

        /** The slots of a sentence: each word, its letter groups and each pair of neighbours. */
        private fun features(sentence: List<String>): IntArray {
            // A word said twice is no second piece of evidence.
            val words = sentence.distinct()
            val result = ArrayList<Int>()
            words.forEach { word ->
                result += slot("w:$word")
                val padded = "<$word>"
                for (n in MIN_GRAM..MAX_GRAM) {
                    for (i in 0..padded.length - n) result += slot(padded.substring(i, i + n))
                }
            }
            words.zipWithNext().forEach { (left, right) -> result += slot("b:$left $right") }
            return result.toIntArray()
        }

        private fun slot(piece: String): Int {
            val crc = CRC32()
            crc.update(piece.toByteArray(Charsets.UTF_8))
            return (crc.value % BUCKETS).toInt()
        }
    }
}