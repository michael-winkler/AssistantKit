package com.nmd.assistantkit.core

/**
 * What somebody who has begun to type may be on the way to, offered above the keyboard.
 *
 * First what the person asked before, in their own words: nothing is as likely to be asked again. Then what
 * the app calls the things it can do, and the sentences it gives as examples. Every word typed has to begin
 * a word of what is offered - so the row says what somebody means and never what they might like as well.
 *
 * Text held against text, on the device: nothing is guessed, and nothing is kept.
 */
internal object AssistantCompletion {

    /**
     * @property text what is offered, and asked when it is taken.
     * @property skill what it is for; `null` for a sentence of the person's own.
     * @property isName [text] is what the app calls [skill], and no sentence.
     */
    data class Offer(val text: String, val skill: AssistantSkill? = null, val isName: Boolean = false)

    /** @param asked what the person asked before, the newest first. */
    fun of(typed: String, asked: List<String>, index: AssistantIndex, isOffered: (AssistantSkill) -> Boolean): List<Offer> {
        val words = AssistantEngine.tokenize(typed)
        if (words.isEmpty() || words.last().length < SHORTEST && words.size < 2) return emptyList()
        val again = asked.filter { it.length <= LONGEST }.map { Offer(it) }
        val entries = index.skills.filter { isOffered(it.skill) }
        // "Zeig mir die No...": what is looked for is the name, not the way of asking for it.
        val asking = words.dropLast(1).filterNot { it in index.stopWords || it in index.commandWords } + words.last()
        val names = entries.filter { fits(asking, it.title) }.map { Offer(it.title, it.skill, isName = true) }
        val examples = entries.mapNotNull { entry -> entry.example?.let { Offer(it, entry.skill) } }
        val begun = words.joinToString(" ")
        fun begins(offer: Offer) = AssistantEngine.tokenize(offer.text).joinToString(" ").startsWith(begun)
        return (again.filter(::begins).take(MOST_OWN) + names.sortedByDescending(::begins) + examples.filter(::begins) +
            again.filter { fits(words, it.text) }.take(MOST_OWN) + examples.filter { words.size > 1 && fits(words, it.text) })
            .distinctBy { AssistantEngine.tokenize(it.text) }
            .filterNot { AssistantEngine.tokenize(it.text) == words }
            .take(MOST)
    }

    /** Which of [options] is being typed - for a question with more answers than there is room for buttons. */
    fun of(typed: String, options: List<String>): List<Int> {
        val words = AssistantEngine.tokenize(typed)
        if (words.isEmpty()) return emptyList()
        return options.indices.filter { fits(words, options[it]) }
            .sortedByDescending { AssistantEngine.tokenize(options[it]).firstOrNull()?.startsWith(words.first()) == true }.take(MOST)
    }

    /** Whether every one of [words] is in [text]; the last of them may only have been begun. */
    private fun fits(words: List<String>, text: String): Boolean {
        val said = AssistantEngine.tokenize(text)
        return words.withIndex().all { (at, word) ->
            said.any { it.startsWith(word) || at < words.lastIndex && AssistantEngine.isSameWord(it, word) }
        }
    }

    /** One letter alone begins half the catalogue. */
    private const val SHORTEST = 2

    /** What is longer is a story, and nobody tells it twice. */
    private const val LONGEST = 80
    private const val MOST_OWN = 2
    private const val MOST = 4
}
