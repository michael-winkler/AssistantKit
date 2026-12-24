package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Turns what stands behind a German "dass" into the sentence somebody would write: "ich später
 * komme" - "ich komme später", "der Zug Verspätung hat" - "der Zug hat Verspätung", "ich dich
 * morgen anrufe" - "ich rufe dich morgen an".
 *
 * Only where it is plain which word is the verb. Anything else is left as it was said: a message in
 * a strange order is still the person's own words, a wrong one would not be.
 */
internal object AssistantClause {

    fun asSaid(clause: String, today: LocalDate): String {
        // "..., wenn ich fertig bin" stays behind it.
        val end = clause.indexOf(',').takeIf { it > 0 } ?: clause.length
        val words = clause.take(end).trim().split(' ').filter { it.isNotBlank() }
        val subject = opening(words, today) ?: return clause
        if (words.size <= subject) return clause
        val verb = words.last().trimEnd('.', '!', '?')
        val mark = words.last().drop(verb.length)
        if (!isFinite(verb.lowercase(), words[0].lowercase(), subject)) return clause
        val (stem, particle) = apart(verb)
        val said = words.take(subject) + stem + words.subList(subject, words.lastIndex) + listOfNotNull(particle)
        return said.joinToString(" ") + mark + clause.drop(end)
    }

    /**
     * A German sentence whose day was taken off its front, put right again: "kommt der Schornsteinfeger" -
     * "Der Schornsteinfeger kommt", "ist Elternabend" - "Elternabend".
     */
    fun withoutDay(clause: String): String {
        val words = clause.trim().split(' ').filter { it.isNotBlank() }
        val verb = words.first()
        if (words.size < 2 || verb.first().isUpperCase() || !isFinite(verb, "", 0)) return clause
        val behind = words.drop(1)
        val subject = if (behind[0].lowercase() in SPEAKERS) 1 else {
            val noun = behind.indexOfFirst { it.first().isUpperCase() }.takeIf { it in 0..MOST_DAY && (it == 0 || behind[0].lowercase() in ARTICLES) } ?: return clause
            noun + 1
        }
        if (subject == behind.size && verb in BEING) return behind.joinToString(" ")
        return (behind.take(subject) + verb + behind.drop(subject)).joinToString(" ")
    }

    /**
     * What somebody says they do, the way it is written down: "ich hole Lisa ab", "hole ich Lisa ab" - "Lisa
     * abholen", "gehen wir ins Kino" - "Kino". `null` for anything else, and where the verb says nothing by
     * itself: "ich habe", "wir müssen".
     */
    fun asTask(words: List<String>): String? {
        if (words.size < 3) return null
        val at = (0..1).firstOrNull { words[it].lowercase() in DOERS } ?: return null
        val doer = words[at].lowercase()
        val verb = words[1 - at].lowercase()
        if (verb.length < SHORTEST + 1 || verb in HELPING || !isFinite(verb, doer, 1)) return null
        val behind = words.drop(2).let { if (it.size > 1 && it[0].lowercase() in ONESELF) it.drop(1) else it }
        val particle = behind.last().lowercase().takeIf { behind.size > 1 && it in PARTICLES }
        val rest = (if (particle != null) behind.dropLast(1) else behind).toMutableList()
        val infinitive = particle.orEmpty() + if (doer == "wir") verb else AssistantContents.toInfinitive(verb)
        if (rest.size > 1 && rest[0].lowercase() in ARTICLES) rest.removeAt(0)
        // "Zum Friseur gehen" is the hairdresser, "nach Rom fliegen" says more than where.
        if (infinitive in GOING && rest.size > 1 && rest[0].lowercase() in THERE) return rest.drop(1).joinToString(" ")
        return (rest + infinitive).joinToString(" ")
    }

    private val DOERS = setOf("ich", "wir")
    private val ONESELF = setOf("mich", "mir", "uns")
    private val GOING = setOf("gehen", "müssen")
    private val THERE = setOf("zum", "zur", "ins", "beim")
    private val BEING = setOf("ist", "sind", "wird", "gibt")

    /** How many words stand before the verb: the one it is about, or the day it begins with. */
    private fun opening(words: List<String>, today: LocalDate): Int? {
        val first = words.firstOrNull()?.lowercase() ?: return null
        (minOf(MOST_DAY, words.size) downTo 1).firstOrNull { AssistantWhen.isWhen(words.take(it).joinToString(" "), today) }?.let { return it }
        return when {
            // "das Auto" - and "das" alone.
            first in ARTICLES && words.getOrNull(1)?.first()?.isUpperCase() == true -> 2
            first in SPEAKERS -> 1
            first in ARTICLES -> (words.indexOfFirst { it.first().isUpperCase() }.takeIf { it in 1..MOST_DAY } ?: return null) + 1
            words[0].first().isUpperCase() -> if (words.getOrNull(1) == "und" && words.size > 3) 3 else 1
            else -> null
        }
    }

    /** Whether [verb] is one that agrees with who it is about: "ich komme", "er kommt", "wir kommen". */
    private fun isFinite(verb: String, first: String, subject: Int): Boolean = verb in HELPING || when {
        subject == 1 && first == "ich" -> verb.endsWith("e")
        subject == 1 && first == "du" -> verb.endsWith("st")
        subject == 1 && first == "wir" -> verb.endsWith("n")
        else -> verb.endsWith("t") || verb.endsWith("en")
    }

    /** "anrufe" - "rufe" and "an". */
    private fun apart(verb: String): Pair<String, String?> {
        val particle = PARTICLES.firstOrNull { verb.startsWith(it) && verb.length - it.length >= SHORTEST } ?: return verb to null
        if (WHOLE.any(verb::startsWith)) return verb to null
        return verb.drop(particle.length) to particle
    }

    private const val MOST_DAY = 4
    private const val SHORTEST = 3
    private val SPEAKERS = "ich du er sie es wir ihr man das alles jemand niemand".split(' ').toSet()
    private val ARTICLES = "der die das den mein meine unser unsere dein deine euer eure sein seine ihre ein eine kein keine".split(' ').toSet()
    private val HELPING = ("bin bist ist sind seid war waren hab habe hast hat habt haben hatte hatten kann kannst koennen können konnte muss musst " +
        "müssen musste will willst wollen wollte soll sollst sollen darf dürfen werde wird werden wurde wurden würde mag möchte möchten")
        .split(' ').toSet()

    /** What a verb leaves at the end of the sentence, the longer first. */
    private val PARTICLES = ("vorbei zurück zusammen weiter runter rüber rein raus rauf nach fest heim mit vor aus auf ein her hin los weg an ab zu")
        .split(' ')

    /** Verbs that only begin like it. */
    private val WHOLE = "antwort arbeit abonn absolv ankre angel einig zuck zupf zünd züchte hink herrsch heimat festig vorder losse".split(' ')
}
