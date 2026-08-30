package com.personal.assistant.ui.screens.conversation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.data.remote.SseEvent
import com.personal.assistant.data.repository.ChatRepository
import com.personal.assistant.data.repository.ConversationRepository
import com.personal.assistant.domain.engine.ActionExecutorEngine
import com.personal.assistant.domain.model.*
import com.personal.assistant.data.repository.MemoryRepository
import com.personal.assistant.data.repository.TokenUsageRepository
import com.personal.assistant.voice.SpeechState
import com.personal.assistant.voice.VoiceSpeechRecognizer
import com.personal.assistant.voice.VoiceTextToSpeech
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val conversationRepository: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val tokenUsageRepository: TokenUsageRepository,
    private val actionExecutorEngine: ActionExecutorEngine,
    val voiceRecognizer: VoiceSpeechRecognizer,
    val textToSpeech: VoiceTextToSpeech
) : ViewModel() {

    private val sendMutex = Mutex()

    private val _conversationId = MutableStateFlow(UUID.randomUUID().toString())
    val conversationId: StateFlow<String> = _conversationId

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages

    private val _assistantState = MutableStateFlow(AssistantState.IDLE)
    val assistantState: StateFlow<AssistantState> = _assistantState

    private val _currentStreamingText = MutableStateFlow("")
    val currentStreamingText: StateFlow<String> = _currentStreamingText

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText

    private val _editingMessage = MutableStateFlow<ChatMessage?>(null)
    val editingMessage: StateFlow<ChatMessage?> = _editingMessage

    val speechState: StateFlow<SpeechState> = voiceRecognizer.speechState
    val rmsLevel: StateFlow<Float> = voiceRecognizer.rmsLevel
    val isSpeaking: StateFlow<Boolean> = textToSpeech.isSpeaking

    val conversations: StateFlow<List<ConversationThread>> = conversationRepository.getAllConversations().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        // Observe speech recognizer states
        viewModelScope.launch {
            voiceRecognizer.speechState.collect { state ->
                if (state is SpeechState.Success && state.text.isNotBlank()) {
                    sendMessage(state.text)
                    voiceRecognizer.resetState()
                }
            }
        }

        // Sync threads from server
        viewModelScope.launch {
            conversationRepository.syncConversationsFromServer()
        }
    }

    fun onInputTextChanged(text: String) {
        _inputText.value = text
    }

    fun startNewConversation() {
        textToSpeech.stop()
        val newId = UUID.randomUUID().toString()
        _conversationId.value = newId
        _messages.value = emptyList()
        _assistantState.value = AssistantState.IDLE
        _currentStreamingText.value = ""
        _inputText.value = ""
        _editingMessage.value = null
    }

    fun selectConversation(id: String) {
        if (_conversationId.value == id && _messages.value.isNotEmpty()) return
        textToSpeech.stop()
        _conversationId.value = id
        _assistantState.value = AssistantState.IDLE
        _currentStreamingText.value = ""
        _editingMessage.value = null
        viewModelScope.launch {
            val rawHistory = chatRepository.getMessageHistory(id)
            val normalizedHistory = rawHistory.map { msg ->
                if (msg.status == MessageStatus.GENERATING) {
                    msg.copy(status = MessageStatus.FAILED, content = msg.content.ifBlank { "Generation interrupted" })
                } else msg
            }
            _messages.value = normalizedHistory
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            conversationRepository.deleteConversation(id)
            if (_conversationId.value == id) {
                startNewConversation()
            }
        }
    }

    fun editMessage(message: ChatMessage) {
        _editingMessage.value = message
        _inputText.value = message.content
    }

    fun cancelEdit() {
        _editingMessage.value = null
        _inputText.value = ""
    }

    fun stopTts() {
        textToSpeech.stop()
    }

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return

        // Interupt any active TTS on new message submission
        textToSpeech.stop()

        // Concurrency guard: reject rapid double-taps while active
        if (_assistantState.value == AssistantState.THINKING || _assistantState.value == AssistantState.EXECUTING) {
            return
        }

        viewModelScope.launch {
            sendMutex.withLock {
                _inputText.value = ""
                val currentConvId = _conversationId.value

                // If editing an older prompt, prune subsequent descendant messages
                val editTarget = _editingMessage.value
                if (editTarget != null) {
                    chatRepository.deleteMessagesFromTimestamp(currentConvId, editTarget.timestamp)
                    _messages.value = _messages.value.filter { it.timestamp < editTarget.timestamp }
                    _editingMessage.value = null
                }

                val isFirstMessage = _messages.value.isEmpty()

                if (isFirstMessage) {
                    val titleSnippet = if (trimmed.length <= 35) trimmed else trimmed.take(32) + "..."
                    conversationRepository.createConversation(currentConvId, titleSnippet)
                }

                val userMessage = ChatMessage(
                    conversationId = currentConvId,
                    role = MessageRole.USER,
                    content = trimmed,
                    status = MessageStatus.COMPLETED
                )

                _messages.value = _messages.value + userMessage
                _assistantState.value = AssistantState.THINKING
                _currentStreamingText.value = ""

                val assistantMessageId = UUID.randomUUID().toString()
                val assistantMessage = ChatMessage(
                    id = assistantMessageId,
                    conversationId = currentConvId,
                    role = MessageRole.ASSISTANT,
                    content = "",
                    status = MessageStatus.GENERATING
                )
                _messages.value = _messages.value + assistantMessage

                chatRepository.saveMessage(userMessage)

                try {
                    val activeMemories = try {
                        memoryRepository.getActiveMemoriesList()
                    } catch (_: Exception) {
                        null
                    }

                    Log.d("ChatViewModel", "[ACTION_PIPELINE_DEBUG] USER INPUT: '$trimmed' | ACTIVE MEMORIES: $activeMemories")
                    chatRepository.streamChat(currentConvId, trimmed, activeMemories).collect { event ->
                        when (event) {
                            is SseEvent.Token -> {
                                _currentStreamingText.value += event.delta
                                updateAssistantMessage(assistantMessageId, _currentStreamingText.value, MessageStatus.GENERATING, null)
                            }
                            is SseEvent.ActionProposed -> {
                                Log.d("ChatViewModel", """
                                    [ACTION_PIPELINE_DEBUG]
                                    → DETECTED ACTION TYPE: ${event.proposal.actionType}
                                    → ACTION PAYLOAD: ${event.proposal.payload}
                                    → PROPOSAL TYPE: ${event.proposal.title}
                                    → REQUIRES CONFIRMATION: ${event.proposal.requiresConfirmation}
                                """.trimIndent())
                                updateAssistantMessage(
                                    assistantMessageId,
                                    _currentStreamingText.value,
                                    MessageStatus.COMPLETED,
                                    event.proposal
                                )
                                val finalMsg = _messages.value.find { it.id == assistantMessageId }
                                if (finalMsg != null) chatRepository.saveMessage(finalMsg)

                                // ACTION CONFIRMATION REQUIREMENT:
                                // Consequential actions MUST require explicit user confirmation.
                                if (event.proposal.requiresConfirmation) {
                                    _assistantState.value = AssistantState.NEEDS_CONFIRMATION
                                } else {
                                    confirmAction(event.proposal)
                                }
                            }
                            is SseEvent.Usage -> {
                                Log.d("ChatViewModel", "[TOKEN_USAGE_DEBUG] Prompt: ${event.promptTokens}, Comp: ${event.completionTokens}, Total: ${event.totalTokens}")
                                tokenUsageRepository.recordUsage(
                                    promptTokens = event.promptTokens,
                                    completionTokens = event.completionTokens,
                                    totalTokens = event.totalTokens,
                                    model = event.model,
                                    isAuthoritative = event.authoritative
                                )
                            }
                            is SseEvent.Done -> {
                                if (_assistantState.value != AssistantState.NEEDS_CONFIRMATION && _assistantState.value != AssistantState.EXECUTING) {
                                    _assistantState.value = AssistantState.DONE
                                    // Spoken response if auto-speak enabled
                                    if (textToSpeech.autoSpeak.value && _currentStreamingText.value.isNotBlank()) {
                                        val cleanText = _currentStreamingText.value
                                            .replace(Regex("```[\\s\\S]*?```"), "Code block omitted.")
                                            .replace(Regex("[#*`_]"), "")
                                            .trim()
                                        textToSpeech.speak(cleanText)
                                    }
                                }
                                updateAssistantMessage(assistantMessageId, _currentStreamingText.value, MessageStatus.COMPLETED, null)
                                val finalMsg = _messages.value.find { it.id == assistantMessageId }
                                if (finalMsg != null) chatRepository.saveMessage(finalMsg)
                                conversationRepository.updateConversationSnippet(currentConvId, _currentStreamingText.value.take(60))
                            }
                            is SseEvent.Error -> {
                                _assistantState.value = AssistantState.FAILED
                                val errorContent = if (_currentStreamingText.value.isNotBlank()) {
                                    _currentStreamingText.value + "\n\n*(Error: ${event.message})*"
                                } else {
                                    "Error: ${event.message}"
                                }
                                updateAssistantMessage(assistantMessageId, errorContent, MessageStatus.FAILED, null)
                                val finalMsg = _messages.value.find { it.id == assistantMessageId }
                                if (finalMsg != null) chatRepository.saveMessage(finalMsg)
                            }
                        }
                    }
                } catch (e: Exception) {
                    _assistantState.value = AssistantState.FAILED
                    updateAssistantMessage(assistantMessageId, "Connection error: ${e.localizedMessage ?: "Unknown error"}", MessageStatus.FAILED, null)
                    val finalMsg = _messages.value.find { it.id == assistantMessageId }
                    if (finalMsg != null) chatRepository.saveMessage(finalMsg)
                }
            }
        }
    }

    fun retryLastMessage() {
        val lastUserMessage = _messages.value.lastOrNull { it.role == MessageRole.USER }
        if (lastUserMessage != null) {
            val lastMsg = _messages.value.lastOrNull()
            if (lastMsg != null && lastMsg.role == MessageRole.ASSISTANT && lastMsg.status == MessageStatus.FAILED) {
                _messages.value = _messages.value.dropLast(1)
            }
            _assistantState.value = AssistantState.IDLE
            sendMessage(lastUserMessage.content)
        }
    }

    private fun updateAssistantMessage(id: String, content: String, status: MessageStatus, proposal: ActionProposal?) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == id) {
                msg.copy(
                    content = content,
                    status = status,
                    actionProposal = proposal ?: msg.actionProposal
                )
            } else msg
        }
    }

    fun confirmAction(proposal: ActionProposal) {
        _assistantState.value = AssistantState.EXECUTING
        viewModelScope.launch {
            val idempotencyKey = "idemp_${proposal.actionId}"
            val result = actionExecutorEngine.executeAction(proposal, idempotencyKey)
            
            val resultText = result.getOrElse { it.localizedMessage ?: "Action failed" }
            _assistantState.value = if (result.isSuccess) AssistantState.DONE else AssistantState.FAILED
            
            // Speak response if autoSpeak active
            if (textToSpeech.autoSpeak.value) {
                textToSpeech.speak(resultText)
            }

            val finalStatus = if (result.isSuccess) ActionStatus.EXECUTED else ActionStatus.FAILED
            val updatedProposal = proposal.copy(
                status = finalStatus,
                resultSummary = resultText
            )
            _messages.value = _messages.value.map { msg ->
                if (msg.actionProposal?.actionId == proposal.actionId) {
                    msg.copy(actionProposal = updatedProposal)
                } else msg
            }

            val resultMessage = ChatMessage(
                conversationId = _conversationId.value,
                role = MessageRole.SYSTEM,
                content = resultText,
                status = MessageStatus.COMPLETED
            )
            _messages.value = _messages.value + resultMessage
            chatRepository.saveMessage(resultMessage)
        }
    }

    fun cancelAction(proposal: ActionProposal) {
        val cancelled = proposal.copy(
            status = ActionStatus.CANCELLED,
            resultSummary = "Action cancelled by user."
        )
        _assistantState.value = AssistantState.IDLE
        _messages.value = _messages.value.map { msg ->
            if (msg.actionProposal?.actionId == cancelled.actionId) {
                msg.copy(actionProposal = cancelled)
            } else msg
        }
    }

    fun toggleVoiceInput() {
        // Instant Barge-In: Always stop any ongoing TTS speech immediately
        textToSpeech.stop()

        if (voiceRecognizer.speechState.value is SpeechState.Listening || voiceRecognizer.speechState.value is SpeechState.Transcribing) {
            voiceRecognizer.stopListening()
        } else {
            voiceRecognizer.startListening()
        }
    }

    fun restoreConversation(conversationId: String) {
        selectConversation(conversationId)
    }
}
