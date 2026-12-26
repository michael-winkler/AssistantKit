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
 * **Where the weights come from.** Fitted once, offline, on the sentences of the trainer that the
 * networks had not learnt, in all four languages and with little and much training, then written
 * down in [Evidence] (`AssistantDecisionFitTest` does it again). They weigh **kinds of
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
     * @property known what somebody who never saw this app takes the sentence for ([AssistantAcquaintance]).
     * @property isElsewhere whether it speaks of something no part of the app deals with: a taxi, the weather.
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
        val known: AssistantAcquaintance.Known = AssistantAcquaintance.Known(emptyMap(), 0f)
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

        /**
         * How far a strange word is a reason to doubt: not where somebody who knows how people talk
         * knows what is meant all the same.
         */
        val doubt: Float = when {
            known.shares.isEmpty() -> 1f
            known.nearest.isEmpty() -> known.none
            // Either it is something people often want, or it is what this app says of itself.
            else -> minOf(known.none, known.far)
        }
    }

    /**
     * One kind of evidence and how much it weighs.
     *
     * The first group speaks for a skill, the second for "none of these". Everything measured runs
     * from about 0 to 1, so the weights can be read against each other.
     */
    enum class Evidence(val weight: Float) {

        /** How likely the networks find the skill. */
        NETWORKS(0.46f),

        /** How many of the networks put it first - one mind or an average of guesses. */
        VOTES(1.32f),

        /** How near the sentence is to it in meaning. */
        MEANING(1.95f),

        /** Its points from the rules, beside those of the best. */
        POINTS_BESIDE_BEST(0.04f),

        /** Its points from the rules, as such. */
        POINTS(0.16f),

        /** The rules would have carried it out - as sure as they were. */
        RULED(0.38f),

        /** The rules would have asked about it. */
        ASKED(0.12f),

        /** It opens a screen, and something is to be shown. */
        SHOWS_AND_OPENS(0.80f),

        /** It writes, and the sentence is a question. */
        ASKS_AND_WRITES(-1.28f),

        /** It only opens a screen, and a day was said: a screen has no use for it. */
        DAY_AND_OPENS(-0.16f),

        /** It does something else than what is wanted: the sentence wants to see a thing, and it makes one. */
        AIM_AGAINST(-1.27f),

        /** Its part of the app is named, and it does what is wanted there: "check my alarms" and the list of them. */
        NAMED_AND_FITS(0.99f),

        /** It speaks of something the part of the app deals with: "buy quark" and the shopping. */
        DEALS_WITH(1.80f),

        /** Another part of the app is named, and its own is not. */
        NAMED_ELSEWHERE(-1.28f),

        /** Words nobody ever said for it: "I'm going to **sleep**" and the start of a training. */
        UNHEARD(-2.24f),

        /** It is told, and nobody asks for this so: "I drink coffee every morning". */
        NOT_TOLD(-0.05f),

        /** Whoever knows how people talk would take it for this ([AssistantKnowledge]). */
        KNOWN(6.68f),

        /** It stands near to what the app says this is for, whatever it may be ([AssistantKnowledge.placeOf]). */
        DESCRIBED(2.00f),

        /** What "none of these" has before anything is known. */
        NONE(2.51f),

        /** How likely the networks find the sentence to be from outside - a class they learnt. */
        NONE_NETWORKS(0.58f),
        NONE_VOTES(0.36f),

        /** Whoever knows how people talk finds nothing here that it is for. */
        NONE_KNOWN(2.47f),

        /** It stands far from everything the app says of its skills. */
        NONE_DESCRIBED(1.00f),

        /** The same from the words alone ([AssistantScopeModel]). */
        NONE_WORDS(0.91f),

        /** How near the sentence is in meaning to one nobody asks this app. */
        NONE_MEANING(2.41f),

        /** The rules understood nothing. */
        NONE_UNCLEAR(1.75f),

        /** It carries a word no skill was taught. */
        NONE_UNKNOWN(2.10f),

        /** It names a part of the app, and neither calls it one's own nor wants it shown: "the best alarm clock". */
        NONE_NAMED(0.15f),

        /** It speaks of something a part of the app deals with. */
        NONE_DEALT_WITH(0.43f),

        /** It is a question - most of what is asked in the world is not for this app. */
        NONE_ASKS(1.56f),

        /** It speaks of what other apps are for: "call me a **taxi**". */
        NONE_ELSEWHERE(1.88f)
    }

    /** How likely each of [skills] is, in their order, and behind them how likely none of them is. */
    fun weigh(skills: List<AssistantSkill>, context: Context): FloatArray {
        val scores = (skills.map { evidenceOf(it, context) } + evidenceOfNone(context)).map { row ->
            var sum = 0f
            for (i in row.indices) sum += row[i] * WEIGHTS[i]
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
        if (context.aim != null && does != null && does != context.aim) row[Evidence.AIM_AGAINST] = 1f
        val named = context.named[skill.id] ?: context.named[part]
        if (part in context.dealtWith) row[Evidence.DEALS_WITH] = 1f
        if (named == null) row[Evidence.NAMED_ELSEWHERE] = context.mostNamed
        else if (context.aim != null && does == context.aim) row[Evidence.NAMED_AND_FITS] = named
        row[Evidence.KNOWN] = share((context.known.shares[skill.id] ?: 0f).toDouble())
        row[Evidence.DESCRIBED] = share((context.known.nearest[skill.id] ?: 0f).toDouble())
        row[Evidence.UNHEARD] = context.unheard[skill.id] ?: 0f
        if (context.isTold && skill.id !in context.told) row[Evidence.NOT_TOLD] = 1f
        return row
    }

    /** What speaks for "none of these" - a choice of its own, not what is left over. */
    fun evidenceOfNone(context: Context): FloatArray {
        val row = FloatArray(Evidence.entries.size)
        val outside = context.outside.coerceIn(LEAST_SHARE, 1 - LEAST_SHARE)
        row[Evidence.NONE] = 1f
        row[Evidence.NONE_NETWORKS] = share(context.opinion.outside)
        row[Evidence.NONE_VOTES] = context.opinion.outsideVotes
        row[Evidence.NONE_KNOWN] = share(context.known.none.toDouble())
        row[Evidence.NONE_DESCRIBED] = share(context.known.far.toDouble())
        row[Evidence.NONE_WORDS] = (ln(outside / (1 - outside)) / SPREAD).toFloat()
        row[Evidence.NONE_MEANING] = context.outsideNear
        if (context.ruled is AssistantUnderstanding.Unclear) row[Evidence.NONE_UNCLEAR] = context.doubt
        if (context.unknown) row[Evidence.NONE_UNKNOWN] = context.doubt
        if (!context.isOwn && !context.isShown) row[Evidence.NONE_NAMED] = context.mostNamed
        if (context.dealtWith.isNotEmpty()) row[Evidence.NONE_DEALT_WITH] = 1f
        if (context.isQuestion) row[Evidence.NONE_ASKS] = context.doubt
        if (context.isElsewhere) row[Evidence.NONE_ELSEWHERE] = 1f
        return row
    }

    private operator fun FloatArray.set(evidence: Evidence, value: Float) = set(evidence.ordinal, value)

    private val WEIGHTS = FloatArray(Evidence.entries.size) { Evidence.entries[it].weight }

    /** A likelihood on a scale where ten times less likely is always the same step; 0 to 1. */
    private fun share(value: Double): Float = (1 + ln(value.coerceAtLeast(LEAST_SHARE)) / SPREAD).toFloat()

    private val SHOWING = setOf(AssistantSemanticCategory.SHOW, AssistantSemanticCategory.OPEN)

    /** Below this a likelihood says no more than "hardly". */
    private const val LEAST_SHARE = 1e-3
    private val SPREAD = -ln(LEAST_SHARE)

    /** From here on more points say nothing more. */
    private const val MANY_POINTS = 20
}
