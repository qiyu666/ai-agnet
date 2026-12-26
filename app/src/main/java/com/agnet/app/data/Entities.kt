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
    val updatedAt: Long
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
