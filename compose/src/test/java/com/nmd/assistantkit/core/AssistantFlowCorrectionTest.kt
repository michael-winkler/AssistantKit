package com.nmd.assistantkit.core

import com.nmd.assistantkit.flow.AssistantFlow
import com.nmd.assistantkit.flow.AssistantFlowCorrection
import com.nmd.assistantkit.flow.AssistantFlowStart
import com.nmd.assistantkit.flow.AssistantSlotKind
import com.nmd.assistantkit.flow.AssistantStep
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantFlowCorrectionTest {

    private val steps = listOf("start", "end", "pause").map {
        AssistantStep(it, UiText.DynamicString(it), AssistantSlotKind.TIME)
    }
    private val flow = object : AssistantFlow {
        override val job = "test"
        override suspend fun prepare() = AssistantFlowStart.Ready(UiText.DynamicString("Ready"), steps.first())
        override fun parse(step: AssistantStep, input: String) = input.takeIf { it.matches(Regex("\\d{2}:\\d{2}")) }
        override fun next(values: Map<String, String>) = steps.firstOrNull { it.slot !in values }
        override fun summary(values: Map<String, String>) = emptyList<AssistantSummaryRow>()
        override suspend fun submit(values: Map<String, String>): AssistantJobResult = error("Must not submit while correcting")
    }

    @Test
    fun `explicit correction targets the previous answer not the current compatible slot`() {
        val values = mapOf("start" to "07:00", "end" to "15:00")
        val result = AssistantFlowCorrection.find(flow, values, values.keys.toList(), steps.last(), "14:00")
        assertEquals("end", result?.first?.slot)
        assertEquals("14:00", result?.second)
        assertEquals("15:00", values["end"])
    }

    @Test
    fun `correction also works while the summary is displayed`() {
        val values = mapOf("start" to "07:00", "end" to "15:00", "pause" to "00:30")
        val result = AssistantFlowCorrection.find(flow, values, values.keys.toList(), null, "00:45")
        assertEquals("pause", result?.first?.slot)
        assertEquals("00:45", result?.second)
    }

    @Test
    fun `unparseable correction leaves the draft alone`() {
        assertNull(AssistantFlowCorrection.find(flow, mapOf("start" to "07:00"), listOf("start"), steps[1], "nonsense"))
    }
}