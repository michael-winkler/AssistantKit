package com.nmd.assistantkit.core

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * What is said to the assistant about the assistant: "Was kannst du?", "Hörst du mich ab?", "Du bist toll".
 *
 * It is what many people say first, and none of it stands in a catalogue - so all of it was "nicht verstanden".
 *
 * **How it is told.** By phrases a sentence has to be, from its first word to its last; what may stand in between
 * says nothing ("eigentlich", "please"). "Kannst du mir helfen" is one, "Kannst du mir helfen, die Koffer zu packen" is
 * read like any other sentence. So nothing is taken away from the app - nor by the phrases that may mean something of
 * its own, a "Verlauf" or a "Hilfe": those count only where no capability goes by that name.
 *
 * **How a phrase is written**, in a file for each language: its words, `a/b` for one or the other, `(a)` for one that
 * may be missing, `a_b` for two that belong together, `a*` for whatever begins so, `…` for any few words, `LANGUAGE`
 * for any of those listed. A leading `?` marks one an app may mean something of its own by.
 */
internal object AssistantItself {

    /** What about it. */
    enum class Topic { CAN, WHO, LISTENING, DATA, OFFLINE, VOICE, UNDO, LEARNING, FORGET, HISTORY, LANGUAGES, WELLBEING, PRAISE, WRONG, NEW }

    /** What [query] says about the assistant - nothing where it speaks of anything else, or of something [index] has itself. */
    fun of(query: String, index: AssistantIndex): List<Topic> {
        val phrases = found(query, index.language)
        val line = " ${AssistantEngine.tokenize(query).joinToString(" ")} "
        val isTheApps = phrases.any { it.isShared } && index.skills.any { entry -> entry.keywords.any { it !in index.stopWords && " $it " in line } }
        return if (isTheApps) emptyList() else phrases.map { it.topic }.distinct()
    }

    /** The same without an app that might mean something of its own. */
    fun of(query: String, language: String): List<Topic> = found(query, language).map { it.topic }.distinct()

    private fun found(query: String, language: String): List<Phrase> {
        if (query.length > LONGEST) return emptyList()
        val phrases = PHRASES.getOrPut(language) { Phrases.read(language) }
        phrases.phrase(query)?.let { return listOf(it) }
        // "Wow, du bist ja schlau", "Wer bist du und was kannst du?": every part of it has to be one.
        val parts = query.split(PARTS).filterNot(phrases::saysNothing)
        return if (parts.size > MOST_PARTS) emptyList() else parts.map { phrases.phrase(it) ?: return emptyList() }
    }

    private class Phrases(private val all: List<Phrase>, private val between: Set<String>) {

        private val known: Set<String> = all.flatMapTo(mutableSetOf()) { it.words } + between

        /** The phrase [text] is as a whole. */
        fun phrase(text: String): Phrase? {
            val words = AssistantEngine.tokenize(text).map(::meant)
            val said = words.toSet()
            return all.firstOrNull { it.mayBe(said) && it.says(words, between) }
        }

        fun saysNothing(text: String): Boolean = AssistantEngine.tokenize(text).all(between::contains)

        /**
         * The word somebody meant who mistyped it: "programiert", "rückgänig". Its last letter has to be right - in
         * Polish and in Czech that one tells "du" from "ich".
         */
        private fun meant(word: String): String {
            if (word.length < SHORT || word in known) return word
            return known.singleOrNull { it.last() == word.last() && (it.length > LONG || it.toList().sorted() == word.toList().sorted()) && AssistantEngine.isTypo(it, word) } ?: word
        }

        companion object {
            fun read(language: String): Phrases {
                val sections = mutableMapOf<String, MutableList<String>>()
                val file = AssistantItself::class.java.getResourceAsStream("/com/nmd/assistantkit/assistant-itself-$language.txt")
                var section = mutableListOf<String>()
                file?.bufferedReader()?.useLines { lines ->
                    lines.map { it.trim() }.filterNot { it.isEmpty() || it.startsWith('#') }.forEach {
                        if (it.startsWith('[')) section = sections.getOrPut(it.trim('[', ']')) { mutableListOf() } else section += it
                    }
                }
                fun words(name: String) = sections.remove(name).orEmpty().flatMap { it.split(' ') }
                val between = words("between").flatMapTo(mutableSetOf()) { it.split('_') }
                val languages = words(LANGUAGE).joinToString("/")
                return Phrases(
                    sections.flatMap { (name, said) -> said.map { Phrase(Topic.valueOf(name.uppercase(Locale.ROOT)), it.replace(LANGUAGE, languages)) } }, between
                )
            }
        }
    }

    private class Phrase(val topic: Topic, said: String) {

        val isShared = said.startsWith(SHARED)
        private val parts = said.removePrefix(SHARED).split(' ').map(::Part)
        val words: List<String> = parts.flatMap { part -> part.either.flatten().filterNot { it.endsWith('*') } }

        /** Whether what it cannot be without is [said] at all: nearly always it is not, and that is quickly seen. */
        fun mayBe(said: Set<String>): Boolean = parts.all { part ->
            part.isOptional || part.isAny || part.either.any { it.first() in said || it.first().endsWith('*') }
        }

        fun says(words: List<String>, between: Set<String>, at: Int = 0, next: Int = 0): Boolean {
            val part = parts.getOrNull(next) ?: return (at until words.size).all { words[it] in between }
            if (part.isAny) return (at..minOf(words.size, at + MOST_ANY)).any { says(words, between, it, next + 1) }
            return part.either.any { part.isAt(it, words, at) && says(words, between, at + it.size, next + 1) } ||
                part.isOptional && says(words, between, at, next + 1) ||
                at < words.size && words[at] in between && says(words, between, at + 1, next)
        }
    }

    /** One word of a phrase, or one of several, each the words it is made of. */
    private class Part(said: String) {
        val isOptional = said.startsWith('(')
        val isAny = said.trim('(', ')') == ANY
        val either: List<List<String>> = if (isAny) emptyList() else said.trim('(', ')').split('/').map { it.split('_') }

        fun isAt(one: List<String>, words: List<String>, at: Int): Boolean = at + one.size <= words.size && one.indices.all {
            if (one[it].endsWith('*')) words[at + it].startsWith(one[it].dropLast(1)) else words[at + it] == one[it]
        }
    }

    private val PHRASES = ConcurrentHashMap<String, Phrases>()

    /** Where one part of a sentence ends and the next begins. */
    private val PARTS = Regex("""[,.;:!?…]+|\s+(?:und|and|a|i)\s+""")
    private const val MOST_PARTS = 4

    private const val SHARED = "?"
    private const val ANY = "…"
    private const val LANGUAGE = "LANGUAGE"

    /** How many words `…` stands for at most, and how long a sentence about the assistant is. */
    private const val MOST_ANY = 8
    private const val LONGEST = 120

    /** From how many letters on a slip is looked for, and up to how many one changed letter makes another word: "cats", "chats". */
    private const val SHORT = 4
    private const val LONG = 5
}
