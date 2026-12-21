package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiRepository
import com.example.data.ai.AiTurn
import com.example.data.ai.AnthropicAiRepository
import com.example.data.local.AayushDatabase
import com.example.data.local.ChatRepository
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserPreferences
import com.example.ui.theme.ThemeMode
import com.example.voice.VoiceManager
import com.example.voice.VoiceUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "MainViewModel"
private const val CHAT_SYSTEM_PROMPT =
    "You are Aayush AI, a concise, helpful personal Android assistant. Answer clearly and directly."
private const val VOICE_SYSTEM_PROMPT =
    "You are Aayush AI speaking aloud. Reply in 1 to 3 concise, natural sentences without markdown symbols."

data class ChatScreenState(
    val activeConversationId: String? = null,
    val isGenerating: Boolean = false,
    val streamingMessageId: Long? = null,
    val streamingText: String = "",
    val pendingImageUri: String? = null,
    val errorMessage: String? = null,
)

data class VisionScreenState(
    val selectedImageUri: String? = null,
    val prompt: String = "Describe this photo",
    val isAnalyzing: Boolean = false,
    val analysisText: String = "",
    val errorMessage: String? = null,
)

data class VoiceScreenState(
    val lastSpokenPrompt: String = "",
    val assistantReply: String = "",
    val isGenerating: Boolean = false,
    val lastConversationId: String? = null,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AayushDatabase.getInstance(application)
    private val chatRepository = ChatRepository(database.chatDao())
    private val prefsRepository = PreferencesRepository(application)
    private val aiRepository: AiRepository = AnthropicAiRepository(application)

    val isAiConfigured: Boolean = aiRepository.isConfigured
    val modelDisplayName: String = aiRepository.modelDisplayName

    private val voiceManager = VoiceManager(
        context = application,
        onFinalTranscript = { transcript -> submitVoicePrompt(transcript) },
    )
    val voiceHardwareState: StateFlow<VoiceUiState> = voiceManager.state

    val userPreferences: StateFlow<UserPreferences> = prefsRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UserPreferences(),
        )

    val conversations: StateFlow<List<ConversationEntity>> = chatRepository.conversations
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    private val _chatState = MutableStateFlow(ChatScreenState())
    val chatState: StateFlow<ChatScreenState> = _chatState.asStateFlow()

    val messages: StateFlow<List<MessageEntity>> = _chatState
        .flatMapLatest { state ->
            val id = state.activeConversationId
            if (id.isNullOrBlank()) flowOf(emptyList()) else chatRepository.observeMessages(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    private val _visionState = MutableStateFlow(VisionScreenState())
    val visionState: StateFlow<VisionScreenState> = _visionState.asStateFlow()

    private val _voiceState = MutableStateFlow(VoiceScreenState())
    val voiceState: StateFlow<VoiceScreenState> = _voiceState.asStateFlow()

    private var chatJob: Job? = null
    private var visionJob: Job? = null
    private var voiceJob: Job? = null

    init {
        viewModelScope.launch {
            userPreferences.collectLatest { prefs ->
                voiceManager.setSpeechRate(prefs.speechRate)
            }
        }
    }

    fun startNewChat() {
        chatJob?.cancel()
        _chatState.update { ChatScreenState(activeConversationId = null) }
    }

    fun openConversation(conversationId: String) {
        chatJob?.cancel()
        _chatState.update {
            it.copy(
                activeConversationId = conversationId,
                isGenerating = false,
                streamingMessageId = null,
                streamingText = "",
                errorMessage = null,
            )
        }
    }

    fun clearChatError() {
        _chatState.update { it.copy(errorMessage = null) }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            chatRepository.deleteConversation(conversationId)
            if (_chatState.value.activeConversationId == conversationId) {
                startNewChat()
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            chatRepository.clearAll()
            startNewChat()
            _voiceState.update { it.copy(lastConversationId = null) }
        }
    }

    fun attachChatImageFromPicker(uri: Uri) {
        viewModelScope.launch {
            val savedPath = persistUriLocally(uri) ?: uri.toString()
            _chatState.update { it.copy(pendingImageUri = savedPath) }
        }
    }

    fun clearPendingChatImage() {
        _chatState.update { it.copy(pendingImageUri = null) }
    }

    fun sendChatMessage(rawPrompt: String) {
        val attached = _chatState.value.pendingImageUri
        val prompt = rawPrompt.trim().ifBlank {
            if (attached != null) "Describe this photo" else return
        }
        if (_chatState.value.isGenerating) return

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            val convId = chatRepository.ensureConversation(
                conversationId = _chatState.value.activeConversationId,
                firstPrompt = prompt,
            )
            chatRepository.addUserMessage(
                conversationId = convId,
                text = prompt,
                imageUri = attached,
                source = MessageEntity.SOURCE_CHAT,
            )
            val historySnapshot = chatRepository.getMessagesOnce(convId).map { entity ->
                AiTurn(
                    role = entity.role,
                    text = entity.text,
                    imageUri = entity.imageUri,
                )
            }
            val assistantMsgId = chatRepository.addAssistantPlaceholder(
                conversationId = convId,
                source = MessageEntity.SOURCE_CHAT,
                isSample = false,
            )
            _chatState.update {
                it.copy(
                    activeConversationId = convId,
                    pendingImageUri = null,
                    isGenerating = true,
                    streamingMessageId = assistantMsgId,
                    streamingText = "",
                    errorMessage = null,
                )
            }
            try {
                var finalText = ""
                aiRepository.streamReply(
                    history = historySnapshot,
                    systemPrompt = CHAT_SYSTEM_PROMPT,
                ).collect { partial ->
                    finalText = partial
                    _chatState.update { it.copy(streamingText = partial) }
                }
                chatRepository.finalizeAssistantMessage(
                    conversationId = convId,
                    messageId = assistantMsgId,
                    text = finalText,
                    isSample = false,
                )
                _chatState.update {
                    it.copy(
                        isGenerating = false,
                        streamingMessageId = null,
                        streamingText = "",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to get a reply from Claude."
                Log.e(TAG, "Chat request failed", e)
                chatRepository.finalizeAssistantMessage(
                    conversationId = convId,
                    messageId = assistantMsgId,
                    text = "Error: $msg",
                    isSample = false,
                )
                _chatState.update {
                    it.copy(
                        isGenerating = false,
                        streamingMessageId = null,
                        streamingText = "",
                        errorMessage = msg,
                    )
                }
            }
        }
    }

    // --- Camera Vision ---
    fun setVisionImageFromFile(file: File) {
        _visionState.update {
            it.copy(
                selectedImageUri = Uri.fromFile(file).toString(),
                analysisText = "",
                isAnalyzing = false,
                errorMessage = null,
            )
        }
    }

    fun setVisionImageFromPicker(uri: Uri) {
        viewModelScope.launch {
            val persisted = persistUriLocally(uri) ?: uri.toString()
            _visionState.update {
                it.copy(
                    selectedImageUri = persisted,
                    analysisText = "",
                    isAnalyzing = false,
                    errorMessage = null,
                )
            }
        }
    }

    fun clearVisionImage() {
        visionJob?.cancel()
        _visionState.update { VisionScreenState(prompt = it.prompt) }
    }

    fun updateVisionPrompt(prompt: String) {
        _visionState.update { it.copy(prompt = prompt) }
    }

    fun analyzeVisionImage(overridePrompt: String? = null) {
        val current = _visionState.value
        val uri = current.selectedImageUri ?: return
        val prompt = (overridePrompt ?: current.prompt).trim().ifBlank { "Describe this photo" }

        visionJob?.cancel()
        visionJob = viewModelScope.launch {
            _visionState.update {
                it.copy(
                    prompt = prompt,
                    isAnalyzing = true,
                    analysisText = "",
                    errorMessage = null,
                )
            }
            try {
                var finalText = ""
                aiRepository.streamReply(
                    history = listOf(AiTurn(role = MessageEntity.ROLE_USER, text = prompt, imageUri = uri)),
                    systemPrompt = CHAT_SYSTEM_PROMPT,
                ).collect { partial ->
                    finalText = partial
                    _visionState.update { it.copy(analysisText = partial) }
                }
                _visionState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisText = finalText,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Unable to analyze image."
                Log.e(TAG, "Vision request failed", e)
                _visionState.update {
                    it.copy(
                        isAnalyzing = false,
                        errorMessage = msg,
                    )
                }
            }
        }
    }

    fun continueVisionInChat() {
        val current = _visionState.value
        val imageUri = current.selectedImageUri ?: return
        val prompt = current.prompt.trim().ifBlank { "Describe this photo" }
        val analysis = current.analysisText.trim()

        viewModelScope.launch {
            val convId = chatRepository.ensureConversation(
                conversationId = null,
                firstPrompt = prompt,
            )
            chatRepository.addUserMessage(
                conversationId = convId,
                text = prompt,
                imageUri = imageUri,
                source = MessageEntity.SOURCE_CAMERA,
            )
            if (analysis.isNotBlank()) {
                val msgId = chatRepository.addAssistantPlaceholder(
                    conversationId = convId,
                    source = MessageEntity.SOURCE_CAMERA,
                    isSample = false,
                )
                chatRepository.finalizeAssistantMessage(
                    conversationId = convId,
                    messageId = msgId,
                    text = analysis,
                    isSample = false,
                )
            }
            _chatState.update { ChatScreenState(activeConversationId = convId) }
        }
    }

    // --- Voice ---
    fun startVoiceListening() {
        voiceManager.startListening()
    }

    fun stopVoiceListening() {
        voiceManager.stopListening()
    }

    fun clearVoiceError() {
        voiceManager.clearError()
        _voiceState.update { it.copy(errorMessage = null) }
    }

    fun speakText(text: String, id: String) {
        val currentSpeakingId = voiceHardwareState.value.speakingId
        if (voiceHardwareState.value.isSpeaking && currentSpeakingId == id) {
            voiceManager.stopSpeaking()
        } else {
            voiceManager.speak(text, id)
        }
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    fun submitVoicePrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        voiceJob?.cancel()
        voiceJob = viewModelScope.launch {
            _voiceState.update {
                it.copy(
                    lastSpokenPrompt = prompt,
                    assistantReply = "",
                    isGenerating = true,
                    errorMessage = null,
                )
            }
            val convId = chatRepository.ensureConversation(
                conversationId = _voiceState.value.lastConversationId,
                firstPrompt = prompt,
            )
            chatRepository.addUserMessage(
                conversationId = convId,
                text = prompt,
                imageUri = null,
                source = MessageEntity.SOURCE_VOICE,
            )
            val historySnapshot = chatRepository.getMessagesOnce(convId).map { entity ->
                AiTurn(
                    role = entity.role,
                    text = entity.text,
                    imageUri = entity.imageUri,
                )
            }
            val assistantMsgId = chatRepository.addAssistantPlaceholder(
                conversationId = convId,
                source = MessageEntity.SOURCE_VOICE,
                isSample = false,
            )
            try {
                var finalText = ""
                aiRepository.streamReply(
                    history = historySnapshot,
                    systemPrompt = VOICE_SYSTEM_PROMPT,
                ).collect { partial ->
                    finalText = partial
                    _voiceState.update { it.copy(assistantReply = partial) }
                }
                chatRepository.finalizeAssistantMessage(
                    conversationId = convId,
                    messageId = assistantMsgId,
                    text = finalText,
                    isSample = false,
                )
                _voiceState.update {
                    it.copy(
                        isGenerating = false,
                        assistantReply = finalText,
                        lastConversationId = convId,
                    )
                }
                if (userPreferences.value.autoSpeakReplies && finalText.isNotBlank()) {
                    voiceManager.speak(finalText, "voice_reply")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to get a voice reply."
                Log.e(TAG, "Voice request failed", e)
                chatRepository.finalizeAssistantMessage(
                    conversationId = convId,
                    messageId = assistantMsgId,
                    text = "Error: $msg",
                    isSample = false,
                )
                _voiceState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = msg,
                        lastConversationId = convId,
                    )
                }
            }
        }
    }

    fun openLastVoiceInChat() {
        val convId = _voiceState.value.lastConversationId ?: return
        openConversation(convId)
    }

    // --- Preferences ---
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun setAutoSpeakReplies(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setAutoSpeakReplies(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { prefsRepository.setSpeechRate(rate) }
    }

    fun createCaptureFile(): File {
        val dir = File(getApplication<Application>().filesDir, "captures").apply { mkdirs() }
        return File(dir, "capture_${System.currentTimeMillis()}.jpg")
    }

    private suspend fun persistUriLocally(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(getApplication<Application>().filesDir, "captures").apply { mkdirs() }
            val dest = File(dir, "picked_${System.currentTimeMillis()}.jpg")
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            }
            Uri.fromFile(dest).toString()
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
