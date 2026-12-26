package com.nmd.assistantkit.core

import kotlin.math.exp
import kotlin.math.ln

/**
 * Which skill a sentence means, decided from **everything** that is known about it at once.
 *
 * **Why one decision instead of a row of them.** The rules, the learned networks and the meaning
 * vectors each read a sentence in their own way, and each is right where another is wrong. Asked
 * one after another, the first to find anything had the say, and what the others knew was only
 * heard at a few guarded doors. A language model choosing a tool does it differently: every tool
 * gets a score from the whole context, the scores become likelihoods that sum to one (softmax), and
 * "none of these" stands among them as a choice of its own. That is what happens here, with the
 * three readings and the grammar of the sentence as the context.
 *
 * **What comes out can be compared.** A likelihood says when to act, when to ask between the two or
 * three that share it, and when the sentence is not for this app - three cut-offs on one scale
 * instead of a threshold per reading.
 *
 * **It looks twice.** First at what the app itself brought: its words, its sentences, what its networks
 * learnt from them. What that settles is settled. Only what it leaves open is weighed again together with
 * what everybody knows about how people talk ([AssistantKnowledge]). Nobody from outside overrules an app
 * in its own words - and whoever says it in words the app never heard is understood all the same.
 *
 * **Where the weights come from.** Fitted once, offline, on sentences the networks had not learnt, in
 * all four languages, with much training, with little and with none, then written down in [Evidence]
 * (`AssistantDecisionFitTest` does it again with what is in the repository). They weigh **kinds of
 * evidence**, never a word or a skill, so they hold for a catalogue nobody has seen. Fitted on
 * three languages they read the fourth as well as when it was among them.
 *
 * **What it may not do** is settled by the engine around it: a refusal, a contradiction and a
 * question about one's own state never reach this, and what a sentence would write is asked
 * about before it happens.
 */
internal object AssistantDecision {

