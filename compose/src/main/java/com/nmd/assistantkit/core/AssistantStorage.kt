package com.nmd.assistantkit.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Where everything the assistant keeps on the device is read and written: the history, the lessons
 * and the usage log.
 *
 * **Never the main thread.** A store is read, extended and written back as a whole - twenty
 * conversations or two hundred turns of JSON - and the first access waits for its file. On the main
 * thread that is a frame or several missed, right when an answer moves in.
 *
 * **One after the other, in the order asked for.** Two of these at once would both start from the
 * same list, and the second would write the first one's change away. The order holds across
 * screens as well: a conversation put away by a screen that closes is there for the next one.
 *
 * **Not tied to a screen.** The conversation is put away exactly when its screen goes, and work
 * that ended with the screen would lose it.
 */
internal object AssistantStorage {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** Does [work] after everything that was asked for before. */
    fun <T> start(work: () -> T): Deferred<T> = scope.async { work() }
}
