package com.nmd.assistantkit

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every "today" and "now" of the library is read from the host's clock (`AssistantHost.clock`).
 *
 * A single `LocalDate.now()` without a clock counts the day in the device's zone again, and a host
 * that keeps its dates in another zone gets two different "todays" in one conversation - only
 * shortly after midnight, which is why no other test would notice.
 */
class AssistantClockSourceTest {

    private val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()

    @Test
    fun `no date or time is read without the host's clock`() {
        val reads = Regex("""\b(LocalDate|LocalTime|LocalDateTime|ZonedDateTime)\.now\(\)""")
        val offenders = sources.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                "${file.name}:${index + 1}".takeIf { reads.containsMatchIn(line) }
            }
        }

        assertTrue("Read the clock through Assistant.clock() or Assistant.today(): $offenders", offenders.isEmpty())
    }
}