package com.nmd.assistantkit.core

/**
 * Which of the wishes [AssistantKnowledge] tells apart the skills of an app are for.
 *
 * Nobody has to say so. The network reads what the app itself wrote about each skill - its title, its keywords,
 * the sentences it was taught - and what it takes these for is what the skill is: "Pflanze gegossen" is a plant
 * that had water, whatever the app calls it. A skill unlike anything the network knows is mostly "nothing an
 * assistant does" to it, and so are the sentences for that skill; those then say nothing against it either.
 *
 * An app may show the same thing in several ways: all birthdays, and whose is the next. These are one kind of wish, and
 * which of the skills is meant depends on the look at it that is wanted. That is read out of the app's own words as well.
 *
 * @param ids the ids of the skills.
 * @param kinds what the network takes each of them for, in the same order: each kind of wish, and behind these each look
 *   at a thing ([profile]).
 */
internal class AssistantAcquaintance(private val ids: List<String>, private val kinds: List<FloatArray>) {

    /**
     * What a sentence is for: how likely each skill, by its id, and how likely nothing of this app.
     *
     * @property kind the skills for the one kind of wish it most likely is: "Nora's number again?" is a contact to look
     *   up, and an app may have a search for that and a list of all of them.
     * @property certainty by how much likelier that kind of wish is than none at all.
     * @property strange the skills that are nothing the network ever heard of: whether these are meant it cannot say.
     * @property nothing how likely nothing is wanted at all, whatever the app can do.
     */
    class Known(
        val shares: Map<String, Float>, val none: Float,
        val kind: Set<String> = emptySet(), val certainty: Float = 0f, val strange: Set<String> = emptySet(), val nothing: Float = 0f
    ) {
        companion object {
            /** Nobody was asked. */
            val NOTHING = Known(emptyMap(), 0f)
        }
    }

    /** For each kind of wish, how much of it is which skill's. What is left is nobody's. */
    private val whose: List<FloatArray> = run {
        val labels = if (kinds.isEmpty()) 0 else AssistantKnowledge.labels
        // Squared, so that what a skill is mostly for counts, and what it is taken for now and then hardly does.
        val own = List(labels) { label ->
            val all = kinds.fold(0f) { sum, kind -> sum + kind[label] * kind[label] }
            val top = kinds.maxOf { it[label] }
            val held = if (label == AssistantKnowledge.none) all / (all + 1f) else minOf(1f, top / CLEARLY)
            FloatArray(kinds.size) { if (all == 0f) 0f else held * kinds[it][label] * kinds[it][label] / all }
        }
        List(labels) { label -> served(label).let { at -> if (at == label) own[label] else FloatArray(kinds.size) { own[at][it] * NEARLY } } }
    }

    /**
     * The kind of wish an app fulfils where somebody has the wish [label]: mostly that one. "Verschieb den Termin": the app
     * keeps appointments and cannot move one. Then what comes nearest is meant - but nothing new where something is to go.
     */
    private fun served(label: Int): Int {
        val names = AssistantKnowledge.names
        fun isThere(at: Int) = kinds.any { it[at] >= LEAST }
        return if (label == AssistantKnowledge.none || isThere(label) || names[label].endsWith(TAKE)) label else INSTEAD.firstNotNullOfOrNull { act ->
            names.indexOf(names[label].substringBefore(ACT) + ACT + act).takeIf { it >= 0 && isThere(it) }
        } ?: label
    }

    /** What each skill is mostly for, by its id. */
    private val purposes: Map<String, Int> = ids.indices.mapNotNull { at ->
        whose.indices.filter { it != AssistantKnowledge.none }.maxByOrNull { kinds[at][it] }
            ?.takeIf { kinds[at][it] >= LEAST }?.let { ids[at] to it }
    }.toMap()

    private val strange: Set<String> = ids.toSet() - purposes.keys

    /** Whether [skill] is anything the network ever heard of. What an app calls a skill for may be known to nobody else. */
    fun knows(skill: AssistantSkill): Boolean = skill.id in purposes

    /** Whether there is no doubt what [skill] is for: a list of guests is a little like a note, a call and a birthday, and none of them. */
    fun knowsWell(skill: AssistantSkill): Boolean = purposes[skill.id]?.let { kinds[ids.indexOf(skill.id)][it] >= CLEARLY } == true

    /**
     * Whether [query], said right after something was done with [topic], wants that otherwise: "oh, da ist ja Elternabend,
     * lieber um acht".
     * That it does is a matter of how people talk, and which of its values takes the place of which one of grammar.
     */
    fun isChange(query: String, topic: AssistantSkill): Boolean {
        val made = purposes[topic.id] ?: return false
        val change = AssistantKnowledge.names.indexOf(AssistantKnowledge.names[made].substringBefore(ACT) + ACT + CHANGE)
        return change >= 0 && AssistantKnowledge.of(query, made).let { it[change] >= EVEN }
    }

