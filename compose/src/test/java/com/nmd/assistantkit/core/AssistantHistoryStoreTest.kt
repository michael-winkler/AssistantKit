package com.nmd.assistantkit.core

import android.app.Application
import android.content.Context
import com.nmd.assistantkit.R
import com.nmd.assistantkit.flow.AssistantSummaryRow
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChip
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantRole
import com.nmd.assistantkit.ui.models.AssistantTone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What is kept of a conversation, for how long, and how it is found again. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AssistantHistoryStoreTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val store = AssistantHistoryStore(context)

    @After
    fun tearDown() = closeDatabase()

    @Test
    fun anAnswerComesBackWithWhatItShowed() {
        val detail = AssistantDetail(
            title = text("Notizen"),
            subtitle = text("Heute fällig"),
            groups = listOf(
                AssistantDetailGroup(
                    heading = text("Privat"),
                    rows = listOf(
                        AssistantDetailRow(text("Einkaufen"), text("18:00"), text("Milch"), link = "tel:1"),
                        AssistantDetailRow(text("Wäsche"), text("19:00"))
                    )
                )
            )
        )
        val answer = said(AssistantRole.BOT, "Diese Notizen sind heute fällig:").copy(
            tone = AssistantTone.ANSWER,
            icon = AssistantIcon.entries.first(),
            divider = text("Termin abgebrochen"),
            bullets = listOf(text("eins"), text("zwei")),
            highlight = AssistantHighlight(text("2"), text("Notizen"), subtitle = text("heute"), isComplete = true),
            preview = detail,
            summary = listOf(AssistantSummaryRow(text("Titel"), text("Zahnarzt"))),
            summaryTitle = text("Termin"),
            announces = text("Termin eintragen"),
            isSettled = true
        )
        beside { store.keep(talk(1, said(AssistantRole.USER, "Welche Notizen sind heute fällig"), answer)) }

        // The app is closed and started again.
        closeDatabase()
        assertEquals(answer.copy(id = 1), beside { AssistantHistoryStore(context).newest(1).single().lines.last() })
    }

    /** There is nothing to choose in a record - and what there was to choose from is still worth reading. */
    @Test
    fun whatCouldBeChosenIsKeptAsWords() {
        fun chip(label: String, description: String?) =
            AssistantChip(label, text(label), AssistantChipAction.StartSkill(label), description = description?.let(::text))
        val asked = said(AssistantRole.BOT, "Welches davon?").copy(
            chips = listOf(chip("Notiz anlegen", "Schreibt etwas auf"), chip("Eine Frage", ""), chip("Abbrechen", null))
        )
        beside { store.keep(talk(1, said(AssistantRole.USER, "Notizen"), asked)) }
        val kept = beside { store.newest(1, query = "schreibt").single().lines.last() }
        assertEquals(listOf("Notiz anlegen: Schreibt etwas auf", "Eine Frage").map(::text), kept.bullets)
        assertTrue(kept.chips.isEmpty())
    }

    /** A resource is another sentence in the next build; what was read stays what it was. */
    @Test
    fun theWordsAreKeptAndNotTheResource() {
        val title = UiText.StringResource(R.string.assistant_history_title)
        beside { store.keep(talk(1, AssistantMessage(0, AssistantRole.USER, title))) }

        val kept = beside { store.newest(1).single() }
        assertEquals(text(context.getString(R.string.assistant_history_title)), kept.title)
        assertNull("a tapped suggestion is no sentence to ask again", kept.question)
    }

    @Test
    fun nothingFallsOffTheEnd() {
        beside {
            (1L..500L).forEach { store.keep(talk(it, said(AssistantRole.USER, "Wie viele Notizen habe ich"))) }
        }
        assertEquals(500, beside { store.count() })
        assertEquals((500L downTo 451L).toList(), beside { store.newest(50).map { it.id } })
        assertEquals(1L, beside { store.newest(1_000).last().id })
    }

    /** What habits are told from: how a conversation began, and nothing that was tapped or is long ago. */
    @Test
    fun whatWasAskedLatelyIsFound() {
        beside {
            store.keep(talk(10, said(AssistantRole.USER, "Zeig mir den Kalender")).copy(icon = AssistantIcon.entries.first(), topicId = "calendar"))
            store.keep(talk(20, said(AssistantRole.USER, "Notizen")).copy(isTyped = false))
            store.keep(talk(30, said(AssistantRole.USER, "Wer hat heute Geburtstag"), said(AssistantRole.BOT, "Lena")))
        }
        val begun = beside { store.begun(since = 10) }
        assertEquals(listOf("Wer hat heute Geburtstag", "Zeig mir den Kalender"), begun.map { it.question })
        assertEquals(listOf(null, "calendar"), begun.map { it.topicId })
        assertEquals(AssistantIcon.entries.first(), begun.last().icon)
        assertEquals(1, beside { store.begun(since = 11) }.size)
    }

    /** What is said next is added; the name stays, and the conversation is the newest again. */
    @Test
    fun aConversationIsCarriedOn() {
        val first = said(AssistantRole.USER, "Zeig mir den Kalender")
        beside {
            store.keep(talk(1, first).copy(topicId = "calendar"))
            store.keep(talk(2, said(AssistantRole.USER, "Etwas anderes")))
            val opened = store.newest(2).last()
            store.keep(
                opened.copy(
                    title = text("not this"),
                    lines = opened.lines + said(AssistantRole.USER, "Und die Notizen") + said(AssistantRole.BOT, "Zwölf"),
                    topicId = "notes",
                    changedAt = 3
                )
            )
        }
        val kept = beside { store.newest(5) }
        assertEquals(listOf(1L, 2L), kept.map { it.id })
        assertEquals("Zeig mir den Kalender", kept.first().question)
        assertEquals("notes", kept.first().topicId)
        assertEquals(
            listOf("Zeig mir den Kalender", "Und die Notizen", "Zwölf").map(::text),
            kept.first().lines.map { it.text }
        )
    }

    @Test
    fun itIsFoundByAWordHoweverItIsSpelled() {
        beside {
            store.keep(talk(1, said(AssistantRole.USER, "Wie viele Überstunden habe ich?"), said(AssistantRole.BOT, "-2h 15min")))
            store.keep(talk(2, said(AssistantRole.USER, "Kde je moje výplatní páska"), said(AssistantRole.BOT, "100 % hotovo")))
            store.keep(
                talk(
                    3, said(AssistantRole.USER, "Welche Notizen habe ich"),
                    said(AssistantRole.BOT, "Diese:").copy(
                        preview = AssistantDetail(
                            text("Notizen"),
                            groups = listOf(AssistantDetailGroup(rows = listOf(AssistantDetailRow(text("Zahnarzt"), text("10:00")))))
                        )
                    )
                )
            )
        }
        fun found(query: String) = beside { store.newest(10, query = query).map { it.id } }
        assertEquals(listOf(1L), found("ueberstunden"))
        assertEquals(listOf(1L), found("Überst"))
        assertEquals(listOf(2L), found("vyplatni"))
        assertEquals("what the answer showed is searched as well", listOf(3L), found("zahnarzt"))
        assertEquals(emptyList<Long>(), found("Urlaub"))
        assertEquals(3, found(" ").size)
    }

    @Test
    fun theOneOnScreenIsLeftOut() {
        beside { (1L..3L).forEach { store.keep(talk(it, said(AssistantRole.USER, "Hallo $it"))) } }

        assertEquals(listOf(3L, 1L), beside { store.newest(10, except = 2).map { it.id } })
        assertEquals(2, beside { store.count(except = 2) })
        beside { store.clear(except = 2) }
        assertEquals(listOf(2L), beside { store.newest(10).map { it.id } })
        beside { store.remove(2) }
        assertEquals(0, beside { store.count() })
    }

    /** An answer of thousands of rows must not make the others unreadable. */
    @Test
    fun aHugeAnswerDoesNotTakeTheOthersWithIt() {
        val rows = List(5_000) { AssistantDetailRow(text("Zeile $it"), text("x".repeat(10_000))) }
        beside {
            store.keep(talk(1, said(AssistantRole.USER, "Hallo")))
            store.keep(
                talk(
                    2, said(AssistantRole.USER, "y".repeat(3_000_000)),
                    said(AssistantRole.BOT, "Alle:").copy(
                        preview = AssistantDetail(text("Alle"), groups = listOf(AssistantDetailGroup(rows = rows)))
                    )
                )
            )
        }
        assertEquals(listOf(2L, 1L), beside { store.newest(10).map { it.id } })
    }

    @Test
    fun nothingIsKeptOfAGreetingAlone() {
        beside { store.keep(talk(1, said(AssistantRole.BOT, "Hallo"))) }
        assertTrue(beside { store.newest(1).isEmpty() })
    }

    @Test
    fun whatWasLearntBeforeIsBroughtAlong() {
        context.getSharedPreferences("assistant_lessons", Context.MODE_PRIVATE).edit().putString(
            "lessons",
            """[{"sentence":"Neu eintragen","skill":"b","sure":true,"words":"neu eintragen"},""" +
                """{"sentence":"Alt eintragen","skill":"a","sure":false,"words":"alt eintragen"}]"""
        ).commit()

        val known = beside { AssistantLessonStore(context).read().toList() }
        assertEquals(listOf("b" to true, "a" to false), known.map { it.skillId to it.isSure })
        assertEquals(listOf("neu", "eintragen"), known.first().words)

        // Said again it means something else: one lesson for the same words, and the newest.
        val again = AssistantLesson("Alt eintragen", "c", true, listOf("alt", "eintragen"))
        beside { AssistantLessonStore(context).keep(again) }
        assertEquals(listOf("c", "b"), beside { AssistantLessonStore(context).read().toList().map { it.skillId } })

        beside { AssistantLessonStore(context).clear() }
        assertTrue(beside { AssistantLessonStore(context).read().toList().isEmpty() })
    }

    private fun text(value: String) = UiText.DynamicString(value)
    private fun said(role: AssistantRole, words: String) = AssistantMessage(0, role, text(words))
    private fun talk(id: Long, vararg lines: AssistantMessage) =
        AssistantConversation(id = id, title = lines.first().text, lines = lines.toList())

    /** Room refuses the main thread, which is where a test runs. */
    private fun <T> beside(work: () -> T): T {
        var result: Result<T>? = null
        Thread { result = runCatching(work) }.apply { start() }.join()
        return result!!.getOrThrow()
    }

    private fun closeDatabase() {
        val opened = AssistantDatabase::class.java.getDeclaredField("opened").apply { isAccessible = true }
        (opened.get(null) as Pair<*, *>?)?.let { (it.second as AssistantDatabase).close() }
        opened.set(null, null)
    }
}
