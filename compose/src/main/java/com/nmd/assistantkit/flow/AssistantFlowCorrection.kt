package com.nmd.assistantkit.flow

/** Resolves a correction against previously answered slots without changing the live draft. */
internal object AssistantFlowCorrection {

    fun find(
        flow: AssistantFlow,
        values: Map<String, String>,
        answered: List<String>,
        current: AssistantStep?,
        text: String
    ): Pair<AssistantStep, String>? = answered.asReversed()
        .filter { it != current?.slot }
        .firstNotNullOfOrNull { slot ->
            val probe = values - slot
            val step = flow.next(probe)?.takeIf { it.slot == slot }
            step?.let { flow.parse(it, text)?.let { value -> it to value } }
        }
}