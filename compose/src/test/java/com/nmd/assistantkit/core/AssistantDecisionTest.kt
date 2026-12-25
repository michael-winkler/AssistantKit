package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is known about a sentence becomes likelihoods that can be compared with each other. */
class AssistantDecisionTest {

    private val skills = AssistantFixture.index.skills.map { it.skill }.distinctBy { it.id }
    private val door = skills.first { it.ability == AssistantAbility.OPEN }
    private val writer = skills.first { it.writes && it.ability != AssistantAbility.OPEN }

    private fun context(
        ruled: AssistantUnderstanding = AssistantUnderstanding.Unclear(emptyList()),
        points: Map<String, Int> = emptyMap(),
        shares: Map<String, Double> = emptyMap(),
        near: Map<String, Float> = emptyMap(),
        outsideShare: Double = 0.0,
        outside: Double = 0.5,
        unknown: Boolean = false,
        query: String = "",
        known: AssistantAcquaintance.Known = AssistantAcquaintance.Known.NOTHING,
        isElsewhere: Boolean = false
    ) = AssistantDecision.Context(
        ruled = ruled,
        points = points,
        opinion = AssistantIntentModel.Opinion(
            shares = shares,
            votes = shares.filterValues { it > 0.5 }.mapValues { 1f },
            outside = outsideShare,
            outsideVotes = if (outsideShare > 0.5) 1f else 0f
        ),
        near = near,
        meaning = AssistantSemantics.read(query, AssistantFixture.index),
        outside = outside,
        outsideNear = outside.toFloat(),
        unknown = unknown,
        known = known,
        isElsewhere = isElsewhere
    )

    private fun shareOf(skill: AssistantSkill, context: AssistantDecision.Context) =
        AssistantDecision.weigh(skills, context)[skills.indexOf(skill)]

    @Test
    fun `the likelihoods sum to one with none of these among them`() {
        val shares = AssistantDecision.weigh(skills, context(points = mapOf(door.id to 9)))
        assertEquals(skills.size + 1, shares.size)
        assertEquals(1f, shares.sum(), 1e-4f)
        assertTrue(shares.all { it.isFinite() && it >= 0f })
    }

    @Test
    fun `a skill everything speaks for is carried out`() {
        val share = shareOf(
            door, context(
                ruled = AssistantUnderstanding.Act(door, confidence = 1f),
                points = mapOf(door.id to 20),
                shares = mapOf(door.id to 0.95),
                near = mapOf(door.id to 0.9f),
                outside = 0.05,
                known = AssistantAcquaintance.Known(mapOf(door.id to 0.95f), 0.02f)
            )
        )
        assertTrue("$share", share > 0.9f)
    }

    /** One loud word gives points; that nothing else agrees has to count for more. */
    @Test
    fun `a keyword alone does not outweigh a sentence from outside`() {
        val shares = AssistantDecision.weigh(
            skills, context(
                ruled = AssistantUnderstanding.Act(door, confidence = 0.8f),
                points = mapOf(door.id to 10),
                shares = mapOf(door.id to 0.05),
                near = mapOf(door.id to 0.3f),
                outsideShare = 0.9,
                outside = 0.95,
                unknown = true
            )
        )
        assertEquals(skills.size, shares.indices.maxBy { shares[it] })
    }

    @Test
    fun `without anything known none of these is the answer`() {
        val shares = AssistantDecision.weigh(skills, context())
        assertEquals(skills.size, shares.indices.maxBy { shares[it] })
    }

    private fun knownAs(skill: AssistantSkill, share: Float) = AssistantAcquaintance.Known(mapOf(skill.id to share), 1f - share)
    private fun likeliest(context: AssistantDecision.Context): AssistantSkill? = AssistantDecision.weigh(skills, context).let { shares -> skills.getOrNull(shares.indices.maxBy { shares[it] }) }

