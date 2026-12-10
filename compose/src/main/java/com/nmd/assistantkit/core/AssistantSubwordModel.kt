package com.nmd.assistantkit.core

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
 * the same numbers from the same catalogue.
 */
internal class AssistantSubwordModel private constructor(
    private val vectors: FloatArray,
    private val gain: FloatArray,
    private val gate: FloatArray,
    private val value: FloatArray,
    private val weights: FloatArray,
    private val classes: Int
) {

    /** The numbers it learnt: the piece vectors, the norm's gain, the layer and the class weights. */
    val parameters: Int
        get() = vectors.size + gain.size + gate.size + value.size + weights.size

    /** The share of every class for these words, summing to one; empty without any word. */
    fun probabilities(words: List<String>): DoubleArray {
        if (words.isEmpty() || classes == 0) return DoubleArray(0)
        val pass = Pass(classes)
        forward(features(words), pass)
        return DoubleArray(classes) { pass.shares[it].toDouble() }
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
        for (j in 0 until HIDDEN) {
            var a = 0f
            var b = 0f
            for (d in 0 until DIMENSIONS) {
                a += pass.input[d] * gate[d * HIDDEN + j]
                b += pass.input[d] * value[d * HIDDEN + j]
            }
            val s = 1f / (1f + exp(-a))
            pass.gated[j] = a
            pass.sigmoid[j] = s
            pass.valued[j] = b
            pass.output[j] = a * s * b
        }
        var maximum = Float.NEGATIVE_INFINITY
        for (k in 0 until classes) {
            var z = 0f
            for (j in 0 until HIDDEN) z += pass.output[j] * weights[j * classes + k]
            pass.shares[k] = z
            if (z > maximum) maximum = z
        }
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

        /**
         * Learns from the sentences of every class.
         *
         * @param documents For each class, in order, its sentences as words.
         */
        fun train(documents: List<List<List<String>>>): AssistantSubwordModel {
            val classes = documents.size
            val random = Random(SEED)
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
                sentences.filter { it.isNotEmpty() }.map { features(it) to k }
            }.toMutableList()
            if (samples.isEmpty() || classes == 0) return model

            val total = EPOCHS * samples.size
            val warmup = (total * WARMUP).toInt()
            val pass = Pass(classes)
            val work = Work()
            var step = 0
            repeat(EPOCHS) {
                samples.shuffle(random)
                samples.forEach { (features, label) ->
                    model.learn(features, label, rate(step, total, warmup), pass, work)
                    step++
                }
            }
            return model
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
            words.zipWithNext { left, right -> result += slot("b:$left $right") }
            return result.toIntArray()
        }

        private fun slot(piece: String): Int {
            val crc = CRC32()
            crc.update(piece.toByteArray(Charsets.UTF_8))
            return (crc.value % BUCKETS).toInt()
        }
    }
}