package com.nmd.assistantkit.core

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What a word group may contain, and what it may never contain.
 *
 * **Why this exists.** A group's words are multiplied by every subject of every capability that
 * asks for the group, so one loose entry does not cost one wrong match - it costs a column of
 * them. Twice now an entry looked harmless in the list and was not: "take me to" in the English
 * `OPEN` group is the single word "take" by the time it is matched, and taking leave is a
 * different thing entirely; "view" in the English `SHOW` group is half the noun "week view". Both
 * were found by a failing corpus, one sentence at a time, after the fact.
 *
 * The rule the two cases share: **a multi-word entry collapses to whatever is left once the filler
 * words are gone**, and that leftover then acts as a bare verb. So it has to be checked as one.
 */
class AssistantWordGroupTest {

    /**
     * No group word means something in another group.
     *
     * "Kopieren" and "erstellen" are different intents on purpose (a booking that is copied is not
     * one that is created). If a word of one turned up in the other, the assistant would be
     * guessing between two capabilities that each have a perfectly clear word of their own.
     */
    @Test
    fun `no word belongs to two groups`() {
        val clashes = mutableListOf<String>()

        LANGUAGES.forEach { language ->
            val owners = mutableMapOf<String, MutableSet<String>>()

            groups(language).forEach { (group, words) ->
                words.forEach { word -> owners.getOrPut(word) { mutableSetOf() } += group.name }
            }

            owners.filterValues { it.size > 1 }.forEach { (word, names) ->
                clashes += language + ": \"" + word + "\" -> " + names.sorted().joinToString(", ")
            }
        }

        assertTrue("A word claimed by two groups:\n" + clashes.joinToString("\n"), clashes.isEmpty())
    }

    /**
     * A multi-word entry must not collapse into another group's word.
     *
     * This is the check the two known mistakes would have failed. "take me to" keeps only "take",
     * which belongs to `TAKE`; the group therefore promises `OPEN` and delivers `TAKE`. An entry
     * that collapses to a word of its **own** group is merely redundant and allowed - it is the
     * crossing over that does the damage.
     */
    @Test
    fun `no entry collapses into another group`() {
        val collapses = mutableListOf<String>()

        LANGUAGES.forEach { language ->
            val all = groups(language)
            val stopWords = AssistantVocabulary.stopWords(stopWordsOf(language), language)

            all.forEach { (group, words) ->
                words.filter { ' ' in it }.forEach { entry ->
                    val left = entry.split(" ").filterNot { it.isBlank() || it in stopWords }
                    if (left.size != 1) return@forEach

                    val owner = all.filterKeys { it != group }
                        .filterValues { left.single() in it }
                        .keys

                    if (owner.isNotEmpty()) {
                        collapses += language + ": \"" + entry + "\" (" + group.name +
                                ") is \"" + left.single() + "\", which belongs to " +
                                owner.joinToString(", ") { it.name }
                    }
                }
            }
        }

        assertTrue(
            "Entries that turn into another group's word:\n" + collapses.joinToString("\n"),
            collapses.isEmpty()
        )
    }

    /** Every language the module ships words for carries the groups a command is given in. */
    @Test
    fun `every language can say create show and open`() {
        val missing = LANGUAGES.filterNot { language ->
            val groups = groups(language).keys
            AssistantWordGroup.CREATE in groups &&
                    AssistantWordGroup.SHOW in groups &&
                    AssistantWordGroup.OPEN in groups
        }

        assertTrue("Languages without the basic verbs: " + missing.joinToString(), missing.isEmpty())
    }

    // ------------------------------------------------------------------- reading the groups

    /**
     * The groups of one language, read back through the one public door.
     *
     * [AssistantVocabulary.keywords] expands a keyword into every synonym of the group it belongs
     * to, so handing it a single word gives that word's whole family back. That keeps the test off
     * the private map and on the behaviour the index actually gets.
     */
    private fun groups(language: String): Map<AssistantWordGroup, Set<String>> =
        AssistantWordGroup.entries.associateWith { group ->
            AssistantVocabulary.keywords(
                text = PROBE,
                language = language,
                subjects = listOf(PROBE),
                verbs = setOf(group)
            ).mapNotNull { it.removePrefix(PROBE).trim().takeIf(String::isNotBlank) }.toSet()
        }.filterValues { it.isNotEmpty() }

    /** The module's own stop words, read from the resource the app reads. */
    private fun stopWordsOf(language: String): String {
        val defaults = File(STRINGS).readText(Charsets.UTF_8)
        val overlay = File(STRINGS.replace("/values/", "/values-$language/"))
        val text = if (language != "de" && overlay.exists()) {
            overlay.readText(Charsets.UTF_8)
        } else {
            defaults
        }

        return ENTRY.find(text)?.groupValues?.get(1) ?: error("No stop words for $language")
    }

    @Test
    fun `synonym variants repeat no condition, and keywords of stop words alone all stay`() {
        val variants = AssistantVocabulary.keywords(
            text = "trage urlaub ein", language = "de", subjects = listOf("urlaub"),
            verbs = setOf(AssistantWordGroup.CREATE), stopWords = setOf("ein")
        ).map { AssistantEngine.tokenize(it).filterNot { word -> word == "ein" }.sorted() }
        assertTrue("a condition repeats", variants.distinct() == variants)

        val verbs = AssistantVocabulary.keywords(
            text = "kopieren,duplizieren", language = "de", stopWords = setOf("kopieren", "duplizieren")
        )
        assertTrue("$verbs", "kopieren" in verbs && "duplizieren" in verbs)

        val written = AssistantVocabulary.keywords(
            text = "was liegt auf,was liegt im", language = "de", stopWords = setOf("was", "auf", "im")
        )
        assertTrue("$written", "was liegt auf" in written && "was liegt im" in written)
    }

    private companion object {

        val LANGUAGES = listOf("de", "en", "pl", "cs")

        /** A subject no catalogue has, so that only the verbs come back. */
        const val PROBE = "zzsubject"

        const val STRINGS = "src/main/res/values/strings.xml"

        val ENTRY = Regex("""<string name="assistant_stop_words">(.*?)</string>""")
    }
}