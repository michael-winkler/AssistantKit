package com.nmd.assistantkit.core

/**
 * What one word of a sentence is, as [AssistantKnowledge] reads it.
 *
 * @param place where the word stands in what was typed.
 * @param shares how likely each [Kind] is, in their order, summing to one.
 */
internal class AssistantMark(val place: IntRange, private val shares: FloatArray) {

    /** What a word can be. The order is the one the network was taught. */
    enum class Kind {
        /** Nothing but the asking itself, what is said by the way, and the kind of thing it goes into. */
        ASKING,

        /** The thing itself: what one would like to read as the entry later. */
        THING,

        /** Somebody it is done to: who is called, written to, whose birthday it is. */
        PERSON,

        /** A number that is a value of its own. */
        AMOUNT,
        DAY,
        TIME,
        LENGTH,
        OFTEN
    }

    /** What it is taken for. */
    val kind: Kind = Kind.entries[shares.indices.maxBy { shares[it] }]

    /** How sure that is. */
    val share: Float get() = shares[kind.ordinal]

    fun share(kind: Kind): Float = shares[kind.ordinal]
}
