package com.agnet.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "conversations",
    indices = [Index("updatedAt")]
)
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** 旧消息被压缩后的摘要；空字符串表示未压缩。 */
    val summary: String = "",
    /** 已被摘要覆盖的最后一条消息 id（id <= 该值的消息不再发送给模型）。 */
    val summaryUntilId: Long = 0L
)

@Entity(
    tableName = "messages",
    indices = [Index("conversationId"), Index("createdAt"), Index("toolCallId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val conversationId: String,
    val role: String,          // user | assistant | tool
    val content: String,       // for tool role: the tool result
    val extra: String,         // json: ExtraJson (reasoning / toolCalls / name)
    val toolCallId: String = "", // for tool role: which tool call produced this
    val createdAt: Long
)

/** 跨对话长期记忆。 */
@Entity(
    tableName = "memories",
    indices = [Index("createdAt")]
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val content: String,
    val createdAt: Long
)
