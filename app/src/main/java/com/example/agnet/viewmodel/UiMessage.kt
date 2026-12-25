package com.example.agnet.viewmodel

import com.example.agnet.data.ToolCall
import com.example.agnet.data.ToolResult

/** What the chat screen displays. Distinct from ChatMessage (which is the LLM protocol). */
sealed class UiMessage {
    data class User(val text: String) : UiMessage()
    data class Assistant(val text: String) : UiMessage()
    data class Tool(val call: ToolCall, val result: ToolResult?) : UiMessage()
    data class Note(val text: String) : UiMessage()
}
