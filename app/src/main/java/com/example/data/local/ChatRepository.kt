package com.example.data.local

import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ChatRepository(private val chatDao: ChatDao) {
    val conversations: Flow<List<ConversationEntity>> = chatDao.observeConversations()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        chatDao.observeMessages(conversationId)

    suspend fun getMessagesOnce(conversationId: String): List<MessageEntity> =
        chatDao.getMessagesOnce(conversationId)

    suspend fun ensureConversation(
        conversationId: String?,
        firstPrompt: String,
    ): String {
        val now = System.currentTimeMillis()
        if (!conversationId.isNullOrBlank()) {
            val existing = chatDao.getConversation(conversationId)
            if (existing != null) return existing.id
        }
        val id = conversationId ?: UUID.randomUUID().toString()
        val cleanTitle = firstPrompt.trim()
            .replace("\n", " ")
            .take(42)
            .ifBlank { "New Conversation" }
        chatDao.upsertConversation(
            ConversationEntity(
                id = id,
                title = cleanTitle,
                previewText = cleanTitle,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    suspend fun addUserMessage(
        conversationId: String,
        text: String,
        imageUri: String?,
        source: String,
    ): Long {
        val now = System.currentTimeMillis()
        val id = chatDao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = MessageEntity.ROLE_USER,
                text = text,
                imageUri = imageUri,
                source = source,
                isSampleResponse = false,
                timestamp = now,
            ),
        )
        val preview = text.trim().replace("\n", " ").take(72).ifBlank { "Photo question" }
        chatDao.updateConversationPreview(conversationId, preview, now)
        return id
    }

    suspend fun addAssistantPlaceholder(
        conversationId: String,
        source: String,
        isSample: Boolean,
    ): Long {
        val now = System.currentTimeMillis()
        return chatDao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = MessageEntity.ROLE_ASSISTANT,
                text = "",
                source = source,
                isSampleResponse = isSample,
                timestamp = now,
            ),
        )
    }

    suspend fun finalizeAssistantMessage(
        conversationId: String,
        messageId: Long,
        text: String,
        isSample: Boolean,
    ) {
        val now = System.currentTimeMillis()
        chatDao.updateMessageText(messageId, text, isSample)
        val preview = text.trim().replace("\n", " ").take(72)
        if (preview.isNotBlank()) {
            chatDao.updateConversationPreview(conversationId, preview, now)
        }
    }

    suspend fun deleteConversation(conversationId: String) {
        chatDao.deleteConversation(conversationId)
    }

    suspend fun clearAll() {
        chatDao.clearAllConversations()
    }
}
