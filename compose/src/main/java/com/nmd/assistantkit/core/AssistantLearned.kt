package com.nmd.assistantkit.core

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.CRC32

/**
 * What was learnt from a catalogue: the networks that tell its skills apart, the meaning of
 * each skill as one vector ([AssistantVectors]), what each skill is for and where it stands ([AssistantAcquaintance]).
 */
internal class AssistantLearned(
    val networks: AssistantSubwordModel,
    val meanings: List<FloatArray>,
    val kinds: List<FloatArray>,
    val places: List<FloatArray>
) {

    private fun toBytes(): ByteArray {
        val rows = listOf(meanings, kinds, places)
        val size = (1 + 2 * rows.size) * Int.SIZE_BYTES + networks.bytes + rows.flatten().sumOf { it.size } * Float.SIZE_BYTES
        val buffer = ByteBuffer.allocate(size + Long.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(MAGIC)
        networks.write(buffer)
        rows.forEach { of ->
            buffer.putInt(of.size).putInt(of.firstOrNull()?.size ?: 0)
            of.forEach(buffer::putAll)
        }
        buffer.putLong(checksum(buffer.array(), size))
        return buffer.array()
    }

    /**
     * What was learnt, kept from one opening of the assistant to the next.
     *
     * **Why.** The networks learn from the catalogue's own sentences, on the device - seconds of
     * work on every core, and the same numbers come out every time. It was done again at every
     * opening of the screen, and a sentence said right away had to wait for the end of it. Now a
     * catalogue is learnt once: afterwards the numbers are taken from memory, or from a file in
     * the app's cache.
     *
     * **Never the wrong ones.** They are filed under a fingerprint of everything they hang on:
     * every sentence of the catalogue, in its order, and the build of the app - the library that
     * learns comes with it. Another language, another catalogue or an update, and there is nothing
     * under that name; then they are learnt as before. The same goes for a file that is damaged,
     * or that the system took away to make room.
     *
     * **Nothing about the person.** What goes in is what the host wrote into its catalogue. What
     * was typed is neither learnt here nor written down.
     *
     * Without a place to keep them ([keepIn]) - a test, a host that reads sentences without the
     * screen - nothing is kept and nothing is written.
     */
    companion object {

        private class Place(val folder: File, val build: Long)

        @Volatile
        private var place: Place? = null

        /** What was used last. One catalogue at a time: it is several megabytes. */
        private var last: Pair<String, AssistantLearned>? = null

        /**
         * Keeps what is learnt in [folder] from now on.
         *
         * @param build changes with every update of the app.
         */
        fun keepIn(folder: File, build: Long) {
            place = Place(folder, build)
        }

        /** Keeps nothing any more, and forgets what is in memory. */
        @Synchronized
        fun keepNothing() {
            place = null
            last = null
        }

        /**
         * What [learn] makes of these [sentences], class by class: known already, or learnt now.
         *
         * One at a time: a screen opened again while the first one still learns waits for the rest
         * of it, instead of starting the same work beside it.
         */
        fun of(sentences: List<List<String>>, learn: () -> AssistantLearned): AssistantLearned {
            val place = place ?: return learn()
            val name = fingerprint(sentences, place.build)
            return synchronized(this) {
                last?.takeIf { it.first == name }?.second
                    ?: (read(place, name) ?: learn().also { write(place, name, it) }).also { last = name to it }
            }
        }

        private fun read(place: Place, name: String): AssistantLearned? = try {
            File(place.folder, name).takeIf { it.isFile }?.let { file ->
                // The files used last are the ones that stay - see [write].
                read(file.readBytes())?.also { file.setLastModified(System.currentTimeMillis()) }
            }
        } catch (_: IOException) {
            null
        }

        private fun read(bytes: ByteArray): AssistantLearned? {
            val end = bytes.size - Long.SIZE_BYTES
            if (end < Int.SIZE_BYTES) return null
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (buffer.getLong(end) != checksum(bytes, end) || buffer.int != MAGIC) return null
            val networks = AssistantSubwordModel.read(buffer) ?: return null
            val meanings = rows(buffer, behind = 4 * Int.SIZE_BYTES + Long.SIZE_BYTES) ?: return null
            val kinds = rows(buffer, behind = 2 * Int.SIZE_BYTES + Long.SIZE_BYTES) ?: return null
            val places = rows(buffer, behind = Long.SIZE_BYTES)?.takeIf { buffer.remaining() == Long.SIZE_BYTES } ?: return null
            return AssistantLearned(networks, meanings, kinds, places)
        }

        /** Rows of one width, or `null` where the buffer does not hold them and [behind] more bytes. */
        private fun rows(buffer: ByteBuffer, behind: Int): List<FloatArray>? {
            val count = buffer.int
            val width = buffer.int
            if (count < 0 || width < 0 || buffer.remaining() < count.toLong() * width * Float.SIZE_BYTES + behind) return null
            return List(count) { buffer.take(width) }
        }

        /**
         * Written beside its place and then moved there, so that nobody ever reads half a file. No
         * room or no permission is no failure: the next opening learns again.
         */
        private fun write(place: Place, name: String, learned: AssistantLearned) {
            val unfinished = File(place.folder, name + UNFINISHED)
            try {
                place.folder.mkdirs()
                unfinished.writeBytes(learned.toBytes())
                if (!unfinished.renameTo(File(place.folder, name))) unfinished.delete()
                // Those of an earlier build or catalogue; the last few stay for who changes the
                // language and back.
                place.folder.listFiles().orEmpty()
                    .filter { it.name.startsWith(PREFIX) }
                    .sortedByDescending { it.lastModified() }
                    .drop(MOST_FILES)
                    .forEach { it.delete() }
            } catch (_: IOException) {
                unfinished.delete()
            }
        }

        private fun fingerprint(sentences: List<List<String>>, build: Long): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update("$build".toByteArray())
            sentences.forEach { ofOne ->
                digest.update(CLASS)
                ofOne.forEach {
                    digest.update(SENTENCE)
                    digest.update(it.toByteArray(Charsets.UTF_8))
                }
            }
            return PREFIX + digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun checksum(bytes: ByteArray, end: Int): Long = CRC32().apply { update(bytes, 0, end) }.value

        /** What a file begins with. */
        private const val MAGIC = 0x414b4e33

        private const val PREFIX = "learned-"
        private const val UNFINISHED = ".unfinished"
        private const val MOST_FILES = 3

        // Signs no sentence holds, so that two catalogues never read alike.
        private const val CLASS: Byte = 1
        private const val SENTENCE: Byte = 2
    }
}

/** Puts [numbers] where the buffer stands, and moves on behind them. */
internal fun ByteBuffer.putAll(numbers: FloatArray) {
    asFloatBuffer().put(numbers)
    position(position() + numbers.size * Float.SIZE_BYTES)
}

/** The next [size] numbers, moving on behind them. */
internal fun ByteBuffer.take(size: Int): FloatArray = FloatArray(size).also {
    asFloatBuffer().get(it)
    position(position() + size * Float.SIZE_BYTES)
}
