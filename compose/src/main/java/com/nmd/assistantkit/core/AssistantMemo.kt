package com.nmd.assistantkit.core

import java.util.concurrent.ConcurrentHashMap

/**
 * What was worked out once, kept for the next time it is asked for.
 *
 * **Why it is needed.** A sentence is held against every keyword of the catalogue, several thousand
 * of them, and they are made of the same few hundred words. Their stems, their roots and their
 * plain spelling were worked out again for every pair - most of the time an answer took.
 *
 * **Only for what hangs on its key alone.** The same key gives the same answer, so nothing here can
 * go out of date and no reading differs by it. What was typed passes through as well; it stays in
 * memory, and only until [limit] is reached: then everything goes at once, which is cheaper than
 * keeping count of what was used last and costs one slower sentence.
 *
 * Safe from several threads: two that ask for the same thing at the same moment both work it out.
 */
internal class AssistantMemo<K : Any, V : Any>(private val limit: Int, private val compute: (K) -> V) {

    private val known = ConcurrentHashMap<K, V>()

    operator fun get(key: K): V = known[key] ?: compute(key).also {
        if (known.size >= limit) known.clear()
        known[key] = it
    }
}
