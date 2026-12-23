package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantIntentModel.Companion.MIN_FAMILIARITY
import com.nmd.assistantkit.core.AssistantIntentModel.Companion.MIN_SIMILARITY

/**
 * The local intent model: which capability a sentence most likely means, or none.
 *
 * Two parts. The classes are ordered by [AssistantSubwordModel], a small classifier over the pieces
 * of words learnt on the device. Whether there is a reading at all is decided here, by what the
 * classes were taught: every content word must be known to some class (by itself, its concept or
 * its shape), and the winner must hold enough of the sentence's words.
 *
 * Training uses catalogue phrases, never conversation history. Each distinct phrase contributes
 * one unit of evidence and each class has an equal prior. Generated synonym combinations are
 * excluded by the index builder so their quantity cannot masquerade as observations from users.
 * This learns associations, not general language or facts; it cannot generate an answer.
 */
internal class AssistantIntentModel private constructor(
    private val classes: List<IntentClass>,
    private val ignored: Set<String>,
    private val vocabulary: Set<String>,
    private val ranking: AssistantSubwordModel,
    private val meanings: List<FloatArray>,
    private val isTaught: Boolean
) {

    /**
     * How many numbers the model learnt: the weights of its ranking network.
     */
    val parameters: Int
        get() = ranking.parameters

    /**
     * What each class has to say about one word: the word of its own that means the same, and
     * those that look like it, the closest first.
     *
     * Hangs on the word alone, and finding it means holding the word against every word that was
     * ever taught - so it is worked out once for a word, not for every sentence it stands in.
     */
    private class Kin(val isKnown: Boolean, val synonyms: List<String?>, val near: List<List<String>>)

    private val kin = AssistantMemo<String, Kin>(MOST_WORDS) { token ->
        val parts = grams(token)
        Kin(
            isKnown = classes.any { it.knows(token, parts) },
            synonyms = classes.map { it.synonymOf(token) },
            near = classes.map { intent ->
                intent.grams.map { (known, grams) -> known to similarity(parts, grams) }
                    .filter { it.second >= MIN_SIMILARITY }
                    .sortedByDescending { it.second }
                    .map { it.first }
            }
        )
    }

    /** Relative model support, not a calibrated probability of understanding or permission. */
    data class Prediction(val skill: AssistantSkill, val support: Double)

    private data class IntentClass(
        val skill: AssistantSkill,
        val words: Set<String>,
        val grams: Map<String, Set<String>>
    ) {

        /** The concepts of the words this class was taught - see [AssistantConcepts]. */
        val concepts: Set<Int> = words.flatMap(AssistantConcepts::conceptsOf).toSet()

        /** A word of this class that means the same as the token, if there is one. */
        fun synonymOf(token: String): String? = AssistantConcepts.conceptsOf(token)
            .takeIf { found -> found.any { it in concepts } }
            ?.let { words.firstOrNull { word -> AssistantConcepts.related(word, token) } }

        /** Whether the word is one this class was taught at all - see [MIN_FAMILIARITY]. */
        fun knows(token: String, parts: Set<String>): Boolean = token in words ||
                AssistantConcepts.conceptsOf(token).any { it in concepts } ||
                grams.values.any { similarity(parts, it) >= MIN_FAMILIARITY }
    }

    /**
     * Abstains without two content words supported by the same class and sufficient coverage.
     * Scores all classes before availability filtering: hiding a winner must not inflate a rival.
     * Inputs are bounded, and repeating a word never adds evidence.
     *
     * **A content word no class has ever seen is the subject of the sentence.** "Wie viel kostet
     * ein Kaffee" carries two words the catalogue does know - a quantity and a verb - and one it
     * does not, and that one is what the sentence is about. Weighing the two against the one is
     * how a classifier ends up offering a leave forecast for a cup of coffee, so a word that
     * reaches nothing anywhere ends the reading instead of being outvoted by its neighbours.
     */
    /**
     * Why [predict] declines a sentence - for the trainer's report, never for a decision.
     *
     * `short` - fewer than two content words; `unknown: <word>` - a word no class knows;
     * `weak` - no class with enough support and coverage; `null` - it does not decline.
     */
    internal fun abstention(query: String, parameterWords: Set<String> = emptySet()): String? {
        val tokens = tokens(query, ignored + parameterWords)
        if (tokens.isEmpty()) return "short"
        tokens.firstOrNull { !kin[it].isKnown }
            ?.let { return "unknown: $it" }
        return if (predict(query, parameterWords).isEmpty()) "weak" else null
    }

    /**
     * The skills by what [query] **means** - its similarity to each class's meaning, the mean
     * vector of the class's sentences ([AssistantVectors]) - best first. Nothing when the sentence
     * has no known piece at all.
     */
    fun byMeaning(query: String): List<Pair<AssistantSkill, Float>> {
        val vector = AssistantVectors.of(query)
        if (vector.all { it == 0f }) return emptyList()
        return classes.indices.map { classes[it].skill to AssistantVectors.similarity(vector, meanings[it]) }
            .sortedByDescending { it.second }
    }

    /**
     * Whether the ranking network, gates aside, finds its two best skills for [query] about
     * equally likely - closer than [gap].
     */
    fun tied(query: String, parameterWords: Set<String>, gap: Double): Boolean {
        val shares = shares(query, parameterWords).sortedDescending()
        return shares.size >= 2 && shares[0] - shares[1] < gap
    }

    /** The shares of the skills alone, summing to one: what the outside class holds is shared out. */
    private fun shares(query: String, parameterWords: Set<String>): DoubleArray {
        val all = ranking.probabilities(read(query, parameterWords))
        if (all.size <= classes.size) return all
        val inside = all.copyOf(classes.size)
        val total = inside.sum().coerceAtLeast(MIN_INSIDE)
        return DoubleArray(inside.size) { inside[it] / total }
    }

    /**
     * What the networks say about [query], every gate aside - for [AssistantDecision], which weighs
     * it against everything else that is known about the sentence.
     */
    fun opinion(query: String, parameterWords: Set<String>): Opinion {
        val words = read(query, parameterWords)
        val shares = ranking.probabilities(words)
        val votes = ranking.votes(words)
        if (shares.isEmpty()) return Opinion(emptyMap(), emptyMap(), 0.0, 0f)
        return Opinion(
            shares = classes.indices.associate { classes[it].skill.id to shares[it] },
            votes = classes.indices.associate { classes[it].skill.id to votes[it] },
            outside = shares.getOrElse(classes.size) { 0.0 },
            outsideVotes = votes.getOrElse(classes.size) { 0f }
        )
    }

    /**
     * @property shares how likely each skill is, by its id. With [outside] they sum to one.
     * @property votes the share of the networks that put the skill first.
     * @property outside how likely the sentence is from outside the app.
     * @property outsideVotes the share of the networks that say so.
     */
    data class Opinion(
        val shares: Map<String, Double>,
        val votes: Map<String, Float>,
        val outside: Double,
        val outsideVotes: Float
    )

    /**
     * The words the ranking network reads for [query].
     *
     * A network taught whole sentences has learnt what a day or a "nicht" does in one - "Was habe
     * ich morgen" asks for the appointments, "Was habe ich noch" for the tasks - and reads them
     * all. One that knows keywords alone has never seen such a word and would only stumble over it.
     */
    private fun read(query: String, parameterWords: Set<String>): List<String> {
        val words = AssistantEngine.tokenize(query)
        return (if (isTaught) words else words.filterNot { it in parameterWords }).map(::plain)
    }

    /**
     * Whether the networks behind the ranking agree on what comes first for [query] - see
     * [AssistantSubwordModel.agreed]. Asked before the model alone puts a question to the person.
     */
    fun agreed(query: String, parameterWords: Set<String> = emptySet()): Boolean =
        ranking.agreed(read(query, parameterWords))

    /**
     * The readings of [query], best first; empty when the model is not sure of any.
     *
     * @param within the subject is already settled and the model only chooses inside it: a word no
     * class knows is then let go instead of silencing the model, and the share of words covered
     * no longer decides.
     */
    fun predict(query: String, parameterWords: Set<String> = emptySet(), within: Boolean = false): List<Prediction> {
        if (query.length > MAX_QUERY_LENGTH || classes.isEmpty()) return emptyList()
        val tokens = tokens(query, ignored + parameterWords)
        if (tokens.isEmpty()) return emptyList()
        // One content word is a reading too, but only one the model is clearly sure of and that
        // belongs to a single class: a single word has no neighbours to correct it, and a word
        // several classes share says nothing about which one is meant.
        // Unless a date stands beside it: "Neuer Termin für Dienstag" and "Welcher Termin heute"
        // share their one word, and the day already says that the sentence is meant for the app.
        val hasDate = AssistantEngine.tokenize(query).any { it in parameterWords && it !in ignored }
        if (tokens.size == 1 && !hasDate && classes.count { tokens.first() in it.words } != 1) return emptyList()
        val needed = if (tokens.size == 1) 1 else MIN_EVIDENCE
        val least = if (tokens.size == 1) MIN_SINGLE_WORD_SUPPORT else MIN_SUPPORT
        val features = features(tokens).filterKeys { it in vocabulary }
        if (features.isEmpty()) return emptyList()

        if (!within && tokens.any { !kin[it].isKnown }) return emptyList()

        // The order of the classes comes from the pieces of the whole sentence, its small words
        // and pairs included - see [AssistantSubwordModel]; the checks above and below decide
        // whether there is a reading at all.
        val shares = shares(query, parameterWords)
        if (shares.size != classes.size) return emptyList()

        return classes.mapIndexedNotNull { k, intent ->
            val support = shares[k]
            val evidence = tokens.filter { it in intent.words }.toMutableSet()
            tokens.filterNot { it in intent.words }.forEach { token ->
                val related = kin[token]
                val word = related.synonyms[k]?.takeIf { it !in evidence }
                    ?: related.near[k].firstOrNull { it !in evidence }
                if (word != null) evidence.add(word)
            }
            val covered = evidence.size
            if (support < least || covered < needed ||
                (!within && covered.toDouble() / tokens.size < MIN_COVERAGE)
            ) {
                null
            } else {
                Prediction(intent.skill, support)
            }
        }.sortedWith(compareByDescending<Prediction> { it.support }.thenBy { it.skill.id })
    }

    companion object {
        private const val MAX_QUERY_LENGTH = 2_048
        private const val MAX_WORD_LENGTH = 48

        /** How many words of what people typed are kept with their [Kin]. */
        private const val MOST_WORDS = 1_024
        private const val MIN_EVIDENCE = 2
        private const val MIN_COVERAGE = 0.65

        /** How close a word has to stand to a learned one before it counts as that word. */
        private const val MIN_SIMILARITY = 0.5

        /**
         * And how close it has to stand to be a word of this world at all.
         *
         * The lower of the two bars, because it answers a different question. Above
         * [MIN_SIMILARITY] a word **is** the learned one - that is what makes it evidence. Here it
         * only has to be recognizable as a misspelling of something: "erholugn" for "erholung"
         * shares four tenths of its shape, while "Kaffee" reaches nine hundredths against the
         * nearest word in the whole catalogue. Between the two lies the difference between a typing
         * slip and a subject nobody has taught the assistant, and the second one ends the reading
         * rather than being outvoted by the known words standing beside it.
         */
        private const val MIN_FAMILIARITY = 0.4
        private const val MIN_SUPPORT = 0.15

        /** Keeps [shares] from dividing by nothing when the outside class holds it all. */
        private const val MIN_INSIDE = 1e-6

        /** The support a sentence of a single content word needs - see [predict]. */
        private const val MIN_SINGLE_WORD_SUPPORT = 0.65

        /**
         * @param outside sentences from outside the app. They become a class of their own in the
         * ranking network - "none of these" is then something it learnt and not only what is left
         * when nothing fits. Empty for a catalogue that was taught keywords and no sentences.
         */
        fun train(
            entries: List<AssistantSkillEntry>,
            stopWords: Set<String>,
            commandWords: Set<String>,
            outside: List<String> = emptyList()
        ): AssistantIntentModel {
            val ignored = (stopWords + commandWords).flatMap(AssistantEngine::tokenize).toSet()
            val documents = entries.associate { entry ->
                entry.skill.id to (entry.trainingPhrases + entry.title + entry.description)
                    .map { tokens(it, ignored) }.filter { it.isNotEmpty() }.distinct()
            }
            // Words present in every class cannot establish a subject on their own.
            val shared = if (entries.size > 1) {
                documents.values.map { it.flatten().toSet() }
                    .reduceOrNull { left, right -> left.intersect(right) }.orEmpty()
            } else {
                emptySet()
            }
            val excluded = ignored + shared
            val counts = entries.associate { entry ->
                val accumulated = mutableMapOf<String, Double>()
                val phrases = documents.getValue(entry.skill.id)
                    .map { it.filterNot { token -> token in shared } }
                    .filter { it.isNotEmpty() }.distinct()
                phrases.forEach { phrase ->
                    val vector = features(phrase)
                    val mass = vector.values.sum() * phrases.size
                    vector.forEach { (feature, value) ->
                        accumulated[feature] = (accumulated[feature] ?: 0.0) + value / mass
                    }
                }
                entry.skill.id to accumulated
            }
            val vocabulary = counts.values.flatMap { it.keys }.toSet()
            val taught = entries.filter { counts.getValue(it.skill.id).isNotEmpty() }
            val classes = taught.map { entry ->
                val words = documents.getValue(entry.skill.id).flatten().toSet() - shared
                IntentClass(skill = entry.skill, words = words, grams = words.associateWith(::grams))
            }
            val sentences = taught.map { it.trainingPhrases + it.title + it.description }
            val strangers = listOfNotNull(
                outside.takeIf { taught.isNotEmpty() && it.any { text -> AssistantEngine.tokenize(text).isNotEmpty() } }
            )
            val learned = AssistantLearned.of(sentences + strangers) {
                AssistantLearned(
                    // The whole sentences, small words included: "wie viele" is evidence a single
                    // word is not.
                    networks = AssistantSubwordModel.train(
                        (sentences + strangers).map { ofOne ->
                            ofOne.map { AssistantEngine.tokenize(it).map(::plain) }.filter { it.isNotEmpty() }.distinct()
                        }
                    ),
                    meanings = sentences.map(::meaningOf)
                )
            }
            return AssistantIntentModel(
                classes, excluded, vocabulary, learned.networks, learned.meanings, isTaught = outside.isNotEmpty()
            )
        }

        /**
         * A word as the networks read it: every name as the same name, every number as its shape -
         * "23" and "47" as two digits. Which one it is has no say in what is wanted, and left as it is
         * each would be a word nobody ever taught.
         */
        private fun plain(word: String): String = when {
            AssistantNames.isName(word) -> AssistantNames.ANYBODY
            word.any(Char::isDigit) -> word.map { if (it.isDigit()) '0' else it }.joinToString("")
            else -> word
        }

        /** What a class means: the mean vector of its sentences (see [AssistantVectors]). */
        private fun meaningOf(sentences: List<String>): FloatArray {
            val sum = FloatArray(AssistantVectors.width)
            sentences.distinct().forEach { text ->
                val vector = AssistantVectors.of(text)
                for (d in sum.indices) sum[d] += vector[d]
            }
            val length = kotlin.math.sqrt(sum.fold(0f) { a, v -> a + v * v })
            if (length > 0f) for (d in sum.indices) sum[d] /= length
            return sum
        }

        private fun tokens(text: String, ignored: Set<String>): List<String> =
            AssistantEngine.tokenize(text).map(::plain).filter {
                it.length in 3..MAX_WORD_LENGTH && it.all(Char::isLetter) && it !in ignored
            }.distinct()

        /**
         * One word feature, one per concept of the word, and one unit distributed over its
         * subword features.
         *
         * The concept is what an embedding gives a large model: "Verabredung" and "Termin" land on
         * the same feature, so a class taught one of them recognises the other ([AssistantConcepts]).
         */
        private fun features(tokens: List<String>): Map<String, Double> {
            val result = mutableMapOf<String, Double>()
            tokens.forEach { token ->
                result["w:$token"] = 1.0
                AssistantConcepts.conceptsOf(token).forEach { result["c:$it"] = 1.0 }
                val grams = grams(token)
                grams.forEach { gram ->
                    val key = "g:$gram"
                    result[key] = (result[key] ?: 0.0) + 1.0 / grams.size
                }
            }
            return result
        }

        private fun grams(word: String): Set<String> = "^$word$".windowed(3).toSet()

        /** How much two words share, as the Jaccard index over their character trigrams. */
        private fun similarity(left: Set<String>, right: Set<String>): Double {
            val shared = left.count { it in right }
            return shared.toDouble() / (left.size + right.size - shared)
        }
    }
}