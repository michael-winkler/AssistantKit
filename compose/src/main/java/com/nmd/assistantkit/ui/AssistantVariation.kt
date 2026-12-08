package com.nmd.assistantkit.ui

/**
 * Which of several wordings of one answer a turn uses.
 *
 * "Meintest du eines davon?" three times in a row reads like a machine. Several wordings, each
 * written by hand in all four languages, are taken in turn - by the number of the turn, so the same
 * conversation always reads the same and a test can say which sentence comes. Nothing is generated
 * and nothing is random.
 */
internal object AssistantVariation {

    /** The wording of [turn] among [wordings]; the first one for the first turn. */
    fun pick(turn: Long, wordings: List<Int>): Int = wordings[Math.floorMod(turn, wordings.size)]
}