    /** Where the app leaves it open, it counts what people mean by such a sentence. */
    @Test
    fun `what the app was never taught is what people mean by it`() {
        assertEquals(null, likeliest(context()))
        assertEquals(writer, likeliest(context(known = knownAs(writer, 0.95f))))
        assertEquals(door, likeliest(context(known = knownAs(door, 0.95f))))
    }

    /** Whoever knows how people talk does not know this app: what it is sure of itself is not asked about. */
    @Test
    fun `what the app is sure of stays as it is`() {
        fun sure(known: AssistantAcquaintance.Known) = context(
            ruled = AssistantUnderstanding.Act(door, confidence = 1f), points = mapOf(door.id to 20), shares = mapOf(door.id to 0.95), near = mapOf(door.id to 0.9f), outside = 0.05, known = known
        )
        assertEquals(shareOf(door, sure(AssistantAcquaintance.Known.NOTHING)), shareOf(door, sure(knownAs(writer, 0.95f))), 0f)
    }

    @Test
    fun `what the rules are sure of only has to be likely`() {
        val shares = FloatArray(skills.size + 1).also { it[skills.indexOf(door)] = 0.6f; it[skills.size] = 0.4f }
        fun ruled(confidence: Float) = context(ruled = AssistantUnderstanding.Act(door, confidence = confidence))
        assertTrue(AssistantDecision.isSettled(skills, shares, ruled(1f)))
        assertFalse(AssistantDecision.isSettled(skills, shares, ruled(0.7f)))
        assertFalse(AssistantDecision.isSettled(skills, shares, context(ruled = AssistantUnderstanding.Act(writer, confidence = 1f))))
    }

    /** A taxi is fetched by no app that knows nothing of taxis, however much "call me one" sounds like a call. */
    @Test
    fun `what other apps are for is none of this one's`() =
        assertEquals(null, likeliest(context(outsideShare = 0.9, outside = 0.9, known = knownAs(writer, 0.95f), isElsewhere = true)))

    /** That nothing here is meant, and by what words, the app was taught. Then a guess is not enough. */
    @Test
    fun `against what the app was taught it takes somebody who is sure`() {
        fun strange(share: Float) = context(outsideShare = 0.95, outside = 0.95, unknown = true, near = mapOf(writer.id to 0.9f), known = knownAs(writer, share))
        assertEquals(null, likeliest(strange(0.6f)))
        assertEquals(writer, likeliest(strange(0.95f)))
    }

    /** The second look is believed so far and no further: what it leaves open is asked about. */
    @Test
    fun `whoever does not know the app is never sure of it`() =
        assertTrue(AssistantDecision.weigh(skills, context(known = knownAs(writer, 1f))).dropLast(1).max() < 0.8f)

    /** Every weight points the way its evidence is meant to. */
    @Test
    fun `more evidence never speaks against its own side`() {
        val opposing = setOf(
            AssistantDecision.Evidence.ASKS_AND_WRITES,
            AssistantDecision.Evidence.DAY_AND_OPENS,
            AssistantDecision.Evidence.AIM_AGAINST,
            AssistantDecision.Evidence.NAMED_ELSEWHERE,
            AssistantDecision.Evidence.UNHEARD,
            AssistantDecision.Evidence.NOT_TOLD,
            // Whoever speaks of their own things does not speak of something else.
            AssistantDecision.Evidence.NONE_NAMED_OWN
        )
        AssistantDecision.Evidence.entries.forEach {
            val weights = listOf(it.alone, it.taught, it.untaught)
            assertTrue(it.name, weights.all { weight -> if (it in opposing) weight <= 0 else weight >= 0 } && weights.any { weight -> weight != 0f })
        }
        val evidence = context(points = mapOf(writer.id to 5))
        val more = context(points = mapOf(writer.id to 5), near = mapOf(writer.id to 0.8f, door.id to 0.1f))
        assertTrue(shareOf(writer, more) > shareOf(writer, evidence))
    }
}
