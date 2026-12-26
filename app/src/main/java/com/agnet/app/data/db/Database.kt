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
import com.agnet.app.data.ConversationEntity
import com.agnet.app.data.MessageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observeOne(id: String): Flow<ConversationEntity?>

    @Query("SELECT title FROM conversations WHERE id = :id")
    fun observeTitle(id: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conv: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :ts WHERE id = :id")
    suspend fun rename(id: String, title: String, ts: Long)

    @Query("UPDATE conversations SET updatedAt = :ts WHERE id = :id")
    suspend fun touch(id: String, ts: Long)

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

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun messages(): MessageDao

    companion object {
        data class Holder(val db: AppDatabase, val convDao: ConversationDao, val msgDao: MessageDao)

        fun build(context: Context): Holder {
            val db = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                "agentic.db"
            ).build()
            return Holder(db, db.conversations(), db.messages())
        }
    }
}
