package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Whatever is sent, something comes back. A heart on its own ended the app: its second sign is no letter and no mark
 * of its own, and what was left of it had no first letter.
 */
class AssistantOddInputTest {

    private val today = LocalDate.of(2026, 3, 11)

    private val odd = listOf(
        "", " ", "\n", ".", "?", "!!!", "...", "-", "–", "\"", "\"\"", "«»", "()", ":", ":)", ":-(", ";", ",", "'", "’", "%", "€", "$", "#", "@", "&", "*", "/", "\\", "|", "+", "=", "°", "′", "½", "²",
        "❤️", "❤", "👍", "👍🏽", "👎", "😂😂😂", "🖕", "👨‍👩‍👧", "🇩🇪", "1️⃣", "5️⃣ 🍎", "👍 danke", "ok 👌", "🎂 Oma 3.5.", "\u200B", "\uFE0F", "\u0301", "a\u0301", "\u202E", "\uD83D", "\uDC4D",
        "0", "00", "-1", "1/0", "0 : 0", "5 ÷ 0", "99999999999999999999", "1e9", "3.3.3.3", "31.2.", "32.13.2026", "25:61", "24:00 Uhr", "0 %", "5 % von", "die Hälfte von", "half of",
        "привет", "你好", "مرحبا", "שלום", "ñandú", "Ω", "ﬁ", "ⅷ", "a", "A.", "x x x x x x x x x x", "und", "und und und", "nein ja nein", "z".repeat(3000), "und morgen ".repeat(300), "1 2 3 4 5 6 7 8 9 ".repeat(40)
    )

    @Test
    fun whateverIsSentSomethingComesBack() = listOf("de", "en", "pl", "cs").forEach { language ->
        val index = CorpusCatalog.index(language)
        val failed = odd.mapNotNull { said ->
            runCatching {
                AssistantEngine.smallTalk(said, index)
                AssistantFacts.of(said, index, today)
                AssistantItself.of(said, index)
                AssistantReferences.undoes(said)
                AssistantContents.text(said, today = today)
                AssistantDates.day(said, today)
                AssistantTimes.time(said)
                AssistantDialogue.interpret(AssistantContext(), said, index, today)
            }.exceptionOrNull()?.let { "«${said.take(30)}» $it" }
        }
        assertEquals(language, emptyList<String>(), failed)
    }
}
