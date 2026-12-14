package com.nmd.assistantkit.core

/**
 * Independent pieces of work on several cores at once - the members of the model's ensemble, the
 * folds of a cross-validation.
 *
 * **The same result as one after another.** Every piece gets its own number and writes only its
 * own slot; the list comes back in the order of the numbers. Nothing is shared, so nothing has to
 * be locked, and a test reads the same figures however the threads happened to run.
 *
 * Plain threads rather than coroutines: the work is pure computation, called from code that is not
 * suspending, and on a phone it runs once while the index is built.
 */
internal object AssistantParallel {

    fun <T> map(count: Int, block: (Int) -> T): List<T> {
        if (count <= 1) return List(count, block)
        val results = arrayOfNulls<Any?>(count)
        val errors = arrayOfNulls<Throwable>(count)
        val threads = (1 until count).map { i ->
            Thread {
                try {
                    results[i] = block(i)
                } catch (failure: Throwable) {
                    errors[i] = failure
                }
            }.apply { start() }
        }
        // The calling thread does a share itself instead of only waiting.
        try {
            results[0] = block(0)
        } catch (failure: Throwable) {
            errors[0] = failure
        }
        threads.forEach { it.join() }
        errors.firstOrNull { it != null }?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return results.toList() as List<T>
    }
}