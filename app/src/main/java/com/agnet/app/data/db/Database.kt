package com.agnet.app.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.agnet.app.data.ConversationEntity
import com.agnet.app.data.MemoryEntity
import com.agnet.app.data.MessageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observeOne(id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: String): ConversationEntity?

    @Query("SELECT title FROM conversations WHERE id = :id")
    fun observeTitle(id: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conv: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :ts WHERE id = :id")
    suspend fun rename(id: String, title: String, ts: Long)

    @Query("UPDATE conversations SET updatedAt = :ts WHERE id = :id")
    suspend fun touch(id: String, ts: Long)

    @Query("UPDATE conversations SET summary = :summary, summaryUntilId = :untilId, updatedAt = :ts WHERE id = :id")
    suspend fun setSummary(id: String, summary: String, untilId: Long, ts: Long)

    @Delete
    suspend fun delete(conv: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM conversations")
    suspend fun clear()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :cid ORDER BY createdAt ASC, rowid ASC")
    fun observeAll(cid: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :cid ORDER BY createdAt ASC, rowid ASC")
    suspend fun all(cid: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE conversationId = :cid AND role = 'user' ORDER BY id DESC LIMIT 1")
    suspend fun lastUser(cid: String): MessageEntity?

    @Insert
    suspend fun insert(msg: MessageEntity): Long

    @Query("UPDATE messages SET content = :content, extra = :extra WHERE id = :id")
    suspend fun updateContent(id: Long, content: String, extra: String)

    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun byId(id: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE conversationId = :cid AND toolCallId IN (:ids)")
    suspend fun byToolCallIds(cid: String, ids: List<String>): List<MessageEntity>

    @Query("DELETE FROM messages WHERE conversationId = :cid")
    suspend fun clear(cid: String)

    @Query("SELECT * FROM messages")
    suspend fun allMessages(): List<MessageEntity>
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY id DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY id ASC")
    suspend fun all(): List<MemoryEntity>

    @Insert
    suspend fun insert(m: MemoryEntity): Long

    @Query("UPDATE memories SET content = :content WHERE id = :id")
    suspend fun update(id: Long, content: String)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memories")
    suspend fun clear()
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE conversations ADD COLUMN summary TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE conversations ADD COLUMN summaryUntilId INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_createdAt` ON `memories` (`createdAt`)")
    }
}

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, MemoryEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun messages(): MessageDao
    abstract fun memories(): MemoryDao

    companion object {
        data class Holder(
            val db: AppDatabase,
            val convDao: ConversationDao,
            val msgDao: MessageDao,
            val memoryDao: MemoryDao
        )

        fun build(context: Context): Holder {
            val db = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                "agentic.db"
            ).addMigrations(MIGRATION_1_2).build()
            return Holder(db, db.conversations(), db.messages(), db.memories())
        }
    }
}
