package com.nmd.assistantkit.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every text field of the assistant carries `noAutofill()` - the module's own copy, see
 * `AssistantNoAutofill.kt`. A field without it would let the system offer saved passwords and
 * addresses in a chat input.
 */
class AssistantNoAutofillSourceTest {

    private val textField = Regex(
        """(?<![\w.])(BasicTextField|BasicSecureTextField|SecureTextField|OutlinedSecureTextField|TextField|OutlinedTextField)\("""
    )

    private val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()

    @Test
    fun theSourcesAreFound() {
        assertTrue(sources.size > 10)
    }

    @Test
    fun everyTextFieldCarriesNoAutofill() {
        val missing = sources.flatMap { file ->
            val text = file.readText()
            textField.findAll(text).filter { call ->
                var depth = 0
                var end = call.range.last
                while (end < text.length) {
                    when (text[end]) {
                        '(' -> depth++
                        ')' -> if (--depth == 0) break
                    }
                    end++
                }
                "noAutofill()" !in text.substring(call.range.first, end)
            }.map { "${file.name}:${text.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }.toList()
        }
        assertTrue("text fields without noAutofill(): $missing", missing.isEmpty())
    }
}