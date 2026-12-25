package com.nmd.assistantkit.core

import android.content.Context
import android.database.SQLException
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert

/**
 * What the assistant keeps on the device: every conversation, and what it learnt from the person.
 *
 * **Why a database.** The history was one text in a preferences file, read and written back as a
 * whole. That carries twenty conversations and not two thousand: here one is added, continued,
 * found by a word or deleted without touching the others.
 *
 * **Never on the main thread.** Room refuses it, and [AssistantStorage] is the one way in.
 *
 * **A file of the module's own.** It never touches a database of the host, and it does not leave
 * the device - what a backup of the app takes along is decided by the host's own rules.
 */
@Database(entities = [ConversationRow::class, LineRow::class, LessonRow::class], version = 1)
internal abstract class AssistantDatabase : RoomDatabase() {

    abstract fun conversations(): ConversationDao

    abstract fun lessons(): LessonDao

    companion object {

        const val FILE = "assistantkit.db"

        private var opened: Pair<Context, AssistantDatabase>? = null

        /** The one database of the app [context] belongs to. */
        @Synchronized
        fun of(context: Context): AssistantDatabase {
            val app = context.applicationContext
            opened?.takeIf { it.first === app }?.let { return it.second }
            return Room.databaseBuilder(app, AssistantDatabase::class.java, FILE).build().also { opened = app to it }
        }
    }
}

/**
 * One conversation, without its lines.
 *
 * @property id When it began, in milliseconds.
 * @property changedAt When something was last said in it: a conversation carried on is the newest.
 * @property isTyped Whether [title] was typed or spoken, and not a suggestion that was tapped.
 */
@Entity(tableName = "conversation", indices = [Index("changedAt")])
internal data class ConversationRow(
    @PrimaryKey val id: Long,
    val changedAt: Long,
    val title: String,
    val isTyped: Boolean,
    val icon: String?,
    val topicId: String?,
    val topicQuery: String
)

/**
 * One line of a conversation; it goes with it.
 *
 * @property shown What stood under the text - see [AssistantMessageJson].
 * @property searched Every word of it, spelled the way a search is ([AssistantEngine.normalize]), so
 * that the database looks through all of them by itself.
 */
@Entity(
    tableName = "line",
    primaryKeys = ["conversation", "position"],
    foreignKeys = [
        ForeignKey(
            entity = ConversationRow::class,
            parentColumns = ["id"],
            childColumns = ["conversation"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
internal data class LineRow(
    val conversation: Long,
    val position: Int,
    val isUser: Boolean,
    val text: String,
    val tone: String,
    val shown: String,
    val searched: String
)

internal data class KeptConversation(
    @Embedded val conversation: ConversationRow,
    @Relation(parentColumn = "id", entityColumn = "conversation") val lines: List<LineRow>
)

/** What a sentence was for - see [AssistantLesson]. The same words are one lesson. */
@Entity(tableName = "lesson")
internal data class LessonRow(
    @PrimaryKey val words: String,
    val sentence: String,
    val skill: String,
    val isSure: Boolean,
    val learntAt: Long
)

@Dao
internal abstract class ConversationDao {

    /** The newest [most] conversations [needle] was said in, or any for an empty one. */
    @Transaction
    @Query(
        "SELECT * FROM conversation WHERE id != :except AND (:needle = '' OR EXISTS " +
            "(SELECT 1 FROM line WHERE line.conversation = conversation.id AND instr(line.searched, :needle) > 0)) " +
            "ORDER BY changedAt DESC, id DESC LIMIT :most"
    )
    abstract fun newest(needle: String, except: Long, most: Int): List<KeptConversation>

    @Transaction
    @Query("SELECT * FROM conversation WHERE id = :id")
    abstract fun find(id: Long): KeptConversation?

    /** How the newest [most] conversations since [since] began, where that was typed or spoken. */
    @Query("SELECT * FROM conversation WHERE isTyped AND id >= :since ORDER BY id DESC LIMIT :most")
    abstract fun begun(since: Long, most: Int): List<ConversationRow>

    @Query("SELECT COUNT(*) FROM conversation WHERE id != :except")
    abstract fun count(except: Long): Int

    /**
     * Adds [conversation], or what is new in it. One that is carried on keeps the name and the symbol
     * it began with, and only the lines that were not there yet are written.
     */
    @Transaction
    open fun keep(conversation: ConversationRow, lines: List<LineRow>) {
        val before = find(conversation.id)
        val known = before?.lines.orEmpty().sortedBy { it.position }.zip(lines).takeWhile { (old, new) -> old == new }.size
        put(
            before?.conversation?.let {
                conversation.copy(title = it.title, isTyped = it.isTyped, icon = it.icon ?: conversation.icon)
            } ?: conversation
        )
        dropLines(conversation.id, known)
        put(lines.drop(known))
    }

    @Upsert
    protected abstract fun put(conversation: ConversationRow)

    @Insert
    protected abstract fun put(lines: List<LineRow>)

    @Query("DELETE FROM line WHERE conversation = :id AND position >= :from")
    protected abstract fun dropLines(id: Long, from: Int)

    @Query("DELETE FROM conversation WHERE id = :id")
    abstract fun remove(id: Long)

    @Query("DELETE FROM conversation WHERE id != :except")
    abstract fun clear(except: Long)
}

@Dao
internal interface LessonDao {

    @Query("SELECT * FROM lesson ORDER BY learntAt DESC LIMIT :most")
    fun newest(most: Int): List<LessonRow>

    @Upsert
    fun put(lesson: LessonRow)

    @Query("DELETE FROM lesson WHERE words = :words")
    fun remove(words: String)

    @Query("DELETE FROM lesson")
    fun clear()
}

/**
 * What [work] brings, or [otherwise] when the database cannot do it - a full disk, a broken file.
 * What is kept is a convenience, and no convenience is worth a crash in the middle of a sentence.
 */
internal inline fun <T> ifKept(otherwise: T, work: () -> T): T = try {
    work()
} catch (_: SQLException) {
    otherwise
}
