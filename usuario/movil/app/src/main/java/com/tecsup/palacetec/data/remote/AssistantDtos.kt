package com.tecsup.palacetec.data.remote

import com.google.gson.annotations.SerializedName

/** role: USER o ASSISTANT. source dice si respondió la IA o las preguntas frecuentes. */
data class ChatMessage(
    val id: Long,
    val role: String,
    val content: String,
    val source: String?,
    @SerializedName("created_at") val createdAt: String,
)

data class ChatHistory(val messages: List<ChatMessage>, val reminder: String?)

data class ChatReply(val question: ChatMessage, val reply: ChatMessage, val reminder: String?)

data class ChatRequest(val message: String)
