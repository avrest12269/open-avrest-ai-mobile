package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.billing.SubscriptionManager
import com.example.billing.SubscriptionStatusUi
import com.example.data.ai.DocumentAttachment
import com.example.data.ai.GeminiAssistantService
import com.example.data.model.AiMemoryItem
import com.example.data.model.AiToolMode
import com.example.data.model.AppLanguage
import com.example.data.model.ChatLanguageMode
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.DailyUsage
import com.example.data.model.MemoryCategory
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.preferences.LocalAppSettings
import com.example.data.preferences.UserPreferencesStore
import com.example.data.preferences.currentUtcDateKey
import com.example.data.repository.ChatDataSource
import com.example.data.repository.QuotaLimitExceededException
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

data class UpgradePromptData(
    val quotaType: String,
    val limit: Int,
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

    private val _isGeneratingImage = MutableStateFlow(false)
    val isGeneratingImage: StateFlow<Boolean> = _isGeneratingImage.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAttachment?> = _pendingAttachment.asStateFlow()

    private val _pendingDocument = MutableStateFlow<DocumentAttachment?>(null)
    val pendingDocument: StateFlow<DocumentAttachment?> = _pendingDocument.asStateFlow()

    private val _activeToolMode = MutableStateFlow(AiToolMode.GENERAL)
    val activeToolMode: StateFlow<AiToolMode> = _activeToolMode.asStateFlow()

    private val _translateTargetLanguage = MutableStateFlow(AppLanguage.ENGLISH)
    val translateTargetLanguage: StateFlow<AppLanguage> = _translateTargetLanguage.asStateFlow()

    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _upgradePrompt = MutableStateFlow<UpgradePromptData?>(null)
    val upgradePrompt: StateFlow<UpgradePromptData?> = _upgradePrompt.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _isRefreshingPlan = MutableStateFlow(false)
    val isRefreshingPlan: StateFlow<Boolean> = _isRefreshingPlan.asStateFlow()

    private val _currentDateKey = MutableStateFlow(currentUtcDateKey())

    val subscriptionStatus: StateFlow<SubscriptionStatusUi> = _userProfile
        .map { profile -> SubscriptionManager.resolveStatus(profile) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SubscriptionStatusUi.Free,
        )

    val planTier: StateFlow<PlanTier> = subscriptionStatus
        .map { it.tier }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = PlanTier.FREE,
        )

    val planLimits: StateFlow<PlanLimits> = planTier
        .map { PlanLimits.forTier(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = PlanLimits.FREE,
        )

    val dailyUsage: StateFlow<DailyUsage> = _currentDateKey
        .flatMapLatest { dateKey ->
            repository.observeDailyUsage(currentUserId, dateKey)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing daily usage", firestoreError ?: error)
                    emit(DailyUsage(id = dateKey, userId = currentUserId, dateKey = dateKey))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DailyUsage(id = _currentDateKey.value, userId = currentUserId, dateKey = _currentDateKey.value),
        )

    val memories: StateFlow<List<AiMemoryItem>> = repository.observeMemories(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing memories", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList(),
        )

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
    private var lastRetryDocument: DocumentAttachment? = null
    private var lastRetryToolMode: AiToolMode = AiToolMode.GENERAL

    init {
        if (repository.isCloudBacked && !isGuestSession) {
            initializeUserProfile()
        }
    }

    private fun refreshDateKey(): String {
        val today = currentUtcDateKey()
        if (_currentDateKey.value != today) {
            _currentDateKey.value = today
        }
        return today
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
                    _userProfile.value = profile
                    if (profile != null) {
                        preferencesStore.setAppLanguage(AppLanguage.fromCode(profile.preferredLanguage))
                        preferencesStore.setThemeMode(AppThemeMode.fromId(profile.themeMode))
                        preferencesStore.setSaveHistoryEnabled(profile.saveHistoryEnabled)
                        preferencesStore.setVoiceAutoReadEnabled(profile.voiceAutoReadEnabled)
                    }
                }
        }
    }

    fun refreshSubscriptionStatus() {
        if (_isRefreshingPlan.value) return
        if (!repository.isCloudBacked || isGuestSession) {
            _statusMessage.value = "Sign in with Google to sync your subscription status."
            return
        }
        viewModelScope.launch {
            _isRefreshingPlan.value = true
            try {
                repository.refreshUserProfile(currentUserId)
                    .onSuccess { profile ->
                        _userProfile.value = profile
                        val status = SubscriptionManager.resolveStatus(profile)
                        _statusMessage.value = if (status.isActivePremium) {
                            "Premium status verified."
                        } else {
                            "Account verified on Free plan."
                        }
                    }
                    .onFailure { err ->
                        _statusMessage.value = err.localizedMessage ?: "Could not verify plan status."
                    }
            } finally {
                _isRefreshingPlan.value = false
            }
        }
    }

    fun updateComposerText(text: String) {
        _composerText.value = text
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectToolMode(mode: AiToolMode) {
        if (mode == AiToolMode.IMAGE_GEN && planLimits.value.maxDailyImageGenerations <= 0) {
            _upgradePrompt.value = UpgradePromptData(
                quotaType = "image_gen",
                limit = 0,
            )
            return
        }
        _activeToolMode.value = mode
        if (mode == AiToolMode.IMAGE_GEN) {
            _pendingAttachment.value = null
            _pendingDocument.value = null
        }
    }

    fun selectTranslateTarget(language: AppLanguage) {
        _translateTargetLanguage.value = language
    }

    fun dismissUpgradePrompt() {
        _upgradePrompt.value = null
    }

    fun startNewChat() {
        generationJob?.cancel()
        _isGenerating.value = false
        _isGeneratingImage.value = false
        _streamingReply.value = null
        _chatError.value = null
        _activeConversationId.value = null
        _ephemeralMessages.value = emptyList()
        _pendingAttachment.value = null
        _pendingDocument.value = null
        voiceManager.stopSpeaking()
    }

    fun selectConversation(conversationId: String) {
        if (_activeConversationId.value == conversationId) return
        generationJob?.cancel()
        _isGenerating.value = false
        _isGeneratingImage.value = false
        _streamingReply.value = null
        _chatError.value = null
        _ephemeralMessages.value = emptyList()
        _pendingDocument.value = null
        _activeConversationId.value = conversationId
        voiceManager.stopSpeaking()
    }

    fun attachImage(uri: Uri) {
        val limits = planLimits.value
        val used = dailyUsage.value.imageUploadCount
        if (used >= limits.maxDailyImageUploads) {
            _upgradePrompt.value = UpgradePromptData("image", limits.maxDailyImageUploads)
            return
        }
        viewModelScope.launch {
            val scaled = repository.decodeScaledBitmap(uri)
            if (scaled != null) {
                _pendingAttachment.value = PendingAttachment(uri = uri, bitmap = scaled)
                if (_activeToolMode.value == AiToolMode.IMAGE_GEN) {
                    _activeToolMode.value = AiToolMode.GENERAL
                }
            } else {
                _statusMessage.value = "Could not load selected image."
            }
        }
    }

    fun clearPendingImage() {
        _pendingAttachment.value = null
    }

    fun attachDocument(uri: Uri, mimeType: String?) {
        val limits = planLimits.value
        val used = dailyUsage.value.pdfAnalysisCount
        if (used >= limits.maxDailyPdfAnalyses) {
            _upgradePrompt.value = UpgradePromptData("pdf", limits.maxDailyPdfAnalyses)
            return
        }
        viewModelScope.launch {
            val docPair = repository.readDocumentBytes(uri)
            if (docPair != null) {
                val (fileName, bytes) = docPair
                val resolvedMime = when {
                    !mimeType.isNullOrBlank() -> mimeType
                    fileName.endsWith(".txt", ignoreCase = true) -> "text/plain"
                    else -> "application/pdf"
                }
                _pendingDocument.value = DocumentAttachment(
                    fileName = fileName,
                    mimeType = resolvedMime,
                    bytes = bytes,
                )
                _activeToolMode.value = AiToolMode.PDF
            } else {
                _statusMessage.value = "Could not load document (max 15 MB PDF or TXT)."
            }
        }
    }

    fun clearPendingDocument() {
        _pendingDocument.value = null
        if (_activeToolMode.value == AiToolMode.PDF) {
            _activeToolMode.value = AiToolMode.GENERAL
        }
    }

    fun addMemory(content: String, category: MemoryCategory) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        val limits = planLimits.value
        if (memories.value.size >= limits.maxMemories) {
            _upgradePrompt.value = UpgradePromptData("memory", limits.maxMemories)
            return
        }
        viewModelScope.launch {
            repository.addMemory(currentUserId, clean, category)
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Could not save memory." }
        }
    }

    fun toggleMemory(memoryId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleMemory(currentUserId, memoryId, enabled)
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Could not update memory." }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(currentUserId, memoryId)
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Could not delete memory." }
        }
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
        val document = _pendingDocument.value
        val toolMode = _activeToolMode.value

        if (trimmed.isEmpty() && attachment == null && document == null) return
        if (_isGenerating.value) return

        val limits = planLimits.value
        val currentTier = planTier.value
        val todayKey = refreshDateKey()
        val isImageGen = toolMode == AiToolMode.IMAGE_GEN

        if (isImageGen && trimmed.isEmpty()) {
            _statusMessage.value = "Please describe the image you want to generate."
            return
        }

        val promptToSend = trimmed
        val bitmapToSend = if (isImageGen) null else attachment?.bitmap
        val docToSend = if (isImageGen) null else document
        val hasImage = bitmapToSend != null
        val hasDoc = docToSend != null

        _composerText.value = ""
        _pendingAttachment.value = null
        _pendingDocument.value = null
        _chatError.value = null

        val settings = localSettings.value
        val activeMemories = memories.value
        val translateTargetLabel = if (toolMode == AiToolMode.TRANSLATOR) {
            _translateTargetLanguage.value.nativeLabel
        } else null

        generationJob = viewModelScope.launch {
            val quotaResult = repository.consumeDailyQuota(
                userId = currentUserId,
                dateKey = todayKey,
                limits = limits,
                chatDelta = if (isImageGen) 0 else 1,
                imageDelta = if (hasImage) 1 else 0,
                pdfDelta = if (hasDoc) 1 else 0,
                imageGenDelta = if (isImageGen) 1 else 0,
            )
            quotaResult.onFailure { err ->
                // Restore draft so the user never loses their prompt/attachment.
                _composerText.value = promptToSend
                if (attachment != null) _pendingAttachment.value = attachment
                if (document != null) _pendingDocument.value = document
                if (err is QuotaLimitExceededException) {
                    _upgradePrompt.value = UpgradePromptData(err.quotaType, err.limit)
                } else {
                    _chatError.value = err.localizedMessage ?: "Daily quota check failed. Please retry."
                }
                return@launch
            }

            if (isImageGen) {
                executeImageGenerationTurn(
                    promptToSend = promptToSend,
                    settings = settings,
                )
                return@launch
            }

            // Free users get Flash-Lite; Premium users get Hydrogen + deep reasoning mode.
            val effectiveToolMode = if (toolMode == AiToolMode.REASONING && !limits.deepReasoningEnabled) {
                AiToolMode.GENERAL
            } else {
                toolMode
            }

            lastRetryPrompt = promptToSend
            lastRetryBitmap = bitmapToSend
            lastRetryDocument = docToSend
            lastRetryToolMode = effectiveToolMode

            val existingHistory = buildGeminiHistory(messagesState.value, limits)

            _isGenerating.value = true
            _streamingReply.value = ""

            try {
                var targetConvId = _activeConversationId.value
                val shouldPersist = settings.saveHistoryEnabled
                val userAttachmentLabel = when {
                    hasDoc -> "PDF: ${docToSend?.fileName}"
                    hasImage -> "Photo attached"
                    else -> null
                }

                if (shouldPersist) {
                    if (targetConvId == null) {
                        val titleSeed = promptToSend
                            .ifBlank { docToSend?.fileName ?: "Image Analysis" }
                            .replace('\n', ' ')
                            .take(48)
                        val createResult = repository.createConversation(
                            userId = currentUserId,
                            title = titleSeed,
                            preview = titleSeed,
                            languageCode = settings.chatLanguageMode.code,
                        )
                        targetConvId = createResult.getOrElse { throw it }
                        _activeConversationId.value = targetConvId
                    }

                    val userMsgResult = repository.appendMessage(
                        userId = currentUserId,
                        conversationId = targetConvId,
                        role = "user",
                        text = if (hasDoc && promptToSend.isBlank()) "Analyze ${docToSend?.fileName}" else promptToSend,
                        hasImage = hasImage,
                        imageLabel = userAttachmentLabel,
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
                        text = if (hasDoc && promptToSend.isBlank()) "Analyze ${docToSend?.fileName}" else promptToSend,
                        hasImage = hasImage,
                        imageLabel = userAttachmentLabel,
                        languageHint = settings.chatLanguageMode.code,
                        createdAt = Timestamp.now(),
                    )
                    _ephemeralMessages.value = _ephemeralMessages.value + userLocal
                }

                val replyText = geminiService.streamReply(
                    history = existingHistory,
                    userPrompt = promptToSend,
                    attachedBitmap = bitmapToSend,
                    attachedDocument = docToSend,
                    languageMode = settings.chatLanguageMode,
                    planTier = currentTier,
                    toolMode = effectiveToolMode,
                    memories = activeMemories,
                    translateTargetLabel = translateTargetLabel,
                    onAccumulatedText = { partial ->
                        _streamingReply.value = partial
                    },
                )

                if (replyText.isBlank()) {
                    _chatError.value = "The AI returned an empty response. Please try again."
                } else {
                    val tokenEstimate = ((promptToSend.length + replyText.length) / 4).coerceAtLeast(1)
                    repository.recordTokenEstimate(currentUserId, todayKey, tokenEstimate)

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

    private suspend fun executeImageGenerationTurn(
        promptToSend: String,
        settings: LocalAppSettings,
    ) {
        _isGenerating.value = true
        _isGeneratingImage.value = true
        _streamingReply.value = null
        try {
            var targetConvId = _activeConversationId.value
            val shouldPersist = settings.saveHistoryEnabled
            if (shouldPersist) {
                if (targetConvId == null) {
                    val titleSeed = promptToSend.replace('\n', ' ').take(48)
                    val createResult = repository.createConversation(
                        userId = currentUserId,
                        title = titleSeed,
                        preview = titleSeed,
                        languageCode = settings.chatLanguageMode.code,
                    )
                    targetConvId = createResult.getOrElse { throw it }
                    _activeConversationId.value = targetConvId
                }
                repository.appendMessage(
                    userId = currentUserId,
                    conversationId = targetConvId,
                    role = "user",
                    text = promptToSend,
                    hasImage = false,
                    imageLabel = null,
                    languageHint = settings.chatLanguageMode.code,
                ).getOrElse { throw it }
            } else {
                _ephemeralMessages.value = _ephemeralMessages.value + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    userId = currentUserId,
                    conversationId = "incognito",
                    role = "user",
                    text = promptToSend,
                    hasImage = false,
                    languageHint = settings.chatLanguageMode.code,
                    createdAt = Timestamp.now(),
                )
            }

            val bitmap = geminiService.generateImage(promptToSend)
            val label = "Generated image: ${promptToSend.take(120)}"
            if (shouldPersist && targetConvId != null) {
                repository.appendMessage(
                    userId = currentUserId,
                    conversationId = targetConvId,
                    role = "model",
                    text = label,
                    hasImage = true,
                    imageLabel = label,
                    languageHint = settings.chatLanguageMode.code,
                    thumbnailBitmap = bitmap,
                ).getOrElse { throw it }
            } else {
                _ephemeralMessages.value = _ephemeralMessages.value + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    userId = currentUserId,
                    conversationId = "incognito",
                    role = "model",
                    text = label,
                    hasImage = true,
                    imageLabel = label,
                    languageHint = settings.chatLanguageMode.code,
                    createdAt = Timestamp.now(),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation error", e)
            _chatError.value = e.localizedMessage ?: "Image generation failed."
        } finally {
            _isGeneratingImage.value = false
            _isGenerating.value = false
        }
    }

    fun regenerateLastResponse() {
        val currentMsgs = messagesState.value
        val lastUserMsg = currentMsgs.lastOrNull { it.role == "user" } ?: return
        if (_isGenerating.value) return

        val limits = planLimits.value
        val currentTier = planTier.value
        val todayKey = refreshDateKey()
        val historyBeforeLastUser = currentMsgs
            .dropLastWhile { it.id != lastUserMsg.id }
            .dropLast(1)
        val history = buildGeminiHistory(historyBeforeLastUser, limits)
        val settings = localSettings.value
        val activeMemories = memories.value

        _chatError.value = null
        generationJob = viewModelScope.launch {
            val quotaResult = repository.consumeDailyQuota(
                userId = currentUserId,
                dateKey = todayKey,
                limits = limits,
                chatDelta = 1,
            )
            quotaResult.onFailure { err ->
                if (err is QuotaLimitExceededException) {
                    _upgradePrompt.value = UpgradePromptData(err.quotaType, err.limit)
                } else {
                    _chatError.value = err.localizedMessage ?: "Daily quota check failed."
                }
                return@launch
            }

            _isGenerating.value = true
            _streamingReply.value = ""
            try {
                val replyText = geminiService.streamReply(
                    history = history,
                    userPrompt = lastUserMsg.text,
                    attachedBitmap = null,
                    languageMode = settings.chatLanguageMode,
                    planTier = currentTier,
                    toolMode = _activeToolMode.value.takeUnless { it == AiToolMode.IMAGE_GEN } ?: AiToolMode.GENERAL,
                    memories = activeMemories,
                    onAccumulatedText = { partial ->
                        _streamingReply.value = partial
                    },
                )
                if (replyText.isNotBlank()) {
                    val tokenEstimate = ((lastUserMsg.text.length + replyText.length) / 4).coerceAtLeast(1)
                    repository.recordTokenEstimate(currentUserId, todayKey, tokenEstimate)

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
        val document = lastRetryDocument
        val toolMode = lastRetryToolMode
        val settings = localSettings.value
        val limits = planLimits.value
        val currentTier = planTier.value
        val todayKey = refreshDateKey()
        val activeMemories = memories.value
        if (_isGenerating.value) return

        val history = buildGeminiHistory(
            messagesState.value.dropLastWhile { it.role == "user" && it.text == prompt },
            limits,
        )
        _chatError.value = null

        generationJob = viewModelScope.launch {
            val quotaResult = repository.consumeDailyQuota(
                userId = currentUserId,
                dateKey = todayKey,
                limits = limits,
                chatDelta = 1,
                imageDelta = if (bitmap != null) 1 else 0,
                pdfDelta = if (document != null) 1 else 0,
            )
            quotaResult.onFailure { err ->
                if (err is QuotaLimitExceededException) {
                    _upgradePrompt.value = UpgradePromptData(err.quotaType, err.limit)
                } else {
                    _chatError.value = err.localizedMessage ?: "Daily quota check failed."
                }
                return@launch
            }

            _isGenerating.value = true
            _streamingReply.value = ""
            try {
                val replyText = geminiService.streamReply(
                    history = history,
                    userPrompt = prompt,
                    attachedBitmap = bitmap,
                    attachedDocument = document,
                    languageMode = settings.chatLanguageMode,
                    planTier = currentTier,
                    toolMode = toolMode,
                    memories = activeMemories,
                    onAccumulatedText = { _streamingReply.value = it },
                )
                if (replyText.isNotBlank()) {
                    val tokenEstimate = ((prompt.length + replyText.length) / 4).coerceAtLeast(1)
                    repository.recordTokenEstimate(currentUserId, todayKey, tokenEstimate)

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
        _isGeneratingImage.value = false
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

    private fun buildGeminiHistory(
        messages: List<ChatMessage>,
        limits: PlanLimits,
    ): List<Content> {
        val alternating = mutableListOf<Pair<String, String>>()
        val maxChars = limits.maxHistoryCharsPerMessage
        for (msg in messages) {
            val role = if (msg.role == "model") "model" else "user"
            val body = buildString {
                if (msg.hasImage && role == "user") {
                    append("[User attached an image] ")
                }
                if (msg.imageLabel?.startsWith("PDF:") == true && role == "user") {
                    append("[User attached ${msg.imageLabel}] ")
                }
                append(msg.text.take(maxChars))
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
        val window = alternating.takeLast(limits.maxHistoryTurns)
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
