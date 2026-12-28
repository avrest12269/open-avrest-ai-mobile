package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.GeminiAssistantService
import com.example.data.model.AppLanguage
import com.example.data.model.ChatLanguageMode
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.UiState
import com.example.data.preferences.LocalAppSettings
import com.example.data.preferences.UserPreferencesStore
import com.example.data.repository.ChatDataSource
import com.example.ui.theme.AppThemeMode
import com.example.voice.VoiceListenState
import com.example.voice.VoiceManager
import com.google.firebase.Timestamp
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "ChatViewModel"

data class PendingAttachment(
    val uri: Uri,
    val bitmap: Bitmap,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val currentUserId: String,
    val isGuestSession: Boolean,
    val userDisplayName: String,
    val userEmail: String,
    private val repository: ChatDataSource,
    private val geminiService: GeminiAssistantService,
    private val preferencesStore: UserPreferencesStore,
    private val voiceManager: VoiceManager,
) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _ephemeralMessages = MutableStateFlow<List<ChatMessage>>(emptyList())

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAttachment?> = _pendingAttachment.asStateFlow()

    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val localSettings: StateFlow<LocalAppSettings> = preferencesStore.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LocalAppSettings(),
        )

    val speakingMessageId: StateFlow<String?> = voiceManager.speakingMessageId
    val voiceListenState: StateFlow<VoiceListenState> = voiceManager.listenState

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        repository.observeConversations(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { list ->
                val sorted = list.sortedWith(
                    compareByDescending<Conversation> { it.pinned }
                        .thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                )
                UiState.Success(sorted)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing conversations", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load chat history"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    val messagesState: StateFlow<List<ChatMessage>> =
        combine(
            _activeConversationId.flatMapLatest { convId ->
                if (convId == null) {
                    flowOf(emptyList())
                } else {
                    repository.observeMessages(currentUserId, convId)
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            Log.w(TAG, "Error observing messages", firestoreError ?: error)
                            _chatError.value = (firestoreError ?: error).localizedMessage
                                ?: "Failed to load conversation messages"
                            emit(emptyList())
                        }
                }
            },
            _ephemeralMessages,
            _activeConversationId,
        ) { cloudMessages, ephemeral, convId ->
            if (convId != null) cloudMessages else ephemeral
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList(),
        )

    private var generationJob: Job? = null
    private var lastRetryPrompt: String? = null
    private var lastRetryBitmap: Bitmap? = null

    init {
        if (repository.isCloudBacked && !isGuestSession) {
            initializeUserProfile()
        }
    }

    private fun initializeUserProfile() {
        viewModelScope.launch {
            val currentSettings = localSettings.value
            repository.ensureUserProfile(
                userId = currentUserId,
                displayName = userDisplayName,
                email = userEmail,
                defaultLanguage = currentSettings.appLanguage,
                defaultTheme = currentSettings.themeMode,
                saveHistoryEnabled = currentSettings.saveHistoryEnabled,
                voiceAutoReadEnabled = currentSettings.voiceAutoReadEnabled,
            )
            repository.observeUserProfile(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Profile sync warning", firestoreError ?: error)
                }
                .collect { profile ->
                    if (profile != null) {
                        preferencesStore.setAppLanguage(AppLanguage.fromCode(profile.preferredLanguage))
                        preferencesStore.setThemeMode(AppThemeMode.fromId(profile.themeMode))
                        preferencesStore.setSaveHistoryEnabled(profile.saveHistoryEnabled)
                        preferencesStore.setVoiceAutoReadEnabled(profile.voiceAutoReadEnabled)
                    }
                }
        }
    }

    fun updateComposerText(text: String) {
        _composerText.value = text
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun startNewChat() {
        generationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = null
        _chatError.value = null
        _activeConversationId.value = null
        _ephemeralMessages.value = emptyList()
        _pendingAttachment.value = null
        voiceManager.stopSpeaking()
    }

    fun selectConversation(conversationId: String) {
        if (_activeConversationId.value == conversationId) return
        generationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = null
        _chatError.value = null
        _ephemeralMessages.value = emptyList()
        _activeConversationId.value = conversationId
        voiceManager.stopSpeaking()
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            val scaled = repository.decodeScaledBitmap(uri)
            if (scaled != null) {
                _pendingAttachment.value = PendingAttachment(uri = uri, bitmap = scaled)
            } else {
                _statusMessage.value = "Could not load selected image."
            }
        }
    }

    fun clearPendingImage() {
        _pendingAttachment.value = null
    }

    fun clearError() {
        _chatError.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun showStatusMessage(message: String) {
        _statusMessage.value = message
    }

    fun sendMessage(rawPrompt: String = _composerText.value) {
        val trimmed = rawPrompt.trim()
        val attachment = _pendingAttachment.value
        if (trimmed.isEmpty() && attachment == null) return
        if (_isGenerating.value) return

        val promptToSend = trimmed
        val bitmapToSend = attachment?.bitmap
        val hasImage = bitmapToSend != null

        _composerText.value = ""
        _pendingAttachment.value = null
        _chatError.value = null

        lastRetryPrompt = promptToSend
        lastRetryBitmap = bitmapToSend

        val settings = localSettings.value
        val existingHistory = buildGeminiHistory(messagesState.value)

        generationJob = viewModelScope.launch {
            _isGenerating.value = true
            _streamingReply.value = ""

            try {
                var targetConvId = _activeConversationId.value
                val shouldPersist = settings.saveHistoryEnabled

                if (shouldPersist) {
                    if (targetConvId == null) {
                        val titleSeed = promptToSend.ifBlank { "Image Analysis" }
                            .replace('\n', ' ')
                            .take(48)
                        val createResult = repository.createConversation(
                            userId = currentUserId,
                            title = titleSeed,
                            preview = titleSeed,
                            languageCode = settings.chatLanguageMode.code,
                        )
                        targetConvId = createResult.getOrElse { err ->
                            throw err
                        }
                        _activeConversationId.value = targetConvId
                    }

                    val userMsgResult = repository.appendMessage(
                        userId = currentUserId,
                        conversationId = targetConvId,
                        role = "user",
                        text = promptToSend,
                        hasImage = hasImage,
                        imageLabel = if (hasImage) "Photo attached" else null,
                        languageHint = settings.chatLanguageMode.code,
                        thumbnailBitmap = bitmapToSend,
                    )
                    userMsgResult.getOrElse { throw it }
                } else {
                    val userLocal = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        userId = currentUserId,
                        conversationId = "incognito",
                        role = "user",
                        text = promptToSend,
                        hasImage = hasImage,
                        imageLabel = if (hasImage) "Photo attached" else null,
                        languageHint = settings.chatLanguageMode.code,
                        createdAt = Timestamp.now(),
                    )
                    _ephemeralMessages.value = _ephemeralMessages.value + userLocal
                }

                val replyText = geminiService.streamReply(
                    history = existingHistory,
                    userPrompt = promptToSend,
                    attachedBitmap = bitmapToSend,
                    languageMode = settings.chatLanguageMode,
                    onAccumulatedText = { partial ->
                        _streamingReply.value = partial
                    },
                )

                if (replyText.isBlank()) {
                    _chatError.value = "The AI returned an empty response. Please try again."
                } else {
                    if (shouldPersist && targetConvId != null) {
                        val modelMsgResult = repository.appendMessage(
                            userId = currentUserId,
                            conversationId = targetConvId,
                            role = "model",
                            text = replyText,
                            hasImage = false,
                            imageLabel = null,
                            languageHint = settings.chatLanguageMode.code,
                        )
                        modelMsgResult.getOrElse { throw it }
                    } else {
                        val modelLocal = ChatMessage(
                            id = UUID.randomUUID().toString(),
                            userId = currentUserId,
                            conversationId = "incognito",
                            role = "model",
                            text = replyText,
                            hasImage = false,
                            languageHint = settings.chatLanguageMode.code,
                            createdAt = Timestamp.now(),
                        )
                        _ephemeralMessages.value = _ephemeralMessages.value + modelLocal
                    }

                    if (settings.voiceAutoReadEnabled) {
                        voiceManager.speak(
                            messageId = "latest",
                            rawText = replyText,
                            preferredLocaleTag = effectiveSpeechLocaleTag(settings.chatLanguageMode, settings.appLanguage),
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI generation timed out", e)
                _chatError.value = "Request timed out. Please check your connection and retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error during chat turn", e)
                _chatError.value = e.localizedMessage ?: "Failed to get response from Gemini."
            } finally {
                _isGenerating.value = false
                _streamingReply.value = null
            }
        }
    }

    fun regenerateLastResponse() {
        val currentMsgs = messagesState.value
        val lastUserMsg = currentMsgs.lastOrNull { it.role == "user" } ?: return
        if (_isGenerating.value) return

        val historyBeforeLastUser = currentMsgs
            .dropLastWhile { it.id != lastUserMsg.id }
            .dropLast(1)
        val history = buildGeminiHistory(historyBeforeLastUser)
        val settings = localSettings.value

        _chatError.value = null
        generationJob = viewModelScope.launch {
            _isGenerating.value = true
            _streamingReply.value = ""
            try {
                val replyText = geminiService.streamReply(
                    history = history,
                    userPrompt = lastUserMsg.text,
                    attachedBitmap = null,
                    languageMode = settings.chatLanguageMode,
                    onAccumulatedText = { partial ->
                        _streamingReply.value = partial
                    },
                )
                if (replyText.isNotBlank()) {
                    val convId = _activeConversationId.value
                    if (settings.saveHistoryEnabled && convId != null) {
                        repository.appendMessage(
                            userId = currentUserId,
                            conversationId = convId,
                            role = "model",
                            text = replyText,
                            hasImage = false,
                            imageLabel = null,
                            languageHint = settings.chatLanguageMode.code,
                        ).getOrElse { throw it }
                    } else {
                        _ephemeralMessages.value = _ephemeralMessages.value + ChatMessage(
                            id = UUID.randomUUID().toString(),
                            userId = currentUserId,
                            conversationId = "incognito",
                            role = "model",
                            text = replyText,
                            hasImage = false,
                            languageHint = settings.chatLanguageMode.code,
                            createdAt = Timestamp.now(),
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                _chatError.value = "Regeneration timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _chatError.value = e.localizedMessage ?: "Failed to regenerate response."
            } finally {
                _isGenerating.value = false
                _streamingReply.value = null
            }
        }
    }

    fun retryLastError() {
        val prompt = lastRetryPrompt ?: return
        val bitmap = lastRetryBitmap
        val settings = localSettings.value
        if (_isGenerating.value) return

        val history = buildGeminiHistory(messagesState.value.dropLastWhile { it.role == "user" && it.text == prompt })
        _chatError.value = null

        generationJob = viewModelScope.launch {
            _isGenerating.value = true
            _streamingReply.value = ""
            try {
                val replyText = geminiService.streamReply(
                    history = history,
                    userPrompt = prompt,
                    attachedBitmap = bitmap,
                    languageMode = settings.chatLanguageMode,
                    onAccumulatedText = { _streamingReply.value = it },
                )
                if (replyText.isNotBlank()) {
                    val convId = _activeConversationId.value
                    if (settings.saveHistoryEnabled && convId != null) {
                        repository.appendMessage(
                            userId = currentUserId,
                            conversationId = convId,
                            role = "model",
                            text = replyText,
                            hasImage = false,
                            imageLabel = null,
                            languageHint = settings.chatLanguageMode.code,
                        ).getOrElse { throw it }
                    } else {
                        _ephemeralMessages.value = _ephemeralMessages.value + ChatMessage(
                            id = UUID.randomUUID().toString(),
                            userId = currentUserId,
                            conversationId = "incognito",
                            role = "model",
                            text = replyText,
                            hasImage = false,
                            languageHint = settings.chatLanguageMode.code,
                            createdAt = Timestamp.now(),
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                _chatError.value = "Retry timed out. Please check your connection."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _chatError.value = e.localizedMessage ?: "Request failed."
            } finally {
                _isGenerating.value = false
                _streamingReply.value = null
            }
        }
    }

    fun stopGenerating() {
        generationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = null
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameConversation(currentUserId, conversationId, newTitle)
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Rename failed." }
        }
    }

    fun togglePinConversation(conversationId: String, currentlyPinned: Boolean) {
        viewModelScope.launch {
            repository.togglePinConversation(currentUserId, conversationId, !currentlyPinned)
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Update failed." }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                _activeConversationId.value = null
            }
            repository.deleteConversation(currentUserId, conversationId)
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            _activeConversationId.value = null
            _ephemeralMessages.value = emptyList()
            repository.clearAllHistory(currentUserId)
                .onSuccess { _statusMessage.value = "All conversations cleared." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to clear history." }
        }
    }

    fun updateAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferencesStore.setAppLanguage(language)
            val mappedChatMode = ChatLanguageMode.fromCode(language.code)
            if (mappedChatMode != ChatLanguageMode.AUTO) {
                preferencesStore.setChatLanguageMode(mappedChatMode)
            }
            val s = localSettings.value
            repository.updateUserSettings(
                userId = currentUserId,
                preferredLanguage = language,
                themeMode = s.themeMode,
                saveHistoryEnabled = s.saveHistoryEnabled,
                voiceAutoReadEnabled = s.voiceAutoReadEnabled,
            )
        }
    }

    fun updateChatLanguageMode(mode: ChatLanguageMode) {
        viewModelScope.launch {
            preferencesStore.setChatLanguageMode(mode)
        }
    }

    fun updateThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            preferencesStore.setThemeMode(mode)
            val s = localSettings.value
            repository.updateUserSettings(
                userId = currentUserId,
                preferredLanguage = s.appLanguage,
                themeMode = mode,
                saveHistoryEnabled = s.saveHistoryEnabled,
                voiceAutoReadEnabled = s.voiceAutoReadEnabled,
            )
        }
    }

    fun updateSaveHistory(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setSaveHistoryEnabled(enabled)
            if (!enabled) {
                _activeConversationId.value = null
                _ephemeralMessages.value = emptyList()
            }
            val s = localSettings.value
            repository.updateUserSettings(
                userId = currentUserId,
                preferredLanguage = s.appLanguage,
                themeMode = s.themeMode,
                saveHistoryEnabled = enabled,
                voiceAutoReadEnabled = s.voiceAutoReadEnabled,
            )
        }
    }

    fun updateVoiceAutoRead(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setVoiceAutoReadEnabled(enabled)
            val s = localSettings.value
            repository.updateUserSettings(
                userId = currentUserId,
                preferredLanguage = s.appLanguage,
                themeMode = s.themeMode,
                saveHistoryEnabled = s.saveHistoryEnabled,
                voiceAutoReadEnabled = enabled,
            )
        }
    }

    fun toggleSpeakMessage(messageId: String, text: String, languageHint: String? = null) {
        if (voiceManager.speakingMessageId.value == messageId) {
            voiceManager.stopSpeaking()
        } else {
            val s = localSettings.value
            val hintMode = ChatLanguageMode.fromCode(languageHint)
            val targetMode = if (hintMode != ChatLanguageMode.AUTO) hintMode else s.chatLanguageMode
            voiceManager.speak(
                messageId = messageId,
                rawText = text,
                preferredLocaleTag = effectiveSpeechLocaleTag(targetMode, s.appLanguage),
            )
        }
    }

    fun startVoiceInput() {
        val s = localSettings.value
        val localeTag = effectiveSpeechLocaleTag(s.chatLanguageMode, s.appLanguage)
        voiceManager.startListening(localeTag) { transcript ->
            val current = _composerText.value
            val combined = if (current.isBlank()) transcript else "$current $transcript"
            _composerText.value = combined
        }
    }

    private fun effectiveSpeechLocaleTag(
        chatMode: ChatLanguageMode,
        appLanguage: AppLanguage,
    ): String = chatMode.speechLocaleTag ?: appLanguage.speechLocaleTag

    fun stopVoiceInput() {
        voiceManager.stopListening()
    }

    fun cancelVoiceInput() {
        voiceManager.cancelListening()
    }

    fun clearVoiceError() {
        voiceManager.clearListenError()
    }

    fun isSpeechAvailable(): Boolean = voiceManager.isSpeechRecognitionAvailable()

    private fun buildGeminiHistory(messages: List<ChatMessage>): List<Content> {
        val alternating = mutableListOf<Pair<String, String>>()
        for (msg in messages) {
            val role = if (msg.role == "model") "model" else "user"
            val body = buildString {
                if (msg.hasImage && role == "user") {
                    append("[User attached an image] ")
                }
                append(msg.text)
            }.trim()
            if (body.isEmpty()) continue
            if (alternating.isEmpty() && role != "user") continue
            if (alternating.lastOrNull()?.first == role) {
                alternating[alternating.lastIndex] = role to body
            } else {
                alternating.add(role to body)
            }
        }
        if (alternating.lastOrNull()?.first == "user") {
            alternating.removeAt(alternating.lastIndex)
        }
        val window = alternating.takeLast(30)
        val aligned = if (window.firstOrNull()?.first == "model") window.drop(1) else window
        return aligned.map { (role, text) ->
            content(role) { text(text) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
