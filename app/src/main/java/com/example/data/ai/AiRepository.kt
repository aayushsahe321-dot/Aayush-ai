package com.example.data.ai

import kotlinx.coroutines.flow.Flow

data class AiTurn(
    val role: String, // "user" or "assistant"
    val text: String,
    val imageUri: String? = null,
)

/**
 * Single gateway for all AI calls in Aayush AI.
 */
interface AiRepository {
    val isConfigured: Boolean
    val modelDisplayName: String

    fun streamReply(
        history: List<AiTurn>,
        systemPrompt: String? = null,
    ): Flow<String>
}
