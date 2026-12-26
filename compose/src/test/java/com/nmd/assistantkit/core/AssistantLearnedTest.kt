package com.nmd.assistantkit.core

import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What was learnt once is there the next time - and never what belongs to something else. */
class AssistantLearnedTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val folder: File by lazy { File(temporary.root, "networks") }

    @After
    fun tearDown() = AssistantLearned.keepNothing()

    @Test
    fun aFileHoldsWhatWasLearnt() {
        keep()
        val learnt = learn()
        assertSame("learnt again at once", learnt, learn())

        reopen()
        val read = learn()
        assertEquals(1, files().size)
        assertEquals(learnt.networks.parameters, read.networks.parameters)
        assertSameReading(learnt, read)
        assertSameReading(taught(LESSONS), read)
    }

    @Test
    fun theFileIsUsedInsteadOfLearningAgain() {
        keep()
        learn()
        // Somebody else's numbers under this name: whoever reads the file answers with them.
        val other = taught(LESSONS.reversed())
        val file = files().single()
        AssistantLearned.keepNothing()
        AssistantLearned.keepIn(temporary.newFolder(), 1)
        AssistantLearned.of(LESSONS) { other }
        temporary.root.walk().single { it.isFile && it != file }.copyTo(file, overwrite = true)

        reopen()
        assertSameReading(other, learn())
    }

    @Test
    fun aDamagedFileIsLearntAgain() {
        keep()
        val learnt = learn()
        val file = files().single()
        val whole = file.readBytes()
        val turned = whole.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }

        listOf(ByteArray(0), ByteArray(3), whole.copyOf(whole.size / 2), turned).forEach { damaged ->
            file.writeBytes(damaged)
            reopen()
            assertSameReading(learnt, learn())
            assertArrayEquals("the file was not put right", whole, file.readBytes())
        }
    }

    @Test
    fun anotherCatalogueOrBuildLearnsItsOwn() {
        keep()
        learn()
        val name = files().single().name

        learn(LESSONS.map { it.reversed() })
        keep(build = 2)
        learn()
        assertEquals(3, files().size)

        // The oldest makes room, and what is left over from a write that was cut off is no file.
        keep(build = 3)
        learn()
        assertEquals(3, files().size)
        assertTrue(files().none { it.name.endsWith("unfinished") })
        assertNotEquals(name, files().maxBy { it.lastModified() }.name)
    }

    @Test
    fun withoutAPlaceNothingIsKept() {
        learn()
        assertFalse(folder.exists())
    }

    @Test
    fun aPlaceThatCannotBeWrittenIsNoFailure() {
        val file = temporary.newFile()
        AssistantLearned.keepIn(file, 1)
        assertSameReading(taught(LESSONS), learn())
    }

    private fun keep(build: Long = 1) = AssistantLearned.keepIn(folder, build)

    /** As after the app was closed: nothing in memory, the files still there. */
    private fun reopen() {
        AssistantLearned.keepNothing()
        keep()
    }

    private fun files() = folder.listFiles().orEmpty().toList()

    private fun learn(lessons: List<List<String>> = LESSONS) = AssistantLearned.of(lessons) { taught(lessons) }

    private fun taught(lessons: List<List<String>>) = AssistantLearned(
        networks = AssistantSubwordModel.train(lessons.map { sentences -> sentences.map { it.split(' ') } }),
        meanings = lessons.map { AssistantVectors.of(it.first()) },
        kinds = lessons.map(AssistantAcquaintance::profile),
        places = lessons.map { AssistantKnowledge.placeOf(it.first()) }
    )

    private fun assertSameReading(expected: AssistantLearned, actual: AssistantLearned) {
        LESSONS.flatten().map { it.split(' ') }.forEach { words ->
            assertArrayEquals(expected.networks.probabilities(words), actual.networks.probabilities(words), 0.0)
        }
        listOf(expected.meanings to actual.meanings, expected.kinds to actual.kinds, expected.places to actual.places).forEach { (was, isNow) ->
            assertEquals(was.size, isNow.size)
            was.zip(isNow).forEach { (one, other) -> assertArrayEquals(one, other, 0f) }
        }
    }

    private companion object {
        val LESSONS = listOf(
            listOf("write a note", "note this down", "new note please"),
            listOf("show my notes", "which notes are there", "open the notes"),
            listOf("delete the note", "throw the note away", "the note can go")
        )
    }
}
