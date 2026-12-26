package com.nmd.assistantkit.core

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * What the skills of an app are for, as [AssistantKnowledge] reads it out of the app's own words.
 *
 * Nobody has to say so, and nothing has to be taught. Each skill is looked at in two ways:
 *
 * - **What is it?** Its title, its keywords and the sentences it was taught are read like anything a person says, and
 *   what the network takes these for is what the skill is: "Pflanze gegossen" is a plant that had water, whatever
 *   the app calls it. That tells common wishes apart, and it is how "und der Opa" is understood after a birthday.
 * - **What is it like?** Most of what apps do has no name the network was taught. So the description of a skill has a
 *   place among all one can say, and a sentence is for the skill it stands nearest to - or for none of them, where it
 *   stands far from all.
 *
 * @param ids the ids of the skills.
 * @param kinds what the network takes each of them for, in the same order ([profile]).
 * @param places where each of them stands ([placeOf]).
 */
internal class AssistantAcquaintance(
    private val ids: List<String>,
    kinds: List<FloatArray>,
    private val places: List<FloatArray> = emptyList()
) {

    /**
     * What a sentence is for: how likely each skill, by its id, and how likely nothing of this app.
     *
     * @property shares going by what the skills are, and [none] what is left for nothing of that.
     * @property nearest going by where they stand, and [far] for standing far from all of them.
     * @property itself what of [far] is the assistant itself, for each [AssistantItself.Topic].
     */
    class Known(
        val shares: Map<String, Float>,
        val none: Float,
        val nearest: Map<String, Float> = emptyMap(),
        val far: Float = 0f,
        val itself: List<Float> = emptyList()
    )

    /** For each kind of wish, how much of it is which skill's. What is left is nobody's. */
    private val whose: List<FloatArray> = run {
        val labels = kinds.firstOrNull()?.size ?: 0
        // Squared, so that what a skill is mostly for counts, and what it is taken for now and then hardly does.
        val own = List(labels) { label ->
            val all = kinds.fold(0f) { sum, kind -> sum + kind[label] * kind[label] }
            val top = kinds.maxOf { it[label] }
            val held = if (label == AssistantKnowledge.none) all / (all + 1f) else minOf(1f, top / CLEARLY)
            FloatArray(kinds.size) { if (all == 0f) 0f else held * kinds[it][label] * kinds[it][label] / all }
        }
        val names = AssistantKnowledge.names
        val isThere = BooleanArray(labels) { label -> kinds.any { it[label] >= LEAST } }
        List(labels) { label ->
            // "Verschieb den Termin": the app keeps appointments and cannot move one. Then what comes nearest is meant.
            val instead = if (isThere[label] || label == AssistantKnowledge.none) null else INSTEAD.firstNotNullOfOrNull { act ->
                names.indexOf(names[label].substringBefore(ACT) + ACT + act).takeIf { it >= 0 && isThere[it] }
            }
            instead?.let { at -> FloatArray(kinds.size) { own[at][it] * NEARLY } } ?: own[label]
        }
    }

    /** What each skill is mostly for, by its id. */
    private val purposes: Map<String, Int> = ids.indices.mapNotNull { at ->
        kinds[at].indices.filter { it != AssistantKnowledge.none }.maxByOrNull { kinds[at][it] }
            ?.takeIf { kinds[at][it] >= LEAST }?.let { ids[at] to it }
    }.toMap()

    /**
     * Whether [query], said right after something was done with [topic], wants that otherwise: "ach nee, doch erst um neun".
     * That it does is a matter of how people talk, and which of its values takes the place of which one of grammar.
     */
    fun isChange(query: String, topic: AssistantSkill): Boolean {
        val made = purposes[topic.id] ?: return false
        val change = AssistantKnowledge.names.indexOf(AssistantKnowledge.names[made].substringBefore(ACT) + ACT + CHANGE)
        return change >= 0 && AssistantKnowledge.of(query, made).let { it[change] >= EVEN }
    }

    /** @param topic what the last sentence was about, where there was one. */
    fun of(query: String, topic: AssistantSkill? = null): Known {
        val known = of(AssistantKnowledge.of(query, topic?.let { purposes[it.id] } ?: AssistantKnowledge.NOTHING))
        if (places.isEmpty()) return known
        val here = AssistantKnowledge.placeOf(query)
        val all = places + AssistantKnowledge.itself
        val scores = FloatArray(all.size + 1) { at ->
            if (at == all.size) AssistantKnowledge.nothing else AssistantKnowledge.steep * AssistantVectors.similarity(here, all[at])
        }
        val top = scores.max()
        for (at in scores.indices) scores[at] = exp(scores[at] - top)
        val sum = scores.sum()
        for (at in scores.indices) scores[at] /= sum
        return Known(
            known.shares, known.none, ids.indices.associate { ids[it] to scores[it] },
            far = 1f - places.indices.fold(0f) { near, at -> near + scores[at] }, itself = scores.slice(places.size until all.size)
        )
    }

    /** What [query] asks about the assistant, where that is likelier than all this app has and than nothing at all. */
    fun itself(query: String): AssistantItself.Topic? {
        val shares = of(query).itself
        if (shares.sum() < EVEN) return null
        return AssistantItself.Topic.entries[shares.indices.maxBy { shares[it] }]
    }

    /** The same for a sentence that is known to be likely each of the kinds of wishes. */
    fun of(meant: FloatArray): Known {
        if (whose.isEmpty()) return Known(emptyMap(), 0f)
        val shares = FloatArray(ids.size)
        for (label in meant.indices) for (k in shares.indices) shares[k] += meant[label] * whose[label][k]
        return Known(ids.indices.associate { ids[it] to shares[it] }, (1f - shares.sum()).coerceAtLeast(0f))
    }

    /** What each skill of an app is for, and where it stands. */
    class Met(val kinds: List<FloatArray>, val places: List<FloatArray>)

    companion object {

        /** Gets to know [entries]: a few milliseconds for every sentence of the app, shared out among the cores. */
        fun meet(entries: List<AssistantSkillEntry>): Met {
            val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, MOST_CORES)
            val shares = AssistantParallel.map(cores) { core ->
                (core until entries.size step cores).map { at ->
                    profile(listOf(entries[at].title) + entries[at].trainingPhrases) to placeOf(entries[at])
                }
            }
            val met = entries.indices.map { shares[it % cores][it / cores] }
            return Met(met.map { it.first }, met.map { it.second })
        }

        /** What the network takes a skill for that says of itself what [texts] say. */
        fun profile(texts: List<String>): FloatArray {
            val sum = FloatArray(AssistantKnowledge.labels)
            val said = evenly(texts.distinct())
            said.forEach { text -> AssistantKnowledge.of(text).forEachIndexed { label, share -> sum[label] += share / said.size } }
            return sum
        }

        /**
         * Where a skill stands: at what the app says about it, drawn towards the sentences it was taught for it.
         *
         * The description says what the skill does in the words of a developer, the sentences how people ask for it.
         */
        fun placeOf(entry: AssistantSkillEntry): FloatArray {
            val words = entry.keywords.toSet()
            val card = listOfNotNull(entry.title, entry.description, entry.example, entry.ownWords.ifEmpty { entry.trainingPhrases.filter { it in words } }.joinToString(", "))
                .map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ") { if (it.last() in ENDS) it else "$it." }
            val place = AssistantKnowledge.placeOfCard(card).copyOf()
            val lessons = evenly(entry.trainingPhrases.filter { it !in words && it != entry.example }.distinct())
            lessons.forEach { lesson ->
                AssistantKnowledge.placeOf(lesson).forEachIndexed { at, value -> place[at] += LESSONS * value / lessons.size }
            }
            val length = sqrt(place.fold(0f) { sum, value -> sum + value * value })
            if (length > 0f) for (at in place.indices) place[at] /= length
            return place
        }

        /** Not all of [texts], where they are many, but some from everywhere: what stands side by side is often one with another word in it. */
        private fun evenly(texts: List<String>): List<String> =
            if (texts.size <= MOST_TEXTS) texts else List(MOST_TEXTS) { texts[it * texts.size / MOST_TEXTS] }

        /** More than this many at once only warm the phone. */
        private const val MOST_CORES = 4

        /** What a text ends with that is a sentence already. */
        private const val ENDS = ".!?"

        /** How far the sentences a skill was taught draw it away from its description. */
        private const val LESSONS = 1f

        /** What separates what a wish is about from what is to be done: "alarm.take". */
        private const val ACT = '.'
        private const val CHANGE = "change"

        /** As likely as everything else together. */
        private const val EVEN = 0.5f

        /** What an app does instead of what it cannot do: a new one for a changed one, and else it shows what there is. */
        private val INSTEAD = listOf("make", "look")
        private const val NEARLY = 0.5f

        /** From here on a skill is for something, and from there on it clearly is. */
        private const val LEAST = 0.2f
        private const val CLEARLY = 0.4f

        /** What an app wrote about one skill is read so far. */
        private const val MOST_TEXTS = 12
    }
}
