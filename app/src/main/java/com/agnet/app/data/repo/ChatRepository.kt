package com.agnet.app.data.repo

import com.agnet.app.data.ConversationEntity
import com.agnet.app.data.MessageEntity
import com.agnet.app.data.db.ConversationDao
import com.agnet.app.data.db.MessageDao
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class ChatRepository(
    private val convDao: ConversationDao,
    private val msgDao: MessageDao
) {
    private val gson = Gson()

    fun observeConversations(): Flow<List<ConversationEntity>> = convDao.observeAll()
    fun observeTitle(id: String): Flow<String?> = convDao.observeTitle(id)
    fun observeMessages(cid: String): Flow<List<MessageEntity>> = msgDao.observeAll(cid)

    suspend fun createConversation(id: String, title: String = "新对话"): Unit {
        val ts = System.currentTimeMillis()
        convDao.insert(ConversationEntity(id, title, ts, ts))
    }

    suspend fun renameConversation(id: String, title: String) {
        convDao.rename(id, title, System.currentTimeMillis())
    }

    suspend fun deleteConversation(conv: ConversationEntity) {
        msgDao.clear(conv.id)
        convDao.delete(conv)
    }

    suspend fun deleteConversation(id: String) {
        msgDao.clear(id)
        convDao.deleteById(id)
    }

    suspend fun clearAll() {
        val allMsgs = msgDao.allMessages()
        if (allMsgs.isNotEmpty()) msgDao.deleteByIds(allMsgs.map { it.id })
        convDao.clear()
    }

    /** Insert a message and bump conversation ordering. */
    suspend fun append(cid: String, msg: MessageEntity): Long {
        val id = msgDao.insert(msg.copy(id = 0L))
        convDao.touch(cid, System.currentTimeMillis())
        return id
    }

    /** Update a message's content/extra (used while streaming). */
    suspend fun updateMessage(id: Long, content: String, extra: String) =
        msgDao.updateContent(id, content, extra)

    /** All messages of a conversation (used to build API history). */
    suspend fun history(cid: String): List<MessageEntity> = msgDao.all(cid)

    suspend fun conversation(id: String): ConversationEntity? = convDao.get(id)

    suspend fun observeConversation(id: String) = convDao.observeOne(id)

    /** Save a context-compression summary covering messages with id <= [untilId]. */
    suspend fun setSummary(cid: String, summary: String, untilId: Long) =
        convDao.setSummary(cid, summary, untilId, System.currentTimeMillis())

    suspend fun lastUser(cid: String): MessageEntity? = msgDao.lastUser(cid)

    /** Delete a message; if it carries tool calls, remove the tool rows it spawned too. */
    suspend fun deleteMessageCascade(cid: String, id: Long) {
        val target = msgDao.byId(id) ?: return
        val extra = runCatching { gson.fromJson(target.extra, ExtraJson::class.java) }.getOrNull()
        val toolRowIds = extra?.toolCalls?.mapNotNull { it.id }?.let { ids ->
            msgDao.byToolCallIds(cid, ids)
        }.orEmpty()
        msgDao.deleteByIds(listOf(id) + toolRowIds.map { it.id })
    }

    /** Remove all assistant/tool messages that come after the last user message. */
    suspend fun wipeAfterLastUser(cid: String) {
        val lastUser = msgDao.lastUser(cid) ?: return
        val all = msgDao.all(cid)
        val doomed = all.filter { it.id > lastUser.id && it.role != "user" }
        if (doomed.isNotEmpty()) msgDao.deleteByIds(doomed.map { it.id })
    }

    /** Serialize everything for backup (JSON string). */
    suspend fun exportAll(): String {
        val root = JsonObject()
        val arr = JsonArray()
        for (c in convDao.observeAll().first()) {
            val co = JsonObject()
            co.addProperty("id", c.id)
            co.addProperty("title", c.title)
            co.addProperty("createdAt", c.createdAt)
            co.addProperty("updatedAt", c.updatedAt)
            co.addProperty("summary", c.summary)
            co.addProperty("summaryUntilId", c.summaryUntilId)
            val ma = JsonArray()
            for (m in msgDao.all(c.id)) {
                val mo = JsonObject()
                mo.addProperty("role", m.role)
                mo.addProperty("content", m.content)
                mo.addProperty("extra", m.extra)
                mo.addProperty("createdAt", m.createdAt)
                ma.add(mo)
            }
            co.add("messages", ma)
            arr.add(co)
        }
        root.addProperty("format", "agentic-backup")
        root.add("conversations", arr)
        return gson.toJson(root)
    }

    /** Restore a backup. [replace] wipes everything first. Returns imported message count. */
    suspend fun importAll(json: String, replace: Boolean): Int {
        if (replace) {
            val allMsgs = msgDao.allMessages()
            if (allMsgs.isNotEmpty()) msgDao.deleteByIds(allMsgs.map { it.id })
            convDao.clear()
        }
        val root = runCatching { gson.fromJson(json, JsonObject::class.java) }.getOrNull() ?: return 0
        val arr = root.getAsJsonArray("conversations") ?: return 0
        var count = 0
        for (i in 0 until arr.size()) {
            val co = arr[i].asJsonObject
            val id = co.get("id")?.asString ?: "imp_${System.currentTimeMillis()}_$i"
            val title = co.get("title")?.asString ?: "导入对话"
            val createdAt = co.get("createdAt")?.asLong ?: System.currentTimeMillis()
            val updatedAt = co.get("updatedAt")?.asLong ?: createdAt
            val summary = co.get("summary")?.asString ?: ""
            val summaryUntilId = co.get("summaryUntilId")?.asLong ?: 0L
            convDao.insert(ConversationEntity(id, title, createdAt, updatedAt, summary, summaryUntilId))
            val ma = co.getAsJsonArray("messages")
            if (ma != null) {
                for (j in 0 until ma.size()) {
                    val mo = ma[j].asJsonObject
                    msgDao.insert(
                        MessageEntity(
                            conversationId = id,
                            role = mo.get("role")?.asString ?: "user",
                            content = mo.get("content")?.asString ?: "",
                            extra = mo.get("extra")?.asString ?: "{}",
                            createdAt = mo.get("createdAt")?.asLong ?: System.currentTimeMillis()
                        )
                    )
                    count++
                }
            }
        }
        return count
    }
}

/** JSON payload stored in MessageEntity.extra */
data class ExtraJson(
    val reasoning: String? = null,
    val toolCalls: List<TcJson>? = null,
    val stopped: Boolean = false
)

data class TcJson(val id: String, val name: String, val args: String)
