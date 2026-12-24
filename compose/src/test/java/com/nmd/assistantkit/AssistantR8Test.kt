package com.nmd.assistantkit

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The library survives R8 with the rules it ships, and no host has to add one.
 *
 * R8 renames and removes whatever nobody reaches by a direct reference. Code that finds a class, a
 * member or a resource by its **name** breaks in a host's release build only - never in a debug
 * build, never in a test. `compose/consumer-rules.pro` keeps nothing today because nothing here
 * works that way; this check keeps it so, or makes the author write the rule along with the code.
 */
class AssistantR8Test {

    private val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()

    private val byName = Regex(
        """Class\.forName|\.getDeclared(Constructor|Field|Method)s?\(|\.get(Method|Field|Constructor)s?\(""" +
            """|ServiceLoader|\.newInstance\(|::class\.qualifiedName|::class\.java\.name\b|javaClass\.name\b|\bsimpleName\b""" +
            """|\bgetIdentifier\(|kotlin\.reflect\.full|@Serializable\b|Gson\b|Moshi\b"""
    )

    @Test
    fun theSourcesAreFound() {
        assertTrue("sources found: ${sources.size}", sources.size > 20)
    }

    @Test
    fun nothingIsReachedByItsName() {
        val found = sources.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                val code = line.trimStart()
                if (code.startsWith("*") || code.startsWith("//")) null
                else if (byName.containsMatchIn(line.substringBefore("//"))) "${file.name}:${i + 1}" else null
            }
        }
        assertTrue(
            "reached by name - add the keep rule to compose/consumer-rules.pro and an exception here: $found",
            found.isEmpty()
        )
    }

    @Test
    fun theRulesShipWithTheLibrary() {
        val build = File("build.gradle.kts").readText()
        assertTrue("consumerProguardFiles(\"consumer-rules.pro\") in compose/build.gradle.kts",
            "consumerProguardFiles(\"consumer-rules.pro\")" in build)
        assertTrue("compose/consumer-rules.pro exists", File("consumer-rules.pro").isFile)
    }
}