    /** @param topic what the last sentence was about, where there was one. */
    fun of(query: String, topic: AssistantSkill? = null): Known =
        of(AssistantKnowledge.meaningOf(query, topic?.let { purposes[it.id] } ?: AssistantKnowledge.NOTHING))

    /**
     * The same, said right after something about [topic]. What was said before makes a sentence belong to that, and to
     * nothing else: "what's the capital of Peru" is no trip because it follows an alarm. So all that neither [isAkin] to
     * the topic nor is about the same is only as likely as it is without it.
     */
    fun after(query: String, topic: AssistantSkill, isAkin: (id: String) -> Boolean): Known {
        val alone = of(query)
        val shares = of(query, topic).shares.mapValues { (id, share) ->
            if (isAkin(id) || subjectOf(id).let { it != null && it == subjectOf(topic.id) }) share else minOf(share, alone.shares[id] ?: 0f)
        }
        return Known(shares, (1f - shares.values.sum()).coerceAtLeast(0f))
    }

    /** "alarm" of "alarm.make" and "alarm.take". */
    private fun subjectOf(id: String): String? = purposes[id]?.let { AssistantKnowledge.names[it].substringBefore(ACT) }

    /** The same for a sentence whose meaning is known. */
    fun of(meaning: AssistantKnowledge.Meaning): Known {
        if (whose.isEmpty()) return Known.NOTHING
        val meant = meaning.kinds
        // How well each skill gives the look that is wanted. None is ruled out by it.
        val fits = FloatArray(ids.size) { at ->
            meaning.looks.indices.fold(HARDLY) { sum, look ->
                val akin = meaning.looks.indices.fold(0f) { all, other -> if (other != look && (other in SEVERAL) == (look in SEVERAL)) all + kinds[at][meant.size + other] else all }
                sum + meaning.looks[look] * (kinds[at][meant.size + look] + AKIN * akin)
            }
        }
        val shares = FloatArray(ids.size)
        for (label in meant.indices) {
            val own = whose[label]
            val all = own.sum()
            val fitting = if (AssistantKnowledge.names[label].endsWith(LOOK)) own.indices.fold(0f) { sum, k -> sum + own[k] * fits[k] } else 0f
            for (k in shares.indices) shares[k] += meant[label] * if (fitting > 0f) own[k] * fits[k] * all / fitting else own[k]
        }
        val most = meant.indices.filter { it != AssistantKnowledge.none }.maxBy { meant[it] }
        return Known(
            ids.indices.associate { ids[it] to shares[it] }, (1f - shares.sum()).coerceAtLeast(0f),
            kind = served(most).let { at -> ids.indices.filter { kinds[it][at] >= LEAST } }.map { ids[it] }.toSet(), certainty = meant[most] - meant[AssistantKnowledge.none],
            strange = strange, nothing = meant[AssistantKnowledge.none]
        )
    }

    companion object {

        /** What the network takes a skill for that says of itself what [texts] say, and which look at a thing it gives. */
        fun profile(texts: List<String>): FloatArray {
            val sum = FloatArray(AssistantKnowledge.labels + AssistantKnowledge.looks.size)
            val all = texts.distinct()
            // Evenly out of all of them: what stands side by side is often one sentence with another word in it.
            val said = if (all.size <= MOST_TEXTS) all else List(MOST_TEXTS) { all[it * all.size / MOST_TEXTS] }
            said.forEach { text ->
                val meaning = AssistantKnowledge.meaningOf(text)
                (meaning.kinds + meaning.looks).forEachIndexed { at, share -> sum[at] += share / said.size }
            }
            return sum
        }

        /** What separates what a wish is about from what is to be done: "alarm.take". */
        private const val ACT = '.'
        private const val CHANGE = "change"
        private const val LOOK = "${ACT}look"
        private const val TAKE = "${ACT}take"

        /** As likely as everything else together. */
        private const val EVEN = 0.5f

        /** What an app does instead of what it cannot do: a new one for a changed one, and else it shows what there is. */
        private val INSTEAD = listOf("make", "look")
        private const val NEARLY = 0.8f

        /** From here on a skill is for something, and from there on it clearly is. */
        private const val LEAST = 0.2f

        /** The looks at more than one thing: all of them, those of a day, how many, those still open. The others are at a single one. */
        private val SEVERAL = AssistantKnowledge.looks.withIndex().filter { it.value in setOf("all", "day", "number", "open") }.map { it.index }.toSet()
        private const val AKIN = 0.3f

        /** How well a skill gives a look that none of its own sentences wants. */
        private const val HARDLY = 0.05f
        private const val CLEARLY = 0.4f

        /** What an app wrote about one skill is read so far. */
        private const val MOST_TEXTS = 12
    }
}
