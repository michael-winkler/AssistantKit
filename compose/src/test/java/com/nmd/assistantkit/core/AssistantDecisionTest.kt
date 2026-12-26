package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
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
        known: AssistantAcquaintance.Known = AssistantAcquaintance.Known(emptyMap(), 0f)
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
        known = known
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

    /** Every weight points the way its evidence is meant to. */
    @Test
    fun `more evidence never speaks against its own side`() {
        val opposing = setOf(
            AssistantDecision.Evidence.ASKS_AND_WRITES,
            AssistantDecision.Evidence.DAY_AND_OPENS,
            AssistantDecision.Evidence.AIM_AGAINST,
            AssistantDecision.Evidence.NAMED_ELSEWHERE,
            AssistantDecision.Evidence.UNHEARD,
            AssistantDecision.Evidence.NOT_TOLD
        )
        AssistantDecision.Evidence.entries.forEach {
            assertTrue(it.name, if (it in opposing) it.weight < 0 else it.weight > 0)
        }
        val evidence = context(points = mapOf(writer.id to 5))
        val more = context(points = mapOf(writer.id to 5), near = mapOf(writer.id to 0.8f, door.id to 0.1f))
        assertTrue(shareOf(writer, more) > shareOf(writer, evidence))
    }
}
