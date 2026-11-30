package com.tecsup.palacetec.data.repository

import com.tecsup.palacetec.data.remote.ChatHistory
import com.tecsup.palacetec.data.remote.ChatReply
import com.tecsup.palacetec.data.remote.ChatRequest
import com.tecsup.palacetec.data.remote.PalaceTecApi
import com.tecsup.palacetec.data.remote.apiCall

/** Asistente virtual: responde sobre reglas, pagos y juego responsable, nunca da estrategias para ganar. */
class AssistantRepository(private val api: PalaceTecApi) {
    suspend fun history(): ChatHistory = apiCall { api.assistantHistory() }

    suspend fun ask(message: String): ChatReply = apiCall { api.askAssistant(ChatRequest(message)) }
}
