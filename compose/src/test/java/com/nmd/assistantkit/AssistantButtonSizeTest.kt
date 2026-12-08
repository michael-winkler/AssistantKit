package com.nmd.assistantkit

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every button of the library takes the height its host hands over.
 *
 * The library cannot use a host's own buttons, so it draws Material ones - and Material's 40 dp
 * stands visibly smaller than the buttons of most apps. `AssistantButtonHeight` reads
 * `AssistantStyle.buttonHeight`; a `Button(` or `OutlinedButton(` that does not take it ignores
 * what the host asked for.
 */
class AssistantButtonSizeTest {

    private fun bracket(text: String, open: Int): String {
        var depth = 0
        var end = open
        while (end < text.length) {
            when (text[end]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return text.substring(open, end + 1)
            }
            end++
        }
        return text.substring(open)
    }

    @Test
    fun everyButtonTakesTheHostsHeight() {
        val call = Regex("""(?<![\w.])(OutlinedButton|Button)\(""")
        val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()
        assertTrue("sources found: ${sources.size}", sources.size > 20)
        val short = sources.flatMap { file ->
            val text = file.readText()
            call.findAll(text)
                .filterNot { "AssistantButtonHeight" in bracket(text, it.range.last) }
                .map { "${file.name}:${text.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }
                .toList()
        }
        assertTrue("take AssistantButtonHeight: $short", short.isEmpty())
    }
}