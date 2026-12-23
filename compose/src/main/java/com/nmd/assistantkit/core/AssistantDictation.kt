package com.nmd.assistantkit.core

/**
 * One dictation, put together from everything the recogniser hears until the person is done.
 *
 * **Why the recogniser does not decide when it is over.** It listens for one utterance and closes
 * at the first longer breath: "Erinnere mich morgen um acht ..." - and the thought after the pause
 * was lost, with a bar on the screen that said it was finished. Whoever dictates thinks while
 * talking. So a pause ends an **utterance** here and never the dictation: what was heard is kept,
 * the microphone opens again and the next words join on. The dictation ends when the person says
 * so - or when nobody has said anything for so long that nobody is dictating any more, because a
 * microphone must never stay open on its own.
 *
 * Pure text and counting, no Android: what [AssistantSpeech] does with each ending is decided here
 * and can be tested without a device.
 */
internal class AssistantDictation {

    /** The utterances that are over, joined. */
    private var said = ""

    /** The utterance being spoken. Changes with every word. */
    private var live = ""

    /** How many times in a row the microphone was open and nothing was said. */
    private var silences = 0

    private var troubles = 0

    /** The person is done: whatever ends next ends the dictation. */
    var isClosing = false
        private set

    /** Everything understood so far. */
    val text: String
        get() = join(said, live)

    /** What to do now that the recogniser has stopped. */
    enum class Next {

        /** Open the microphone again, the dictation goes on. */
        LISTEN,

        /** Over, and there is [text]. */
        DONE,

        /** Over, and nothing was understood. */
        FAILED
    }

    /** A new dictation: nothing said yet. */
    fun begin() {
        said = ""
        live = ""
        silences = 0
        troubles = 0
        isClosing = false
    }

    /** The words of the running utterance, as far as they are understood. */
    fun hears(words: String) {
        if (words.isBlank()) return
        live = words.trim()
        silences = 0
        troubles = 0
    }

    /** The person has tapped: the next ending is the last. */
    fun close() {
        isClosing = true
    }

    /**
     * An utterance is over.
     *
     * @param words what the recogniser settled on. Blank keeps what was heard on the way: it does
     * not always want to commit to words that were perfectly good.
     */
    fun ends(words: String = ""): Next {
        val utterance = words.trim().ifEmpty { live }
        said = join(said, utterance)
        live = ""
        if (utterance.isEmpty()) silences++ else silences = 0
        return when {
            isClosing || silences >= MOST_SILENCES -> over()
            // Nobody has spoken since the tap: that is a microphone opened by mistake, or one that
            // hears nothing. Saying so helps, listening on does not.
            said.isEmpty() -> Next.FAILED
            else -> Next.LISTEN
        }
    }

    /**
     * The recogniser gave up for a reason of its own - busy, disconnected, no network.
     *
     * Worth another try or two in the middle of a dictation, not for ever.
     */
    fun breaks(): Next {
        said = join(said, live)
        live = ""
        troubles++
        return if (isClosing || troubles > MOST_TROUBLES) over() else Next.LISTEN
    }

    private fun over(): Next = if (said.isEmpty()) Next.FAILED else Next.DONE

    companion object {

        /** So many silent rounds in a row, and nobody is dictating any more. */
        private const val MOST_SILENCES = 2

        private const val MOST_TROUBLES = 2

        /** Two pieces of writing as one, with a single space between them. */
        fun join(before: String, after: String): String = when {
            before.isBlank() -> after.trim()
            after.isBlank() -> before.trimEnd()
            else -> before.trimEnd() + " " + after.trim()
        }
    }
}
