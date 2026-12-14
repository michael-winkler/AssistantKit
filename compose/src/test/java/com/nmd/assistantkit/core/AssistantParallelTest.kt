package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AssistantParallelTest {

    @Test
    fun `results come back in the order of their numbers`() {
        val squares = AssistantParallel.map(8) { i ->
            Thread.sleep((8 - i) * 5L)
            i * i
        }
        assertEquals(listOf(0, 1, 4, 9, 16, 25, 36, 49), squares)
    }

    @Test
    fun `a failure in one piece reaches the caller`() {
        assertThrows(IllegalStateException::class.java) {
            AssistantParallel.map(3) { i -> check(i != 2) { "piece $i" } }
        }
    }

    @Test
    fun `nothing or one piece runs on the calling thread`() {
        assertEquals(emptyList<Int>(), AssistantParallel.map(0) { it })
        assertEquals(listOf(Thread.currentThread().name), AssistantParallel.map(1) { Thread.currentThread().name })
    }
}