    /**
     * What is known about one sentence.
     *
     * @property ruled the reading of the rules alone.
     * @property points the points the rules gave, by skill id.
     * @property opinion what the networks say.
     * @property near how near the sentence is in meaning to each skill, by its id.
     * @property outside how likely the words are from outside the app ([AssistantScopeModel]).
     * @property outsideNear how near the sentence is in meaning to the nearest outside example.
     * @property unknown whether it carries a word no skill was taught.
     * @property aim what the sentence wants done, where its grammar says so ([AssistantAims]).
     * @property aims what each skill does, by its id.
     * @property named the parts of the app it names, and how plainly ([AssistantSubjects]).
     * @property dealtWith the parts that deal with something it speaks of, though it does not name them.
     * @property viewed the parts of the app with something that looks and is no mere screen.
     * @property isOwn whether one speaks of oneself: "my", "did I".
     * @property isShown whether something is to be shown, and nothing is asked: "check the messages".
     * @property unheard how much of it each skill was never taught, by its id ([AssistantIntentModel.unheard]).
     * @property isTold whether it tells what somebody does or did, and [told] the skills that is mostly done for.
     * @property isElsewhere whether it speaks of something no part of the app deals with: a taxi, the weather.
     * @property known what somebody who never saw this app takes the sentence for ([AssistantAcquaintance]).
     * @property isTaught whether the app was taught sentences for its skills, and did not only name them.
     */
    class Context(
        val ruled: AssistantUnderstanding,
        val points: Map<String, Int>,
        val opinion: AssistantIntentModel.Opinion,
        val near: Map<String, Float>,
        val meaning: AssistantMeaning,
        val outside: Double,
        val outsideNear: Float,
        val unknown: Boolean,
        val aim: AssistantAim? = null,
        val aims: Map<String, AssistantAim> = emptyMap(),
        val dealtWith: Set<Any> = emptySet(),
        val named: Map<Any, Float> = emptyMap(),
        val viewed: Set<Any> = emptySet(),
        val isOwn: Boolean = false,
        val isShown: Boolean = false,
        val unheard: Map<String, Float> = emptyMap(),
        val isElsewhere: Boolean = false,
        val isTold: Boolean = false,
        val told: Set<String> = emptySet(),
        val saidSo: Set<Any> = emptySet(),
        val known: AssistantAcquaintance.Known = AssistantAcquaintance.Known.NOTHING,
        val isTaught: Boolean = true
    ) {
        val isQuestion: Boolean = meaning.isQuestion || meaning.asksYesNo
        val shows: Boolean = meaning.categories.any { it in SHOWING }

        /** The skills the rules wanted to ask about. */
        val asked: Set<String> = when (ruled) {
            is AssistantUnderstanding.NeedsClarification -> ruled.candidates.map { it.id }.toSet()
            is AssistantUnderstanding.Unclear ->
                if (ruled.nearMiss) ruled.suggestions.map { it.id }.toSet() else emptySet()
            else -> emptySet()
        }
        val mostPoints: Float = (points.values.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
        val leastNear: Float = near.values.minOrNull() ?: 0f
        val mostNamed: Float = named.values.maxOrNull() ?: 0f
    }

    /**
     * One kind of evidence and how much it weighs.
     *
     * The first group speaks for a skill, the second for "none of these". Everything measured runs
     * from about 0 to 1, so the weights can be read against each other.
     *
     * @property alone its weight in the first look, which knows nothing but what the app itself brought.
     * @property taught its weight in the second one, which knows how people talk as well, where the app was taught
     *   sentences for its skills ...
     * @property untaught ... and where it only named them. A network that learnt from titles is a poor witness.
     */
    enum class Evidence(val alone: Float, val taught: Float, val untaught: Float) {

        /** How likely the networks find the skill. */
        NETWORKS(2.66f, 0.51f, 1.16f),

        /** How many of the networks put it first - one mind or an average of guesses. */
        VOTES(1.96f, 0.46f, 0.67f),

        /** How near the sentence is to it in meaning. */
        MEANING(2.54f, 1.37f, 2.50f),

        /** Its points from the rules, beside those of the best. */
        POINTS_BESIDE_BEST(0.62f, 0f, 0f),

        /** Its points from the rules, as such. */
        POINTS(0.83f, 0f, 0f),

        /** The rules would have carried it out - as sure as they were. */
        RULED(0.37f, 0.20f, 0.33f),

        /** The rules would have asked about it. */
        ASKED(0.51f, 0f, 0f),

        /** It opens a screen, and something is to be shown. */
        SHOWS_AND_OPENS(0.75f, 0f, 0.71f),

        /** It writes, and the sentence is a question. */
        ASKS_AND_WRITES(-1.00f, -0.74f, -0.50f),

        /** It only opens a screen, and a day was said: a screen has no use for it. */
        DAY_AND_OPENS(-1.76f, 0f, 0f),

        /** It does what the sentence wants done: shows, makes, takes away. */
        AIM_FITS(0.28f, 0f, 0f),

        /** It does something else: the sentence wants to see a thing, and it makes one. */
        AIM_AGAINST(-1.83f, -0.83f, -0.95f),

        /** Its part of the app is named: "alarms". */
        NAMED(1.18f, 0f, 0f),

        /** ... and it does what is wanted there: "check my alarms" and the list of them. */
        NAMED_AND_FITS(0.78f, 0.58f, 0.74f),

        /** It speaks of something the part of the app deals with: "buy quark" and the shopping. */
        DEALS_WITH(1.47f, 0.93f, 1.43f),

        /** Another part of the app is named, and its own is not. */
        NAMED_ELSEWHERE(-1.26f, -0.76f, -1.09f),

        /** Words nobody ever said for it: "I'm going to **sleep**" and the start of a training. */
        UNHEARD(-1.83f, -1.32f, -1.97f),

        /** It is told, and nobody asks for this so: "I drink coffee every morning". */
        NOT_TOLD(-0.68f, 0f, 0f),

        /** Whoever knows how people talk would take it for this ([AssistantKnowledge]). */
        KNOWN(0f, 6.69f, 5.65f),

        /** What "none of these" has before anything is known. */
        NONE(1.69f, 1.42f, 2.08f),

        /** How likely the networks find the sentence to be from outside - a class they learnt. */
        NONE_NETWORKS(1.63f, 1.03f, 0.97f),
        NONE_VOTES(1.49f, 0.68f, 0.59f),

        /** Whoever knows how people talk finds nothing here that it is for. */
        NONE_KNOWN(0f, 2.12f, 2.10f),

        /** The same from the words alone ([AssistantScopeModel]). */
        NONE_WORDS(1.71f, 0.27f, 0.83f),

        /** How near the sentence is in meaning to one nobody asks this app. */
        NONE_MEANING(1.74f, 1.33f, 2.05f),

        /** The rules understood nothing. */
        NONE_UNCLEAR(0.94f, 2.01f, 0.91f),

        /** It carries a word no skill was taught. */
        NONE_UNKNOWN(1.50f, 2.15f, 1.01f),

        /** It names a part of the app: "the best alarm clock". */
        NONE_NAMED(0.97f, 1.01f, 0.53f),

        /** It names one and speaks of oneself: "my alarms". */
        NONE_NAMED_OWN(-0.93f, 0f, 0f),

        /** It names one and orders it to be shown: "check the alarms". */
        NONE_NAMED_SHOWN(1.51f, 0f, 0f),

        /** It speaks of something a part of the app deals with. */
        NONE_DEALT_WITH(0.96f, 0.40f, 0.73f),

        /** It is a question - most of what is asked in the world is not for this app. */
        NONE_ASKS(0.54f, 1.40f, 0f),

        /** It speaks of what other apps are for: "call me a **taxi**". */
        NONE_ELSEWHERE(1.94f, 0f, 0f),

        /** Somebody tells what they do or did. */
        NONE_TOLD(0.70f, 0f, 0f)
    }

    /** How likely each of [skills] is, in their order, and behind them how likely none of them is. */
    fun weigh(skills: List<AssistantSkill>, context: Context): FloatArray {
        val rows = skills.map { evidenceOf(it, context) }
        val alone = shares(rows + evidenceOfNone(context), ALONE)
        if (context.known.shares.isEmpty() || isSettled(skills, alone, context)) return alone
        // A strange word is no reason to doubt where somebody who knows how people talk knows what is meant all the same.
        val again = shares(rows + evidenceOfNone(context, doubt = context.known.none), if (context.isTaught) TAUGHT else UNTAUGHT)
        // Where that leaves it open as well, what the app was taught to take it for is the better guess - unless nobody else would.
        val own = skills.indices.maxBy { alone[it] }
        if (context.isTaught && alone[own] >= LIKELY && again[own] >= HARDLY && skills.indices.none { again[it] * TRUST >= EVEN }) return alone
        // "Where does Batman live" is asked like a question for somebody's address. That nothing here was meant, and by
        // what words, the app was taught: against both it takes somebody who is sure.
        val meant = skills[skills.indices.maxBy { again[it] }].id
        val share = context.known.shares[meant] ?: 0f
        if (alone.last() >= CLEAR && context.outside >= STRANGE && share < SURELY) return alone
        // "Jot down flour and salt" is a note by its own words, and what it was taught says so too: whoever thinks of the
        // shopping has to find that likelier than everything else together.
        if (context.isTaught && share < LIKELIER && alone[own] > alone.last() && (context.ruled as? AssistantUnderstanding.Act)?.skill?.id == skills[own].id) return alone
        // "Flight mode" is hardly the dark one, only it comes nearest here. In an app that taught nothing, what would as
        // soon be nothing at all and what the rules did not find either is asked about.
        val doubted = context.known.none + if (context.unknown) CLEARLY_MORE else 0f
        val isDoubted = !context.isTaught && share < doubted && (context.ruled as? AssistantUnderstanding.Act)?.skill?.id != meant
        val trust = if (isDoubted) DOUBTFUL else TRUST
        return FloatArray(again.size) { again[it] * trust }.also { it[it.lastIndex] += 1f - trust }
    }

    /**
     * Whether the first look needs no second one: it is sure of a skill, or finds likely what the rules are sure of.
     * What is for other apps nobody has to be asked about either: whoever knows how people talk takes "call me a
     * taxi" for a call.
     */
    fun isSettled(skills: List<AssistantSkill>, shares: FloatArray, context: Context): Boolean {
        if (context.isElsewhere) return true
        val best = skills.indices.maxByOrNull { shares[it] } ?: return true
        if (shares[best] <= shares.last()) return false
        return shares[best] >= CLEAR || shares[best] >= EVEN &&
            (context.ruled as? AssistantUnderstanding.Act)?.let { it.skill.id == skills[best].id && it.confidence >= CLEAR } == true
    }

    private fun shares(rows: List<FloatArray>, weights: FloatArray): FloatArray {
        val scores = rows.map { row ->
            var sum = 0f
            for (i in row.indices) sum += row[i] * weights[i]
            sum
        }
        val top = scores.max()
        val shares = FloatArray(scores.size) { exp(scores[it] - top) }
        val total = shares.sum()
        return FloatArray(shares.size) { shares[it] / total }
    }

    /** What speaks for one skill, in the order of [Evidence]. */
    fun evidenceOf(skill: AssistantSkill, context: Context): FloatArray {
        val row = FloatArray(Evidence.entries.size)
        val points = context.points[skill.id] ?: 0
        row[Evidence.NETWORKS] = share(context.opinion.shares[skill.id] ?: 0.0)
        row[Evidence.VOTES] = context.opinion.votes[skill.id] ?: 0f
        row[Evidence.MEANING] = context.near[skill.id] ?: context.leastNear
        row[Evidence.POINTS_BESIDE_BEST] = points / context.mostPoints
        row[Evidence.POINTS] = minOf(points, MANY_POINTS).toFloat() / MANY_POINTS
        (context.ruled as? AssistantUnderstanding.Act)?.takeIf { it.skill.id == skill.id }
            ?.let { row[Evidence.RULED] = it.confidence }
        if (skill.id in context.asked) row[Evidence.ASKED] = 1f
        if (skill.ability == AssistantAbility.OPEN && context.shows) row[Evidence.SHOWS_AND_OPENS] = 1f
        val part = AssistantSubjects.partOf(skill)
        // "Any alarms for Saturday": where nothing else shows them, the screen does.
        val isOnlyView = context.aim == AssistantAim.LOOK && part !in context.viewed
        if (skill.ability == AssistantAbility.OPEN && AssistantSemanticCategory.DATE in context.meaning && !isOnlyView) {
            row[Evidence.DAY_AND_OPENS] = 1f
        }
        if (skill.writes && context.isQuestion) row[Evidence.ASKS_AND_WRITES] = 1f
        val does = context.aims[skill.id]
        if (context.aim != null && does != null) row[if (does == context.aim) Evidence.AIM_FITS else Evidence.AIM_AGAINST] = 1f
        val named = context.named[skill.id] ?: context.named[part]
        if (part in context.dealtWith) row[Evidence.DEALS_WITH] = 1f
        if (named != null) {
            row[Evidence.NAMED] = named
            if (context.aim != null && does == context.aim) row[Evidence.NAMED_AND_FITS] = named
        } else row[Evidence.NAMED_ELSEWHERE] = context.mostNamed
        row[Evidence.KNOWN] = share((context.known.shares[skill.id] ?: 0f).toDouble())
        row[Evidence.UNHEARD] = context.unheard[skill.id] ?: 0f
        if (context.isTold && skill.id !in context.told) row[Evidence.NOT_TOLD] = 1f
        return row
    }

    /**
     * What speaks for "none of these" - a choice of its own, not what is left over.
     *
     * @param doubt how far it counts that the app itself does not understand the sentence.
     */
    fun evidenceOfNone(context: Context, doubt: Float = 1f): FloatArray {
        val row = FloatArray(Evidence.entries.size)
        val outside = context.outside.coerceIn(LEAST_SHARE, 1 - LEAST_SHARE)
        row[Evidence.NONE] = 1f
        row[Evidence.NONE_NETWORKS] = share(context.opinion.outside)
        row[Evidence.NONE_VOTES] = context.opinion.outsideVotes
        row[Evidence.NONE_KNOWN] = share(context.known.none.toDouble())
        row[Evidence.NONE_WORDS] = (ln(outside / (1 - outside)) / SPREAD).toFloat()
        row[Evidence.NONE_MEANING] = context.outsideNear
        if (context.ruled is AssistantUnderstanding.Unclear) row[Evidence.NONE_UNCLEAR] = doubt
        if (context.unknown) row[Evidence.NONE_UNKNOWN] = doubt
        row[if (context.isOwn) Evidence.NONE_NAMED_OWN else if (context.isShown) Evidence.NONE_NAMED_SHOWN else Evidence.NONE_NAMED] = context.mostNamed
        if (context.dealtWith.isNotEmpty()) row[Evidence.NONE_DEALT_WITH] = 1f
        if (context.isQuestion) row[Evidence.NONE_ASKS] = doubt
        if (context.isElsewhere) row[Evidence.NONE_ELSEWHERE] = 1f
        if (context.isTold) row[Evidence.NONE_TOLD] = 1f
        return row
    }

    private operator fun FloatArray.set(evidence: Evidence, value: Float) = set(evidence.ordinal, value)

    private val ALONE = weights { it.alone }
    private val TAUGHT = weights { it.taught }
    private val UNTAUGHT = weights { it.untaught }
    private fun weights(of: (Evidence) -> Float) = FloatArray(Evidence.entries.size) { of(Evidence.entries[it]) }

    /** A likelihood on a scale where ten times less likely is always the same step; 0 to 1. */
    private fun share(value: Double): Float = (1 + ln(value.coerceAtLeast(LEAST_SHARE)) / SPREAD).toFloat()

    private val SHOWING = setOf(AssistantSemanticCategory.SHOW, AssistantSemanticCategory.OPEN)

    /** From here on the first look is sure, and from there on something is more likely than everything else together. */
    private const val CLEAR = 0.9f
    private const val EVEN = 0.5f

    /** From here on the first look finds something likely, and from there on the second one does not rule it out. */
    private const val LIKELY = 0.7f
    private const val HARDLY = 0.2f

    /** From here on the words of a sentence are not the ones the app was taught, and from there on it is known what they mean. */
    private const val STRANGE = 0.8f
    private const val SURELY = 0.5f
    private const val LIKELIER = 0.65f

    /** How far whoever does not know the app is believed, and how far where they doubt it themselves. A question back is better than the wrong thing done. */
    private const val TRUST = 0.77f
    private const val DOUBTFUL = 0.45f

    /** By how much something has to be likelier than nothing where a word of the sentence is strange to the app. */
    private const val CLEARLY_MORE = 0.2f

    /** Below this a likelihood says no more than "hardly". */
    private const val LEAST_SHARE = 1e-3
    private val SPREAD = -ln(LEAST_SHARE)

    /** From here on more points say nothing more. */
    private const val MANY_POINTS = 20
}
