package com.nmd.assistantkit

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The library is the frame and the logic of the assistant - and nothing of an app.
 *
 * Every app brings its own skills, texts and icons through `AssistantHost`. A text, an icon or a
 * subject of one app parked in the library would travel into every other app, and these checks
 * keep that from happening.
 */
class AssistantNeutralityTest {

    private val main = File("src/main")
    private val sources = File(main, "java").walk().filter { it.extension == "kt" }.toList()
    private val strings = File(main, "res").walk().filter { it.name == "strings.xml" }.toList()

    private fun File.text() = readText().replace("\r", "")

    /** The code of a file without its comments - only what runs or is shown. */
    private fun File.code(): List<Pair<Int, String>> = text().split("\n").mapIndexedNotNull { i, line ->
        val trimmed = line.trimStart()
        if (trimmed.startsWith("*") || trimmed.startsWith("//") || trimmed.startsWith("/*")) null
        else i + 1 to line.substringBefore("//")
    }

    @Test
    fun theSourcesAreFound() {
        assertTrue(sources.size > 30)
        assertTrue(strings.size == 4)
    }

    /**
     * Every text of the module is one the module says itself. A text only an app uses belongs in
     * that app's resources - parked here, it travels into every other app.
     */
    @Test
    fun everyTextIsSaidByTheModuleItself() {
        val names = Regex("""<(?:string|plurals|string-array) name="([a-z0-9_]+)"""")
            .findAll(File(main, "res/values/strings.xml").text()).map { it.groupValues[1] }.toList()
        val users = sources.map { it.text() } +
            File(main, "res").walk().filter { it.extension == "xml" && !it.path.contains("values") }
                .map { it.text() }
        val unused = names.filter { name ->
            val use = Regex("""\b(?:string|plurals|array)\.$name\b|@string/$name\b""")
            users.none { use.containsMatchIn(it) }
        }
        assertTrue("texts the module does not use - they belong to an app: $unused", unused.isEmpty())
    }

    /**
     * The module draws only the icons the conversation needs (help, search, greeting, a face, a heart), those of the
     * answers it gives by itself (the time, a day, a sum, a measure, a coin) and neutral ones for its previews. What a
     * subject of an app looks like, the app hands in.
     */
    @Test
    fun theModuleKeepsOnlyTheConversationsOwnIcons() {
        val made = Regex("""AssistantIcon\("([^"]+)"""")
        val found = sources.flatMap { file ->
            made.findAll(file.text()).map { file.name to it.groupValues[1] }.toList()
        }
        val wrong = found.filterNot { (file, key) ->
            (file == "AssistantSkill.kt" && key in setOf("HELP", "SEARCH", "GREETING", "FACE", "HEART", "FACT_TIME", "FACT_DAY", "FACT_SUM", "FACT_MEASURE", "FACT_CHANCE")) ||
                (file == "AssistantPreviewIcons.kt" && key.startsWith("preview_"))
        }
        assertTrue("icons of an app in the module: $wrong", wrong.isEmpty())
        assertTrue("the module's own icons are not found", found.size >= 3)
    }

    /**
     * No subject of one of the apps in anything the module shows or matches - not in its texts,
     * not in a string of its code, not in a preview. Comments may still tell why a rule exists.
     */
    @Test
    fun noSubjectOfAnAppInTheModule() {
        val literal = Regex("\"([^\"]*)\"")
        val found = sources.flatMap { file ->
            file.code().flatMap { (line, code) ->
                literal.findAll(code).map { it.groupValues[1] }
                    .filter { text -> SUBJECTS.any { it in text.lowercase() } }
                    .map { "${file.name}:$line \"$it\"" }.toList()
            }
        } + strings.flatMap { file ->
            Regex("""name="(\w+)"[^>]*>(.*?)</""", RegexOption.DOT_MATCHES_ALL)
                .findAll(file.text())
                .filter { m -> SUBJECTS.any { it in m.groupValues[2].lowercase() } }
                .map { "${file.parentFile?.name}/${it.groupValues[1]}" }.toList()
        }
        assertTrue("subjects of an app in the module: $found", found.isEmpty())
    }

    private companion object {
        /** Typical subjects of host apps - each belongs to an app, never to the library. */
        val SUBJECTS = listOf(
            "arbeitszeit", "urlaub", "krank", "reisekost", "führerschein", "fuehrerschein",
            "lohn", "azubi", "feiertag", "palette", "lagerplatz", "regal", "reifen", "ticket",
            "wartung", "störung", "stoerung", "mitarbeiter", "kostenstelle", "kostenträger"
        )
    }
}